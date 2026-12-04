package com.vani.assistant

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

@Composable
internal fun VaniTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) VaniDark else VaniLight, content = content)
}

@Composable
internal fun VaniHeader(
    title: String,
    subtitle: String,
    power: AssistantPower,
    onBack: (() -> Unit)? = null,
    backLabel: String = "Back to chat",
) {
    Column(Modifier.fillMaxWidth()) {
        if (onBack != null) {
            TextButton(onClick = onBack, modifier = Modifier.padding(start = 12.dp).heightIn(min = 48.dp)) {
                VaniActionLabel(R.drawable.ic_symbol_arrow_back, backLabel)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (power.enabled) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            ) {
                Row(
                    Modifier.testTag("vani-master-toggle")
                        .semantics {
                            contentDescription = "Vani power"
                            stateDescription = if (power.enabled) "Ready" else "Paused"
                        }
                        .toggleable(value = power.enabled, role = Role.Switch, onValueChange = power::setEnabled)
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(if (power.enabled) "On" else "Off", style = MaterialTheme.typography.labelLarge)
                    Switch(checked = power.enabled, onCheckedChange = null)
                }
            }
        }
    }
}

@Composable
internal fun VaniCard(
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (emphasized) colors.primaryContainer else colors.surfaceContainerLow,
            contentColor = if (emphasized) colors.onPrimaryContainer else colors.onSurface,
        ),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

@Composable
internal fun VaniNotice(message: String, modifier: Modifier = Modifier) {
    if (message.isBlank()) return
    Surface(
        modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(message, Modifier.padding(horizontal = 14.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun VaniSectionTitle(title: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
}

@Composable
internal fun PausedVani(power: AssistantPower, modifier: Modifier = Modifier) {
    VaniCard(modifier) {
        VaniSectionTitle("Vani is paused")
        Text("Resume when you’re ready to ask a question or use a tool.", style = MaterialTheme.typography.bodyMedium)
        Button(onClick = { power.setEnabled(true) }) { VaniActionLabel(R.drawable.ic_symbol_power_settings_new, "Resume Vani") }
    }
}

private val VaniLight = lightColorScheme(
    primary = Color(0xFF164F48),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCEEDE1),
    onPrimaryContainer = Color(0xFF123C34),
    secondaryContainer = Color(0xFFD9ECE6),
    onSecondaryContainer = Color(0xFF1D3933),
    surface = Color(0xFFF7FAF8),
    surfaceContainer = Color(0xFFE5EFE9),
    surfaceContainerLow = Color(0xFFEEF4F0),
    surfaceVariant = Color(0xFFE1EBE6),
    onSurfaceVariant = Color(0xFF3E514A),
)

private val VaniDark = darkColorScheme(
    primary = Color(0xFF9EDFCB),
    onPrimary = Color(0xFF07392F),
    primaryContainer = Color(0xFF244D41),
    onPrimaryContainer = Color(0xFFC8F3E5),
    secondaryContainer = Color(0xFF304B44),
    onSecondaryContainer = Color(0xFFCCE8DF),
    surface = Color(0xFF101B18),
    surfaceContainer = Color(0xFF1E2D28),
    surfaceContainerLow = Color(0xFF182521),
    surfaceVariant = Color(0xFF2B3D36),
    onSurfaceVariant = Color(0xFFBCCDCA),
)
