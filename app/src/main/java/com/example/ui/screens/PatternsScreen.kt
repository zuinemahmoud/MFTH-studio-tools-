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
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ProjectSummary
import com.example.sequencer.ArrangementPreset
import com.example.sequencer.DrumKitType
import com.example.sequencer.PatternData
import com.example.sequencer.ProjectState
import com.example.sequencer.SongEntry
import com.example.sequencer.SongSectionType
import com.example.sequencer.SongStem
import com.example.sequencer.SongTimelinePlanner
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
    onMoveSongEntry: (Int, Int) -> Unit = { _, _ -> },
    onDuplicateSongEntry: (String) -> Unit = {},
    onApplyArrangementPreset: (ArrangementPreset) -> Unit = {},
    onToggleSongMode: () -> Unit = {},
    onToggleSongEntryStemMute: (entryId: String, stem: SongStem) -> Unit = { _, _ -> },
    onJumpToSongEntry: (Int) -> Unit = {},
    onSetPatternLength: (patternId: String, length: Int) -> Unit = { _, _ -> },
    onSyncAllModulesLength: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    var renamingPattern by remember { mutableStateOf<PatternData?>(null) }
    var showNewProjectDialog by remember { mutableStateOf(false) }
    var showRenameProjectDialog by remember { mutableStateOf(false) }

    val sortedChain = remember(project.songChain) { project.songChain.sortedBy { it.orderIndex } }
    val totalBars = remember(sortedChain, project.patterns) {
        SongTimelinePlanner.totalBars(sortedChain, project.patterns)
    }
    val totalSteps = remember(sortedChain, project.patterns) {
        SongTimelinePlanner.totalSteps(sortedChain, project.patterns)
    }
    val estSeconds = remember(sortedChain, project.patterns, project.bpm) {
        SongTimelinePlanner.estimateDurationSeconds(sortedChain, project.patterns, project.bpm)
    }
    val estLabel = remember(estSeconds) {
        val secs = estSeconds.toInt().coerceAtLeast(0)
        val m = secs / 60
        val s = secs % 60
        String.format(java.util.Locale.FRANCE, "%d:%02d", m, s)
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        // Section 1 : Arrangeur Multi-Pistes (Timeline 16 / 32 / 64 pas)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.patterns_song_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.accentSuccess,
                        )
                        if (sortedChain.isNotEmpty()) {
                            Text(
                                text = "$totalSteps pas · $totalBars mes. · ≈ $estLabel (${project.bpm} BPM)",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = project.songMode,
                            onClick = onToggleSongMode,
                            label = {
                                Text(
                                    text = if (project.songMode) "Morceau ON" else "Morceau OFF",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.accentSuccess.copy(alpha = 0.25f),
                                selectedLabelColor = tokens.accentSuccess,
                            ),
                            modifier = Modifier.testTag("arranger_song_mode_toggle"),
                        )
                        if (sortedChain.isNotEmpty()) {
                            TextButton(onClick = onClearSongChain) {
                                Text(stringResource(R.string.patterns_song_clear), color = tokens.accentDanger)
                            }
                        }
                    }
                }

                // Structures prêtes à l'emploi (incl. Progressif 32/64) + Alignement global des pas
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    val activeLen = project.activePattern?.safeLength ?: 16
                    listOf(16, 32, 64).forEach { len ->
                        FilterChip(
                            selected = activeLen == len &&
                                project.bassPattern.safeLength == len &&
                                project.synthPattern.safeLength == len,
                            onClick = { onSyncAllModulesLength(len) },
                            label = {
                                Text(
                                    "Tout ${len}p",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = tokens.accentPrimary.copy(alpha = 0.24f),
                                selectedLabelColor = tokens.accentPrimary,
                            ),
                            modifier = Modifier.testTag("patterns_sync_len_$len"),
                        )
                    }
                    ArrangementPreset.entries.forEach { preset ->
                        val shortTitle = when (preset) {
                            ArrangementPreset.RADIO_STRUCTURE -> "Structure Radio"
                            ArrangementPreset.CLUB_DROP -> "Club Drop"
                            ArrangementPreset.MINIMAL_LIVE -> "Live compact"
                            ArrangementPreset.PROGRESSIVE_64 -> "Progressif 32/64"
                            ArrangementPreset.AMAPIANO_JOURNEY -> "Amapiano 64"
                            ArrangementPreset.PHONK_DRIFT -> "Phonk Drift"
                            ArrangementPreset.DRILL_WAR_STORY -> "Drill Story"
                            ArrangementPreset.TECHNO_HYPNOSIS -> "Techno Hypnose"
                        }
                        FilterChip(
                            selected = false,
                            onClick = { onApplyArrangementPreset(preset) },
                            label = { Text(shortTitle, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.testTag("arrangement_preset_${preset.id}"),
                        )
                    }
                }

                if (sortedChain.isEmpty()) {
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
                    MultiTrackArrangerTimeline(
                        chain = sortedChain,
                        patterns = project.patterns,
                        songMode = project.songMode,
                        activeSongIndex = activeSongIndex,
                        onJumpToSection = onJumpToSongEntry,
                        onToggleStemMute = onToggleSongEntryStemMute,
                    )

                    // Cartes de contrôle par section (répétitions, ordre, duplication, suppression)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        sortedChain.forEachIndexed { idx, entry ->
                            val pat = project.patterns.firstOrNull { it.id == entry.patternId }
                            val patName = pat?.name ?: "?"
                            val secType = SongSectionType.inferFromPatternName(patName)
                            val isPlayingEntry = project.songMode && idx == activeSongIndex
                            val blockColor = sectionAccentColor(secType)
                            val entrySteps = SongTimelinePlanner.entrySteps(entry, project.patterns)

                            Surface(
                                color = if (isPlayingEntry) blockColor.copy(alpha = 0.22f) else tokens.surfaceElevated,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.border(
                                    width = if (isPlayingEntry) 1.5.dp else 1.dp,
                                    color = if (isPlayingEntry) blockColor else tokens.borderBright,
                                    shape = RoundedCornerShape(12.dp),
                                ),
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = "${idx + 1}. $patName (${entrySteps}p)",
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isPlayingEntry) blockColor else tokens.textPrimary,
                                            maxLines = 1,
                                        )
                                        Surface(
                                            color = blockColor.copy(alpha = 0.2f),
                                            shape = RoundedCornerShape(6.dp),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable { onCycleSongRepeats(entry.id) }
                                                .testTag("song_repeat_chip_$idx"),
                                        ) {
                                            Text(
                                                text = "×${entry.repeats}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = blockColor,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { onJumpToSongEntry(idx) },
                                        ) {
                                            Icon(
                                                Icons.Filled.PlayArrow,
                                                contentDescription = "Lire section ${idx + 1}",
                                                tint = if (isPlayingEntry) blockColor else tokens.accentSuccess,
                                            )
                                        }
                                        IconButton(
                                            onClick = { onMoveSongEntry(idx, idx - 1) },
                                            enabled = idx > 0,
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                                contentDescription = "Déplacer avant",
                                                tint = if (idx > 0) tokens.textPrimary else tokens.textMuted,
                                            )
                                        }
                                        IconButton(
                                            onClick = { onMoveSongEntry(idx, idx + 1) },
                                            enabled = idx < sortedChain.lastIndex,
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                contentDescription = "Déplacer après",
                                                tint = if (idx < sortedChain.lastIndex) tokens.textPrimary else tokens.textMuted,
                                            )
                                        }
                                        IconButton(onClick = { onDuplicateSongEntry(entry.id) }) {
                                            Icon(
                                                Icons.Filled.ContentCopy,
                                                contentDescription = "Dupliquer section",
                                                tint = tokens.accentPrimary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                        IconButton(onClick = { onRemoveSongEntry(entry.id) }) {
                                            Icon(
                                                Icons.Filled.Close,
                                                contentDescription = stringResource(R.string.action_delete),
                                                tint = tokens.textMuted,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Section 2 : Patterns (avec redimensionnement rapide 16p / 32p / 64p)
        item {
            Spacer(modifier = Modifier.height(4.dp))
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
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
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

                    // Sélecteur rapide de longueur 16 / 32 / 64 pas par pattern
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Longueur :",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.textMuted,
                        )
                        listOf(16, 32, 64).forEach { lenPreset ->
                            val selected = pat.safeLength == lenPreset
                            Surface(
                                color = if (selected) tokens.accentPrimary.copy(alpha = 0.22f) else tokens.surface,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .border(
                                        1.dp,
                                        if (selected) tokens.accentPrimary else tokens.border,
                                        RoundedCornerShape(6.dp),
                                    )
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onSetPatternLength(pat.id, lenPreset) }
                                    .testTag("pattern_len_${pat.orderIndex}_$lenPreset"),
                            ) {
                                Text(
                                    text = "${lenPreset}p",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) tokens.accentPrimary else tokens.textSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Section 3 : Projets locaux Room
        item {
            Spacer(modifier = Modifier.height(6.dp))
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

@Composable
private fun MultiTrackArrangerTimeline(
    chain: List<SongEntry>,
    patterns: List<PatternData>,
    songMode: Boolean,
    activeSongIndex: Int,
    onJumpToSection: (Int) -> Unit,
    onToggleStemMute: (entryId: String, stem: SongStem) -> Unit,
) {
    val tokens = PulseForgeTheme.tokens

    Surface(
        color = tokens.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
            .testTag("song_timeline_ribbon"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
        ) {
            // Colonne fixe des 3 pistes musicales
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.width(66.dp),
            ) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.height(48.dp),
                ) {
                    Text(
                        text = "Sections",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                    )
                }
                ArrangerLaneLabel(label = SongStem.DRUMS.label, accent = tokens.accentPrimary)
                ArrangerLaneLabel(label = SongStem.BASS.label, accent = tokens.accentWarning)
                ArrangerLaneLabel(label = SongStem.SYNTH.label, accent = tokens.accentSecondary)
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Grille horizontale défilable proportionnelle aux longueurs 16/32/64 pas × répétitions
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
            ) {
                chain.forEachIndexed { idx, entry ->
                    val pat = patterns.firstOrNull { it.id == entry.patternId }
                    val patName = pat?.name ?: "?"
                    val patLen = pat?.safeLength ?: 16
                    val secType = SongSectionType.inferFromPatternName(patName)
                    val isPlayingEntry = songMode && idx == activeSongIndex
                    val sectionColor = sectionAccentColor(secType)
                    val entryBars = SongTimelinePlanner.entryBars(entry, patterns)
                    val columnWidth = (88 + (entryBars.coerceIn(1, 16) * 14)).dp

                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.width(columnWidth),
                    ) {
                        // En-tête de section cliquable pour sauter directement à cette section
                        Surface(
                            color = if (isPlayingEntry) sectionColor.copy(alpha = 0.9f) else sectionColor.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .border(
                                    width = if (isPlayingEntry) 1.5.dp else 1.dp,
                                    color = sectionColor,
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onJumpToSection(idx) }
                                .testTag("arranger_section_header_$idx"),
                        ) {
                            Column(
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            ) {
                                Text(
                                    text = "${idx + 1}. $patName",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isPlayingEntry) tokens.background else tokens.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${patLen}p · ×${entry.repeats}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isPlayingEntry) tokens.background.copy(alpha = 0.85f) else sectionColor,
                                    maxLines = 1,
                                )
                            }
                        }

                        // Pistes 1..3 : Batterie / Basse / Synthé (clic = Mute/Active dans cette section)
                        ArrangerStemBlock(
                            muted = entry.muteDrums,
                            isPlayingSection = isPlayingEntry,
                            accent = tokens.accentPrimary,
                            label = "BAT",
                            testTag = "arranger_cell_${idx}_drums",
                            onClick = { onToggleStemMute(entry.id, SongStem.DRUMS) },
                        )
                        ArrangerStemBlock(
                            muted = entry.muteBass,
                            isPlayingSection = isPlayingEntry,
                            accent = tokens.accentWarning,
                            label = "BAS",
                            testTag = "arranger_cell_${idx}_bass",
                            onClick = { onToggleStemMute(entry.id, SongStem.BASS) },
                        )
                        ArrangerStemBlock(
                            muted = entry.muteSynth,
                            isPlayingSection = isPlayingEntry,
                            accent = tokens.accentSecondary,
                            label = "SYN",
                            testTag = "arranger_cell_${idx}_synth",
                            onClick = { onToggleStemMute(entry.id, SongStem.SYNTH) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArrangerLaneLabel(
    label: String,
    accent: Color,
) {
    val tokens = PulseForgeTheme.tokens
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(tokens.surfaceElevated)
            .padding(horizontal = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(22.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accent),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = tokens.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ArrangerStemBlock(
    muted: Boolean,
    isPlayingSection: Boolean,
    accent: Color,
    label: String,
    testTag: String,
    onClick: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val bg = when {
        muted -> tokens.surfaceElevated.copy(alpha = 0.45f)
        isPlayingSection -> accent.copy(alpha = 0.42f)
        else -> accent.copy(alpha = 0.22f)
    }
    val borderColor = when {
        muted -> tokens.border
        isPlayingSection -> tokens.textPrimary
        else -> accent.copy(alpha = 0.7f)
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 6.dp),
        ) {
            Icon(
                imageVector = if (muted) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
                contentDescription = if (muted) "$label muet" else "$label actif",
                tint = if (muted) tokens.textMuted else accent,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (muted) "OFF" else label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (muted) tokens.textMuted else tokens.textPrimary,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun sectionAccentColor(secType: SongSectionType): Color {
    val tokens = PulseForgeTheme.tokens
    return when (secType) {
        SongSectionType.INTRO -> tokens.accentPrimary
        SongSectionType.VERSE -> tokens.accentSecondary
        SongSectionType.CHORUS -> tokens.accentSuccess
        SongSectionType.BREAK -> tokens.accentWarning
        SongSectionType.DROP -> tokens.accentDanger
        SongSectionType.OUTRO -> tokens.textMuted
    }
}
