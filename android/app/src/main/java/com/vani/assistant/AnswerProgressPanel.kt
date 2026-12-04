package com.vani.assistant

import android.os.SystemClock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
internal fun AnswerProgressPanel(
    stage: LocalAnswerStage,
    draft: String,
    onStop: () -> Unit,
) {
    val hasDraft = draft.isNotBlank()
    var takingLonger by remember { mutableStateOf(false) }
    LaunchedEffect(stage, draft) {
        takingLonger = false
        delay(12_000)
        takingLonger = true
    }
    val title = when (stage) {
        LocalAnswerStage.Waiting -> "Preparing your answer"
        LocalAnswerStage.Loading -> "Opening the offline model"
        LocalAnswerStage.Generating -> if (hasDraft) "Writing your answer" else "Working on your answer"
    }
    val detail = when {
        takingLonger -> "This is taking longer than usual. You can stop and try again."
        stage == LocalAnswerStage.Loading -> "The first answer can take longer."
        else -> "Running on this device."
    }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("answer-progress"),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            Column(
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onStop) { VaniActionLabel(R.drawable.ic_symbol_stop_circle, "Stop") }
        }
    }
}


/** Stop only when the engine has not advanced a phase or produced text for a full timeout. */
internal suspend fun awaitLocalAnswerStall(
    now: () -> Long = SystemClock::elapsedRealtime,
    pause: suspend (Long) -> Unit = { delay(it) },
    lastProgress: () -> Long,
) {
    while (true) {
        val remaining = LOCAL_ANSWER_TIMEOUT_MS - (now() - lastProgress())
        if (remaining <= 0) return
        pause(remaining)
    }
}
