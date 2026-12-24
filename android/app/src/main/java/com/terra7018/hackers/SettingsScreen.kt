package com.terra7018.hackers

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
fun SettingsScreen(
    settings: UserSettings,
    update: ((UserSettings) -> UserSettings) -> Unit,
    modifier: Modifier,
) {
    Box(
        modifier.verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(vertical = 12.dp),
        ) {
            Heading("Appearance")
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp).selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ThemeMode.entries.forEach { theme ->
                    FilterChip(
                        selected = theme == settings.theme,
                        onClick = { update { it.copy(theme = theme) } },
                        label = { Text(theme.label) },
                        modifier = Modifier.semantics { role = Role.RadioButton },
                    )
                }
            }
            Setting("Compact feed", settings.compact) { checked -> update { it.copy(compact = checked) } }
            Heading("Feed")
            Setting("Remember last category", settings.rememberCategory) { checked ->
                update { it.copy(rememberCategory = checked) }
            }
            Setting("Dim read stories", settings.dimRead) { checked -> update { it.copy(dimRead = checked) } }
            Setting("Open articles by default", settings.openArticlesByDefault) { checked ->
                update { it.copy(openArticlesByDefault = checked) }
            }
            Heading("Browser")
            Setting("Open links in external browser", settings.externalBrowser) { checked ->
                update { it.copy(externalBrowser = checked) }
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { heading() },
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall,
    )
}

@Composable
private fun Setting(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChecked)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
