package ua.kpi.windpower.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import ua.kpi.windpower.data.media.MediaFilterMode
import ua.kpi.windpower.data.media.MediaSortMode
import ua.kpi.windpower.data.media.MediaViewMode
import ua.kpi.windpower.data.media.StationMediaItem
import ua.kpi.windpower.data.media.StationMediaType
import ua.kpi.windpower.di.AppContainer
import ua.kpi.windpower.ui.components.StatusChip
import ua.kpi.windpower.ui.theme.AmberWarning
import ua.kpi.windpower.ui.theme.CyanAccent
import ua.kpi.windpower.ui.theme.EmeraldLight
import ua.kpi.windpower.ui.theme.StormAlert
import ua.kpi.windpower.ui.viewmodels.MediaPreviewDialogState
import ua.kpi.windpower.ui.viewmodels.MediaVaultViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val stationChoices = listOf(
    "Приморська ВЕС",
    "Ботієвська ВЕС",
    "Тилігульська ВЕС",
    "Старий Самбір ВЕС"
)

/**
 * Екран роботи з фотографіями та технічними документами ВЕС (ПЗ №23).
 *
 * Функціональність екрана:
 * - отримання фото з камери (`TakePicture` + `FileProvider`) або галереї (`GetContent`);
 * - імпорт документів PDF та DOCX (`OpenDocument`) з перевіркою MIME-типу;
 * - оптимізація розмірів зображень та кешування мініатюр через `LruCache`;
 * - відображення у режимі галереї (сітка) або списку;
 * - фільтрація за типом і станцією, сортування за датою/типом/назвою;
 * - редагування назв файлів і внутрішній попередній перегляд фото/PDF/DOCX.
 */
@Composable
fun MediaVaultScreen(
    onOpenPdfGenerator: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val container = AppContainer.get(context)
    val viewModel: MediaVaultViewModel = viewModel(
        factory = MediaVaultViewModel.Factory(container.mediaRepository)
    )
    val state by viewModel.uiState.collectAsState()

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success -> viewModel.onCameraCaptured(success) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraLauncher.launch(viewModel.prepareCameraUri())
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri -> uri?.let { viewModel.importUri(it) } }

    val docPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.importUri(it) } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("media_vault_screen"),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ФОТО ТА ДОКУМЕНТИ ВЕС",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            onOpenPdfGenerator?.let { openPdf ->
                TextButton(onClick = openPdf) {
                    Text("📄 PDF-звіт →")
                }
            }
        }

        // 1. Панель додавання медіафайлів та вибору цільової ВЕС
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Об'єкт для нового вкладення:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    stationChoices.forEach { st ->
                        FilterChip(
                            selected = state.selectedStation == st,
                            onClick = { viewModel.selectUploadStation(st) },
                            label = { Text(st) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                cameraLauncher.launch(viewModel.prepareCameraUri())
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                    ) { Text("📷 Камера", maxLines = 1, fontSize = 12.sp) }

                    FilledTonalButton(
                        onClick = { photoPickerLauncher.launch("image/*") },
                        modifier = Modifier.weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                    ) { Text("🖼 Фото", maxLines = 1, fontSize = 12.sp) }

                    OutlinedButton(
                        onClick = {
                            docPickerLauncher.launch(
                                arrayOf(
                                    "application/pdf",
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                )
                            )
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 6.dp, vertical = 8.dp)
                    ) { Text("📄 PDF/DOCX", maxLines = 1, fontSize = 11.sp) }
                }
                state.statusMessage?.let { msg ->
                    Text("✓ $msg", style = MaterialTheme.typography.labelSmall, color = EmeraldLight)
                }
                state.errorMessage?.let { err ->
                    Text("⚠ $err", style = MaterialTheme.typography.labelSmall, color = StormAlert)
                }
            }
        }

        // 2. Фільтрація, сортування та перемикач Галерея / Список
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MediaFilterMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.filterMode == mode,
                                onClick = { viewModel.setFilterMode(mode) },
                                label = { Text(mode.label, fontSize = 12.sp) },
                                modifier = Modifier.testTag("media_filter_${mode.name}")
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        MediaViewMode.entries.forEach { vm ->
                            FilterChip(
                                selected = state.viewMode == vm,
                                onClick = { viewModel.setViewMode(vm) },
                                label = { Text(if (vm == MediaViewMode.GALLERY) "⊞" else "☰") },
                                modifier = Modifier.testTag("media_view_${vm.name}")
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MediaSortMode.entries.forEach { sort ->
                        FilterChip(
                            selected = state.sortMode == sort,
                            onClick = { viewModel.setSortMode(sort) },
                            label = { Text(sort.label, fontSize = 11.sp) }
                        )
                    }
                }
            }
        }

        Text(
            text = "Локальний архів (${state.filteredItems.size} із ${state.totalCount})",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground
        )

        if (state.filteredItems.isEmpty()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "За вибраним фільтром файлів не знайдено.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else if (state.viewMode == MediaViewMode.GALLERY) {
            // Адаптивна двоколонкова галерея
            state.filteredItems.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    pair.forEach { item ->
                        MediaGalleryCard(
                            item = item,
                            thumbnail = state.thumbnails[item.id],
                            onPreview = { viewModel.openPreview(item) },
                            onRename = { viewModel.openRenameDialog(item) },
                            onDelete = { viewModel.deleteItem(item) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        } else {
            state.filteredItems.forEach { item ->
                MediaListCard(
                    item = item,
                    thumbnail = state.thumbnails[item.id],
                    onPreview = { viewModel.openPreview(item) },
                    onRename = { viewModel.openRenameDialog(item) },
                    onDelete = { viewModel.deleteItem(item) }
                )
            }
        }
    }

    // Діалог редагування назви файлу
    state.renameTarget?.let { target ->
        RenameMediaDialog(
            initialName = target.displayName,
            onDismiss = viewModel::dismissRenameDialog,
            onConfirm = viewModel::confirmRename
        )
    }

    // Інтерактивний діалог попереднього перегляду фото / PDF / DOCX
    state.previewDialog?.let { preview ->
        MediaPreviewDialog(
            preview = preview,
            onPrevPage = { viewModel.changePreviewPdfPage(-1) },
            onNextPage = { viewModel.changePreviewPdfPage(1) },
            onOpenExternal = {
                val uri = viewModel.shareUriFor(preview.item)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, preview.item.mimeType)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching { context.startActivity(Intent.createChooser(intent, "Відкрити файл")) }
            },
            onDismiss = viewModel::dismissPreview
        )
    }
}

