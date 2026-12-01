package com.gbastudio.android.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.gbastudio.android.AppContainer
import com.gbastudio.android.data.Game
import com.gbastudio.android.data.ImportFailure
import com.gbastudio.android.data.ImportResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class LibraryUiState(
    val importing: Boolean = false,
    val message: String? = null,
    val importFailure: ImportFailure? = null,
    val pendingDelete: Game? = null,
    val busy: Boolean = false,
)

class LibraryViewModel(private val container: AppContainer) : ViewModel() {

    val games: StateFlow<List<Game>> = container.gameRepository.observeLibrary()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val mostRecent: StateFlow<Game?> = container.gameRepository.observeMostRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            container.gameRepository.recoverPendingDeletes()
            container.gameRepository.pruneMissingRoms()
        }
    }

    fun importRom(uri: Uri) {
        if (_uiState.value.importing) return
        _uiState.value = _uiState.value.copy(importing = true, message = null, importFailure = null)
        viewModelScope.launch {
            when (val result = container.importer.import(uri)) {
                is ImportResult.Imported -> _uiState.value = _uiState.value.copy(
                    importing = false,
                    message = if (result.alreadyPresent) "already_present" else "imported",
                )
                is ImportResult.Rejected -> _uiState.value = _uiState.value.copy(
                    importing = false,
                    importFailure = result.reason,
                )
                is ImportResult.Failed -> _uiState.value = _uiState.value.copy(
                    importing = false,
                    message = result.message,
                )
                ImportResult.Cancelled -> _uiState.value = _uiState.value.copy(importing = false)
            }
        }
    }

    fun requestDelete(game: Game) {
        _uiState.value = _uiState.value.copy(pendingDelete = game)
    }

    fun cancelDelete() {
        _uiState.value = _uiState.value.copy(pendingDelete = null)
    }

    fun confirmDelete() {
        val game = _uiState.value.pendingDelete ?: return
        _uiState.value = _uiState.value.copy(pendingDelete = null, busy = true)
        viewModelScope.launch {
            container.session.close()
            container.gameRepository.delete(game.sha256)
            _uiState.value = _uiState.value.copy(busy = false)
        }
    }

    fun consumeMessage() {
        _uiState.value = _uiState.value.copy(message = null, importFailure = null)
    }

    fun romPath(sha: String): String = container.storage.romFile(sha).absolutePath

    fun markPlayed(sha: String) {
        viewModelScope.launch { container.gameRepository.markPlayed(sha) }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            LibraryViewModel(container) as T
    }
}
