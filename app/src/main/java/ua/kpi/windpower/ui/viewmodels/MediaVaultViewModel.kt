package ua.kpi.windpower.ui.viewmodels

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ua.kpi.windpower.data.media.MediaFilterMode
import ua.kpi.windpower.data.media.MediaSortMode
import ua.kpi.windpower.data.media.MediaValidationPolicy
import ua.kpi.windpower.data.media.MediaViewMode
import ua.kpi.windpower.data.media.StationMediaItem
import ua.kpi.windpower.data.media.StationMediaRepository
import ua.kpi.windpower.data.media.StationMediaType
import java.io.File

/**
 * Стан діалогу попереднього перегляду фото або документа (PDF/DOCX).
 */
data class MediaPreviewDialogState(
    val item: StationMediaItem,
    val bitmap: Bitmap? = null,
    val currentPage: Int = 0,
    val totalPages: Int = 1,
    val docxText: String? = null,
    val isLoading: Boolean = true
)

/**
 * Стан екрана медіа-архіву фотографій та документів ВЕС (ПЗ №23).
 */
data class MediaVaultUiState(
    val totalCount: Int = 0,
    val filteredItems: List<StationMediaItem> = emptyList(),
    val selectedStation: String = "Приморська ВЕС",
    val stationFilter: String? = null,
    val filterMode: MediaFilterMode = MediaFilterMode.ALL,
    val sortMode: MediaSortMode = MediaSortMode.DATE_DESC,
    val viewMode: MediaViewMode = MediaViewMode.GALLERY,
    val thumbnails: Map<String, Bitmap> = emptyMap(),
    val previewDialog: MediaPreviewDialogState? = null,
    val renameTarget: StationMediaItem? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val isBusy: Boolean = false
)

private data class MediaUiLocalState(
    val selectedStation: String = "Приморська ВЕС",
    val stationFilter: String? = null,
    val filterMode: MediaFilterMode = MediaFilterMode.ALL,
    val sortMode: MediaSortMode = MediaSortMode.DATE_DESC,
    val viewMode: MediaViewMode = MediaViewMode.GALLERY,
    val thumbnails: Map<String, Bitmap> = emptyMap(),
    val previewDialog: MediaPreviewDialogState? = null,
    val renameTarget: StationMediaItem? = null
)

/**
 * ViewModel екрана роботи з фотографіями та документами енергетичних об'єктів (ПЗ №23).
 */
class MediaVaultViewModel(
    private val repository: StationMediaRepository
) : ViewModel() {

    private val localState = MutableStateFlow(MediaUiLocalState())
    private var pendingCameraFile: File? = null

    val uiState: StateFlow<MediaVaultUiState> = combine(
        repository.state,
        localState
    ) { repo, local ->
        val filtered = MediaValidationPolicy.filterAndSort(
            items = repo.items,
            filterMode = local.filterMode,
            stationFilter = local.stationFilter,
            sortMode = local.sortMode
        )
        MediaVaultUiState(
            totalCount = repo.items.size,
            filteredItems = filtered,
            selectedStation = local.selectedStation,
            stationFilter = local.stationFilter,
            filterMode = local.filterMode,
            sortMode = local.sortMode,
            viewMode = local.viewMode,
            thumbnails = local.thumbnails,
            previewDialog = local.previewDialog,
            renameTarget = local.renameTarget,
            statusMessage = repo.statusMessage,
            errorMessage = repo.errorMessage,
            isBusy = repo.isBusy
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MediaVaultUiState()
    )

    init {
        viewModelScope.launch {
            repository.ensureInitialized()
            repository.state.collect { repoState ->
                repoState.items.forEach { item ->
                    if (!localState.value.thumbnails.containsKey(item.id)) {
                        launch {
                            val bmp = repository.loadThumbnail(item)
                            if (bmp != null) {
                                localState.update { curr ->
                                    curr.copy(thumbnails = curr.thumbnails + (item.id to bmp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun selectUploadStation(station: String) {
        localState.update { it.copy(selectedStation = station) }
    }

    fun setStationFilter(station: String?) {
        localState.update { it.copy(stationFilter = station) }
    }

    fun setFilterMode(mode: MediaFilterMode) {
        localState.update { it.copy(filterMode = mode) }
    }

    fun setSortMode(mode: MediaSortMode) {
        localState.update { it.copy(sortMode = mode) }
    }

    fun setViewMode(mode: MediaViewMode) {
        localState.update { it.copy(viewMode = mode) }
    }

    fun prepareCameraUri(): Uri {
        val (file, uri) = repository.createCameraCaptureTarget()
        pendingCameraFile = file
        return uri
    }

    fun onCameraCaptured(success: Boolean) {
        val file = pendingCameraFile
        pendingCameraFile = null
        if (success && file != null) {
            viewModelScope.launch {
                repository.commitCameraPhoto(file, localState.value.selectedStation)
            }
        }
    }

    fun importUri(uri: Uri) {
        viewModelScope.launch {
            repository.importFromUri(uri, localState.value.selectedStation)
        }
    }

    fun openRenameDialog(item: StationMediaItem) {
        localState.update { it.copy(renameTarget = item) }
    }

    fun dismissRenameDialog() {
        localState.update { it.copy(renameTarget = null) }
    }

    fun confirmRename(newName: String) {
        val target = localState.value.renameTarget ?: return
        localState.update { it.copy(renameTarget = null) }
        viewModelScope.launch {
            repository.renameItem(target.id, newName)
        }
    }

    fun deleteItem(item: StationMediaItem) {
        viewModelScope.launch {
            repository.deleteItem(item.id)
        }
    }

    fun openPreview(item: StationMediaItem) {
        localState.update {
            it.copy(previewDialog = MediaPreviewDialogState(item = item, isLoading = true))
        }
        loadPreviewPage(item, 0)
    }

    fun changePreviewPdfPage(delta: Int) {
        val current = localState.value.previewDialog ?: return
        val next = (current.currentPage + delta).coerceIn(0, (current.totalPages - 1).coerceAtLeast(0))
        if (next != current.currentPage) {
            loadPreviewPage(current.item, next)
        }
    }

    fun dismissPreview() {
        localState.update { it.copy(previewDialog = null) }
    }

    fun shareUriFor(item: StationMediaItem): Uri = repository.getShareUri(item)

    private fun loadPreviewPage(item: StationMediaItem, pageIndex: Int) {
        viewModelScope.launch {
            if (item.mediaType == StationMediaType.DOCX_DOCUMENT) {
                val text = repository.extractDocxPreviewText(item)
                localState.update {
                    it.copy(
                        previewDialog = MediaPreviewDialogState(
                            item = item,
                            docxText = text,
                            isLoading = false
                        )
                    )
                }
            } else {
                val (bmp, total) = repository.loadFullPreview(item, pageIndex)
                localState.update {
                    it.copy(
                        previewDialog = MediaPreviewDialogState(
                            item = item,
                            bitmap = bmp,
                            currentPage = pageIndex,
                            totalPages = total.coerceAtLeast(1),
                            isLoading = false
                        )
                    )
                }
            }
        }
    }

    class Factory(
        private val repository: StationMediaRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MediaVaultViewModel(repository) as T
        }
    }
}
