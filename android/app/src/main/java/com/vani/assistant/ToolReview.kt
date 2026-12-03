package com.vani.assistant

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

@Composable
internal fun ToolReview(offer: ActionOffer?, dismiss: () -> Unit, confirm: (ActionOffer) -> Unit) {
    if (offer == null) return
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Review Android action") },
        text = { Text(offer.action.preview()) },
        confirmButton = { TextButton(onClick = { confirm(offer) }) { Text("Continue") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
}
