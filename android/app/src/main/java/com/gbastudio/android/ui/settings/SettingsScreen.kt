package com.gbastudio.android.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gbastudio.android.LocaleManager
import com.gbastudio.android.R
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    language: String,
    onLanguage: (String) -> Unit,
    buttonVibration: Boolean,
    onButtonVibration: (Boolean) -> Unit,
    fastForwardVolume: Float,
    onFastForwardVolume: (Float) -> Unit,
    muteHighSpeed: Boolean,
    onMuteHighSpeed: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(40.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
            }
            Spacer(Modifier.width(4.dp))
            Text(
                stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.settings_language),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.62f),
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        // A card of rows rather than a dropdown: three choices fit, and each row
        // shows the language in its own script so it can be found by eye.
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().align(Alignment.CenterHorizontally),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
        ) {
            Column(Modifier.selectableGroup()) {
                LanguageRow(stringResource(R.string.language_system), LocaleManager.SYSTEM, language, onLanguage)
                LanguageRow(stringResource(R.string.language_zh), LocaleManager.CHINESE, language, onLanguage)
                LanguageRow(stringResource(R.string.language_en), LocaleManager.ENGLISH, language, onLanguage)
            }
        }
        Spacer(Modifier.height(20.dp))
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().align(Alignment.CenterHorizontally),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 1.dp,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .toggleable(value = buttonVibration, role = Role.Switch, onValueChange = onButtonVibration)
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_button_vibration), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.settings_button_vibration_summary),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = buttonVibration, onCheckedChange = null)
            }
        }
        Spacer(Modifier.height(20.dp))
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().align(Alignment.CenterHorizontally),
            shape = RoundedCornerShape(20.dp),
            tonalElevation = 1.dp,
        ) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                val volumeLabel = stringResource(R.string.settings_fast_forward_volume)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(volumeLabel, style = MaterialTheme.typography.bodyLarge)
                    Text("${(fastForwardVolume * 100).roundToInt()}%")
                }
                Slider(
                    value = fastForwardVolume, onValueChange = onFastForwardVolume,
                    modifier = Modifier.semantics { contentDescription = volumeLabel },
                )
                Row(
                    Modifier.fillMaxWidth().toggleable(
                        value = muteHighSpeed, role = Role.Switch, onValueChange = onMuteHighSpeed,
                    ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.settings_mute_high_speed), modifier = Modifier.weight(1f))
                    Switch(checked = muteHighSpeed, onCheckedChange = null)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun LanguageRow(label: String, tag: String, current: String, onPick: (String) -> Unit) {
    val selected = tag == current
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = { if (!selected) onPick(tag) })
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (selected) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary) {
                    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
            } else {
                Box(Modifier.size(22.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape))
            }
        }
    }
}
