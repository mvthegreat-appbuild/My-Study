package com.example.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date

@Composable
fun SyncSettingsDialog(
  state: SyncUiState,
  onDismiss: () -> Unit,
  onSaveAndSync: (url: String, autoSync: Boolean) -> Unit,
  onResetToBuiltIn: () -> Unit
) {
  var urlText by remember(state.syncUrl, state.showDialog) { mutableStateOf(state.syncUrl) }
  var autoSyncChecked by remember(state.autoSync, state.showDialog) { mutableStateOf(state.autoSync) }

  AlertDialog(
    onDismissRequest = { if (!state.isSyncing) onDismiss() },
    icon = {
      Icon(
        imageVector = Icons.Rounded.CloudSync,
        contentDescription = "GitHub Auto-Sync",
        tint = MaterialTheme.colorScheme.primary
      )
    },
    title = {
      Text(
        text = "GitHub Auto-Sync",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
      ) {
        Text(
          text = "Paste your GitHub repository or GitHub Pages link once. Any new lessons or home page updates you push will sync automatically when online.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
          value = urlText,
          onValueChange = { urlText = it },
          label = { Text("GitHub or Pages URL") },
          placeholder = { Text("https://github.com/user/my-study") },
          singleLine = true,
          enabled = !state.isSyncing,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("sync_url_input")
        )

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween
        ) {
          Text(
            text = "Auto-sync on app open",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
          )
          Spacer(modifier = Modifier.width(12.dp))
          Switch(
            checked = autoSyncChecked,
            onCheckedChange = { autoSyncChecked = it },
            enabled = !state.isSyncing,
            modifier = Modifier.testTag("auto_sync_switch")
          )
        }

        if (state.lastSyncedEpochMs > 0L) {
          val formattedDate = remember(state.lastSyncedEpochMs) {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
              .format(Date(state.lastSyncedEpochMs))
          }
          Text(
            text = "Last synced: $formattedDate (${state.lastLessonCount} lessons)",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
          )
        }

        if (!state.errorMessage.isNullOrBlank()) {
          Text(
            text = state.errorMessage,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
          )
        }

        if (state.syncUrl.isNotBlank() || state.lastSyncedEpochMs > 0L) {
          Spacer(modifier = Modifier.height(2.dp))
          TextButton(
            onClick = onResetToBuiltIn,
            enabled = !state.isSyncing,
            modifier = Modifier.testTag("reset_sync_button")
          ) {
            Text("Reset to built-in lessons")
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSaveAndSync(urlText, autoSyncChecked) },
        enabled = !state.isSyncing && urlText.isNotBlank(),
        modifier = Modifier.testTag("save_sync_button")
      ) {
        if (state.isSyncing) {
          CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text("Syncing...")
        } else {
          Text("Save & Sync")
        }
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !state.isSyncing,
        modifier = Modifier.testTag("cancel_sync_button")
      ) {
        Text("Close")
      }
    }
  )
}
