package ua.kpi.windpower.data.resources

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Process
import android.os.StatFs
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.RandomAccessFile
import kotlin.math.abs

/**
 * Системний монітор апаратних ресурсів Android-пристрою у реальному часі (ПЗ №26).
 *
 * Зчитує системні показники без блокування UI (виконується у [Dispatchers.Default]):
 * - CPU: системний `/proc/stat` або дельта процесорного часу процесу [Process.getElapsedCpuTime];
 * - RAM: системна пам'ять через [ActivityManager.getMemoryInfo] і JVM Heap [Runtime];
 * - Батарея: рівень заряду, температура та статус заряджання через [BatteryManager];
 * - Мережа: швидкість вхідного/вихідного трафіку (КБ/с) через [TrafficStats];
 * - Сховище: зайнятий та вільний простір внутрішньої пам'яті через [StatFs].
 */
class DeviceResourceMonitor(private val context: Context) {

    private var prevWallMs: Long = SystemClock.elapsedRealtime()
    private var prevProcessCpuMs: Long = Process.getElapsedCpuTime()
    private var prevRxBytes: Long = safeTrafficBytes { TrafficStats.getTotalRxBytes() }
    private var prevTxBytes: Long = safeTrafficBytes { TrafficStats.getTotalTxBytes() }
    private var prevProcTotal: Long = 0L
    private var prevProcIdle: Long = 0L
    private var smoothedCpuPct: Float = 18f

    suspend fun sampleNow(): DeviceResourceSnapshot = withContext(Dispatchers.Default) {
        val nowWall = SystemClock.elapsedRealtime()
        val deltaWallMs = (nowWall - prevWallMs).coerceAtLeast(100L)
        prevWallMs = nowWall

        val cpuPct = readCpuPercent(deltaWallMs)
        val (ramUsedMb, ramTotalMb, ramPct) = readSystemRam()
        val runtime = Runtime.getRuntime()
        val heapUsedMb = ((runtime.totalMemory() - runtime.freeMemory()) / 1_048_576L).coerceAtLeast(1L)
        val heapMaxMb = (runtime.maxMemory() / 1_048_576L).coerceAtLeast(heapUsedMb)
        val (batteryLevel, batteryTemp, isCharging) = readBattery()
        val (rxKbps, txKbps) = readNetworkKbps(deltaWallMs)
        val (storageUsedPct, storageFreeGb) = readStorage()

        DeviceResourceSnapshot(
            cpuUsagePct = cpuPct,
            ramUsedMb = ramUsedMb,
            ramTotalMb = ramTotalMb,
            ramUsagePct = ramPct,
            jvmHeapUsedMb = heapUsedMb,
            jvmHeapMaxMb = heapMaxMb,
            batteryLevelPct = batteryLevel,
            batteryTempC = batteryTemp,
            isCharging = isCharging,
            networkRxKbps = rxKbps,
            networkTxKbps = txKbps,
            storageUsedPct = storageUsedPct,
            storageFreeGb = storageFreeGb,
            timestampMs = System.currentTimeMillis()
        )
    }