@Composable
private fun MediaGalleryCard(
    item: StationMediaItem,
    thumbnail: Bitmap?,
    onPreview: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val badgeColor = when (item.mediaType) {
        StationMediaType.PHOTO -> EmeraldLight
        StationMediaType.PDF_DOCUMENT -> StormAlert
        StationMediaType.DOCX_DOCUMENT -> CyanAccent
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .testTag("media_card_${item.id}")
            .clickable(onClick = onPreview)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.45f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = item.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(text = item.mediaType.icon, fontSize = 34.sp)
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    StatusChip(text = item.mediaType.badge, color = badgeColor)
                }
            }
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${item.stationName} • ${item.formattedSize()}",
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(
                    onClick = onRename,
                    modifier = Modifier.testTag("btn_rename_${item.id}"),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                ) { Text("✎ Назва", fontSize = 11.sp) }
                TextButton(
                    onClick = onDelete,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                ) { Text("✕", color = StormAlert, fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun MediaListCard(
    item: StationMediaItem,
    thumbnail: Bitmap?,
    onPreview: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US) }
    val badgeColor = when (item.mediaType) {
        StationMediaType.PHOTO -> EmeraldLight
        StationMediaType.PDF_DOCUMENT -> AmberWarning
        StationMediaType.DOCX_DOCUMENT -> CyanAccent
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("media_list_${item.id}")
            .clickable(onClick = onPreview)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = item.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(text = item.mediaType.icon, fontSize = 26.sp)
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusChip(text = item.mediaType.badge, color = badgeColor)
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    text = "${item.stationName} • ${item.formattedSize()} • ${dateFormat.format(Date(item.addedAtMs))}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = onRename,
                        modifier = Modifier.testTag("btn_rename_${item.id}"),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                    ) { Text("Перейменувати", fontSize = 11.sp) }
                    TextButton(
                        onClick = onDelete,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                    ) { Text("Видалити", color = StormAlert, fontSize = 11.sp) }
                }
            }
        }
    }
}

@Composable
private fun RenameMediaDialog(
    initialName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var nameInput by remember { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Редагування назви файлу") },
        text = {
            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                label = { Text("Нова назва вкладення") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_rename_media")
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(nameInput) },
                modifier = Modifier.testTag("btn_confirm_rename")
            ) { Text("Зберегти") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Скасувати") }
        }
    )
}

@Composable
private fun MediaPreviewDialog(
    preview: MediaPreviewDialogState,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onOpenExternal: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = preview.item.displayName,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "${preview.item.stationName} • ${preview.item.mediaType.title} • ${preview.item.formattedSize()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (preview.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.padding(24.dp))
                } else if (preview.bitmap != null) {
                    Image(
                        bitmap = preview.bitmap.asImageBitmap(),
                        contentDescription = preview.item.displayName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    if (preview.item.mediaType == StationMediaType.PDF_DOCUMENT && preview.totalPages > 1) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(onClick = onPrevPage, enabled = preview.currentPage > 0) {
                                Text("←")
                            }
                            Text("Стор. ${preview.currentPage + 1} / ${preview.totalPages}")
                            OutlinedButton(
                                onClick = onNextPage,
                                enabled = preview.currentPage < preview.totalPages - 1
                            ) {
                                Text("→")
                            }
                        }
                    }
                } else if (preview.docxText != null) {
                    Text(
                        text = preview.docxText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (preview.item.note.isNotBlank()) {
                    Text(
                        text = preview.item.note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("Закрити") }
        },
        dismissButton = {
            TextButton(onClick = onOpenExternal) { Text("Відкрити зовні") }
        }
    )
}
