package com.vani.assistant

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

@Composable
internal fun ToolReview(
    offer: ActionOffer?,
    dismiss: () -> Unit,
    confirm: (ActionOffer) -> Unit,
    onPause: () -> Unit,
) {
    if (offer == null) return
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Review Android action") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(offer.action.preview())
                TextButton(onClick = onPause) { Text("Pause Vani") }
            }
        },
        confirmButton = { Button(onClick = { confirm(offer) }) { VaniActionLabel(R.drawable.ic_symbol_check, offer.action.confirmLabel()) } },
        dismissButton = { TextButton(onClick = dismiss) { VaniActionLabel(R.drawable.ic_symbol_close, "Cancel") } },
    )
}

private fun AndroidAction.confirmLabel(): String = when (this) {
    AndroidAction.CalendarToday -> "Show events"
    is AndroidAction.DraftEvent -> "Open Calendar"
    is AndroidAction.Note -> "Save note"
    AndroidAction.PickContact -> "Choose contact"
    is AndroidAction.Dial -> "Open dialer"
    is AndroidAction.Sms -> "Open message draft"
    is AndroidAction.Directions -> "Open Maps"
    is AndroidAction.Timer, is AndroidAction.Alarm -> "Open Clock"
    is AndroidAction.Settings -> "Open settings"
    AndroidAction.Camera -> "Open camera"
}