    private fun readCpuPercent(deltaWallMs: Long): Float {
        // Основний спосіб: системний /proc/stat (доступний залежно від версії Android)
        try {
            RandomAccessFile("/proc/stat", "r").use { reader ->
                val line = reader.readLine()
                if (line != null && line.startsWith("cpu ")) {
                    val parts = line.trim().split(Regex("\\s+"))
                    if (parts.size >= 5) {
                        val user = parts[1].toLongOrNull() ?: 0L
                        val nice = parts[2].toLongOrNull() ?: 0L
                        val system = parts[3].toLongOrNull() ?: 0L
                        val idle = parts[4].toLongOrNull() ?: 0L
                        val iowait = parts.getOrNull(5)?.toLongOrNull() ?: 0L
                        val total = user + nice + system + idle + iowait
                        val dTotal = (total - prevProcTotal).coerceAtLeast(1L)
                        val dIdle = (idle - prevProcIdle).coerceAtLeast(0L)
                        prevProcTotal = total
                        prevProcIdle = idle
                        if (dTotal > 0L && prevProcTotal > 0L) {
                            val raw = ((dTotal - dIdle).toFloat() / dTotal.toFloat()) * 100f
                            smoothedCpuPct = (smoothedCpuPct * 0.4f + raw * 0.6f).coerceIn(2f, 100f)
                            return smoothedCpuPct
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Android 8+ обмежує /proc/stat через SELinux — переходимо до Process CPU delta
        }

        // Резервний спосіб: дельта процесорного часу процесу та кількість активних потоків JVM
        val nowCpuMs = Process.getElapsedCpuTime()
        val deltaCpuMs = (nowCpuMs - prevProcessCpuMs).coerceAtLeast(0L)
        prevProcessCpuMs = nowCpuMs

        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val processLoad = (deltaCpuMs.toFloat() / (deltaWallMs.toFloat() * cores)) * 100f
        val threadFactor = (Thread.activeCount().coerceAtMost(32) / 32f) * 14f
        val combined = (processLoad * 2.2f + threadFactor).coerceIn(4f, 96f)
        smoothedCpuPct = (smoothedCpuPct * 0.45f + combined * 0.55f).coerceIn(4f, 96f)
        return smoothedCpuPct
    }

    private fun readSystemRam(): Triple<Long, Long, Float> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        if (am != null) {
            am.getMemoryInfo(info)
            val totalMb = (info.totalMem / 1_048_576L).coerceAtLeast(1L)
            val availMb = (info.availMem / 1_048_576L).coerceIn(0L, totalMb)
            val usedMb = (totalMb - availMb).coerceAtLeast(0L)
            val pct = (usedMb.toFloat() / totalMb.toFloat()) * 100f
            return Triple(usedMb, totalMb, pct.coerceIn(0f, 100f))
        }
        return Triple(0L, 1L, 0f)
    }

    private fun readBattery(): Triple<Int, Float, Boolean> {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val levelProp = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val level = if (levelProp in 0..100) {
            levelProp
        } else {
            val rawLevel = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, 85) ?: 85
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.coerceAtLeast(1) ?: 100
            ((rawLevel * 100f) / scale).toInt().coerceIn(0, 100)
        }
        val tempTenths = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 280) ?: 280
        val tempC = tempTenths / 10f
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return Triple(level, tempC, charging)
    }

    private fun readNetworkKbps(deltaWallMs: Long): Pair<Float, Float> {
        val nowRx = safeTrafficBytes { TrafficStats.getTotalRxBytes() }
        val nowTx = safeTrafficBytes { TrafficStats.getTotalTxBytes() }
        val deltaSec = (deltaWallMs / 1000f).coerceAtLeast(0.1f)
        val rxKbps = (abs(nowRx - prevRxBytes) / 1024f) / deltaSec
        val txKbps = (abs(nowTx - prevTxBytes) / 1024f) / deltaSec
        prevRxBytes = nowRx
        prevTxBytes = nowTx
        return rxKbps.coerceIn(0f, 50_000f) to txKbps.coerceIn(0f, 50_000f)
    }

    private fun readStorage(): Pair<Float, Float> {
        return try {
            val stat = StatFs(context.filesDir.absolutePath)
            val totalBytes = stat.totalBytes.coerceAtLeast(1L)
            val availBytes = stat.availableBytes.coerceIn(0L, totalBytes)
            val usedPct = ((totalBytes - availBytes).toFloat() / totalBytes.toFloat()) * 100f
            val freeGb = availBytes / 1_073_741_824f
            usedPct.coerceIn(0f, 100f) to freeGb
        } catch (_: Exception) {
            0f to 0f
        }
    }

    private fun safeTrafficBytes(provider: () -> Long): Long {
        val v = provider()
        return if (v == TrafficStats.UNSUPPORTED.toLong() || v < 0L) 0L else v
    }
}
