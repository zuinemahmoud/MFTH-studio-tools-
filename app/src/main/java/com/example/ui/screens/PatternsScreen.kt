package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ProjectSummary
import com.example.sequencer.DrumKitType
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.ui.theme.PulseForgeTheme

@Composable
fun PatternsScreen(
    project: ProjectState,
    projects: List<ProjectSummary>,
    activeSongIndex: Int,
    onSelectPattern: (String) -> Unit,
    onCreatePattern: () -> Unit,
    onDuplicatePattern: (String) -> Unit,
    onRenamePattern: (patternId: String, newName: String) -> Unit,
    onDeletePattern: (String) -> Unit,
    onAddPatternToSong: (String) -> Unit,
    onRemoveSongEntry: (String) -> Unit,
    onCycleSongRepeats: (String) -> Unit,
    onClearSongChain: () -> Unit,
    onCreateProject: (name: String, kit: DrumKitType) -> Unit,
    onLoadProject: (String) -> Unit,
    onRenameCurrentProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    var renamingPattern by remember { mutableStateOf<PatternData?>(null) }
    var showNewProjectDialog by remember { mutableStateOf(false) }
    var showRenameProjectDialog by remember { mutableStateOf(false) }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        // Section Patterns
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.patterns_section_title, project.patterns.size),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.accentPrimary,
                )
                Button(
                    onClick = onCreatePattern,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.accentPrimary,
                        contentColor = tokens.background,
                    ),
                    modifier = Modifier.testTag("create_pattern_button"),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.action_new))
                }
            }
        }

        items(project.patterns, key = { it.id }) { pat ->
            val isActive = pat.id == project.activePatternId
            val activeStepsCount = pat.tracks.sumOf { trk ->
                trk.steps.take(trk.safeLength).count { it.active }
            }
            Surface(
                color = if (isActive) tokens.surfaceHighest else tokens.surfaceElevated,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (isActive) 1.5.dp else 1.dp,
                        color = if (isActive) tokens.accentPrimary else tokens.border,
                        shape = RoundedCornerShape(12.dp),
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectPattern(pat.id) }
                    .testTag("pattern_card_${pat.orderIndex}"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = pat.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isActive) tokens.accentPrimary else tokens.textPrimary,
                        )
                        Text(
                            text = "${pat.timeSignature.displayLabel()} · ${pat.safeLength} pas · $activeStepsCount notes",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                        )
                    }
                    IconButton(onClick = { onAddPatternToSong(pat.id) }) {
                        Icon(
                            Icons.Filled.PlaylistAdd,
                            contentDescription = stringResource(R.string.patterns_add_to_song),
                            tint = tokens.accentSuccess,
                        )
                    }
                    IconButton(onClick = { renamingPattern = pat }) {
                        Icon(
                            Icons.Filled.Edit,
                            contentDescription = stringResource(R.string.action_rename),
                            tint = tokens.textSecondary,
                        )
                    }
                    IconButton(onClick = { onDuplicatePattern(pat.id) }) {
                        Icon(
                            Icons.Filled.ContentCopy,
                            contentDescription = stringResource(R.string.action_duplicate),
                            tint = tokens.textSecondary,
                        )
                    }
                    IconButton(
                        onClick = { onDeletePattern(pat.id) },
                        enabled = project.patterns.size > 1,
                    ) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = if (project.patterns.size > 1) tokens.accentDanger else tokens.textMuted,
                        )
                    }
                }
            }
        }

        // Section Chaîne de morceau (Song mode)
        item {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.patterns_song_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.accentSuccess,
                )
                if (project.songChain.isNotEmpty()) {
                    TextButton(onClick = onClearSongChain) {
                        Text(stringResource(R.string.patterns_song_clear), color = tokens.accentDanger)
                    }
                }
            }
            if (project.songChain.isEmpty()) {
                Surface(
                    color = tokens.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, tokens.border, RoundedCornerShape(12.dp)),
                ) {
                    Text(
                        text = stringResource(R.string.patterns_song_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.textMuted,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    project.songChain.forEachIndexed { idx, entry ->
                        val patName = project.patterns.firstOrNull { it.id == entry.patternId }?.name ?: "?"
                        val isPlayingEntry = project.songMode && idx == activeSongIndex
                        Surface(
                            color = if (isPlayingEntry) tokens.accentSuccess.copy(alpha = 0.25f) else tokens.surfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.border(
                                width = if (isPlayingEntry) 1.5.dp else 1.dp,
                                color = if (isPlayingEntry) tokens.accentSuccess else tokens.borderBright,
                                shape = RoundedCornerShape(10.dp),
                            ),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                            ) {
                                Column(
                                    modifier = Modifier.clickable { onCycleSongRepeats(entry.id) },
                                ) {
                                    Text(
                                        text = "${idx + 1}. $patName",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (isPlayingEntry) tokens.accentSuccess else tokens.textPrimary,
                                    )
                                    Text(
                                        text = "×${entry.repeats} mes.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.textSecondary,
                                    )
                                }
                                IconButton(onClick = { onRemoveSongEntry(entry.id) }) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = stringResource(R.string.action_delete),
                                        tint = tokens.textMuted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Section Projets locaux Room
        item {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.patterns_projects_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.accentSecondary,
                    )
                    Text(
                        text = stringResource(R.string.patterns_saved_auto),
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.accentSuccess,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = { showRenameProjectDialog = true }) {
                        Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.action_rename), tint = tokens.textSecondary)
                    }
                    Button(
                        onClick = { showNewProjectDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accentSecondary,
                            contentColor = tokens.textPrimary,
                        ),
                        modifier = Modifier.testTag("new_project_button"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.action_new))
                    }
                }
            }
        }

        items(projects, key = { it.id }) { summary ->
            val isCurrent = summary.id == project.id
            Surface(
                color = if (isCurrent) tokens.surfaceHighest else tokens.surfaceElevated,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = if (isCurrent) 1.5.dp else 1.dp,
                        color = if (isCurrent) tokens.accentSecondary else tokens.border,
                        shape = RoundedCornerShape(12.dp),
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { if (!isCurrent) onLoadProject(summary.id) },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Icon(
                        Icons.Filled.FolderOpen,
                        contentDescription = null,
                        tint = if (isCurrent) tokens.accentSecondary else tokens.textMuted,
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = summary.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (isCurrent) tokens.accentSecondary else tokens.textPrimary,
                        )
                        Text(
                            text = "${summary.bpm} BPM · ${stringResource(summary.kitType.labelRes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textSecondary,
                        )
                    }
                    IconButton(
                        onClick = { onDeleteProject(summary.id) },
                        enabled = projects.size > 1,
                    ) {
                        Icon(
                            Icons.Filled.Delete,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = if (projects.size > 1) tokens.accentDanger else tokens.textMuted,
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(12.dp)) }
    }

    renamingPattern?.let { pat ->
        var text by remember(pat.id) { mutableStateOf(pat.name) }
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        val dismiss: () -> Unit = {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            renamingPattern = null
        }
        DisposableEffect(pat.id) { onDispose { keyboardController?.hide() } }
        AlertDialog(
            onDismissRequest = dismiss,
            containerColor = tokens.surfaceElevated,
            title = { Text(stringResource(R.string.action_rename)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.patterns_pattern_name_hint)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenamePattern(pat.id, text)
                        dismiss()
                    },
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = dismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showRenameProjectDialog) {
        var text by remember(project.id) { mutableStateOf(project.name) }
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        val dismiss: () -> Unit = {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            showRenameProjectDialog = false
        }
        DisposableEffect(Unit) { onDispose { keyboardController?.hide() } }
        AlertDialog(
            onDismissRequest = dismiss,
            containerColor = tokens.surfaceElevated,
            title = { Text(stringResource(R.string.action_rename)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.patterns_project_name_hint)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameCurrentProject(text)
                        dismiss()
                    },
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = dismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showNewProjectDialog) {
        var name by remember { mutableStateOf("Session ${projects.size + 1}") }
        var kit by remember { mutableStateOf(DrumKitType.TR_808) }
        val focusManager = LocalFocusManager.current
        val keyboardController = LocalSoftwareKeyboardController.current
        val dismiss: () -> Unit = {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            showNewProjectDialog = false
        }
        DisposableEffect(Unit) { onDispose { keyboardController?.hide() } }
        AlertDialog(
            onDismissRequest = dismiss,
            containerColor = tokens.surfaceElevated,
            title = { Text(stringResource(R.string.patterns_new_project)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.patterns_project_name_hint)) },
                        singleLine = true,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        DrumKitType.entries.forEach { k ->
                            FilterChip(
                                selected = kit == k,
                                onClick = { kit = k },
                                label = { Text(stringResource(k.labelRes), style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCreateProject(name, kit)
                        dismiss()
                    },
                ) { Text(stringResource(R.string.action_new)) }
            },
            dismissButton = {
                TextButton(onClick = dismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}
