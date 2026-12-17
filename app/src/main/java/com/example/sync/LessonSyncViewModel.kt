package com.example.sync

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SyncUiState(
  val syncUrl: String = "",
  val autoSync: Boolean = true,
  val isSyncing: Boolean = false,
  val lastSyncedEpochMs: Long = 0L,
  val lastLessonCount: Int = 0,
  val showDialog: Boolean = false,
  val errorMessage: String? = null,
  val snackbarMessage: String? = null,
  val reloadToken: Int = 0
)

class LessonSyncViewModel(application: Application) : AndroidViewModel(application) {

  val repository = LessonSyncRepository(application)

  private val _uiState = MutableStateFlow(
    SyncUiState(
      syncUrl = repository.getSavedUrl(),
      autoSync = repository.isAutoSyncEnabled(),
      lastSyncedEpochMs = repository.getLastSyncedEpochMs(),
      lastLessonCount = repository.getLastLessonCount()
    )
  )
  val uiState: StateFlow<SyncUiState> = _uiState.asStateFlow()

  private var lastAutoAttemptMs = 0L

  fun maybeAutoSyncOnResume() {
    val url = repository.getSavedUrl()
    if (url.isBlank() || !repository.isAutoSyncEnabled()) return
    if (_uiState.value.isSyncing) return
    val now = System.currentTimeMillis()
    if (now - lastAutoAttemptMs < 30_000L) return
    lastAutoAttemptMs = now
    syncNow(url = url, autoSync = true, silentIfUnchanged = true)
  }

  fun openSyncDialog() {
    _uiState.update {
      it.copy(
        showDialog = true,
        errorMessage = null,
        syncUrl = repository.getSavedUrl(),
        autoSync = repository.isAutoSyncEnabled()
      )
    }
  }

  fun dismissSyncDialog() {
    _uiState.update { it.copy(showDialog = false, errorMessage = null) }
  }

  fun syncNow(url: String, autoSync: Boolean, silentIfUnchanged: Boolean = false) {
    val cleanUrl = url.trim()
    repository.saveSettings(cleanUrl, autoSync)
    _uiState.update {
      it.copy(
        syncUrl = cleanUrl,
        autoSync = autoSync,
        isSyncing = true,
        errorMessage = null
      )
    }

    viewModelScope.launch {
      val result = repository.syncFromRemote(cleanUrl)
      result.fold(
        onSuccess = { outcome ->
          val msg = when {
            outcome.updatedCount > 0 ->
              "Updated ${outcome.totalLessons} lessons from GitHub."
            !silentIfUnchanged ->
              "Already up to date (${outcome.totalLessons} lessons)."
            else -> null
          }
          _uiState.update { current ->
            current.copy(
              isSyncing = false,
              lastSyncedEpochMs = repository.getLastSyncedEpochMs(),
              lastLessonCount = outcome.totalLessons,
              showDialog = false,
              errorMessage = null,
              snackbarMessage = msg,
              reloadToken = if (outcome.updatedCount > 0) current.reloadToken + 1 else current.reloadToken
            )
          }
        },
        onFailure = { err ->
          _uiState.update { current ->
            current.copy(
              isSyncing = false,
              errorMessage = if (silentIfUnchanged) null else (err.message ?: "Sync failed. Check your internet or URL.")
            )
          }
        }
      )
    }
  }

  fun resetToBuiltIn() {
    viewModelScope.launch {
      repository.clearSyncedCache()
      repository.saveSettings("", true)
      _uiState.update { current ->
        current.copy(
          syncUrl = "",
          autoSync = true,
          lastSyncedEpochMs = 0L,
          lastLessonCount = 0,
          showDialog = false,
          errorMessage = null,
          snackbarMessage = "Restored built-in lessons.",
          reloadToken = current.reloadToken + 1
        )
      }
    }
  }

  fun consumeSnackbar() {
    _uiState.update { it.copy(snackbarMessage = null) }
  }
}
