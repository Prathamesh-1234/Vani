package com.vani.assistant

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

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
            androidx.compose.foundation.layout.Column {
                Text(offer.action.preview())
                TextButton(onClick = onPause) { Text("Pause Vani") }
            }
        },
        confirmButton = { TextButton(onClick = { confirm(offer) }) { Text("Continue") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
}
