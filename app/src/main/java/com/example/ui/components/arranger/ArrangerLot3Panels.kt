package com.example.ui.components.arranger

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.arranger.ArrangerBlock
import com.example.arranger.ArrangerBlockContent
import com.example.arranger.ArrangerEditor
import com.example.arranger.ArrangerSection
import com.example.arranger.ArrangerSectionType
import com.example.arranger.ArrangementState
import com.example.arranger.AudioBpmWarning
import com.example.library.SampleItem
import com.example.sequencer.PatternData
import com.example.ui.theme.PulseForgeTheme

data class ArrangerLibraryDragState(
    val label: String,
    val lengthSteps: Int,
    val windowOffset: Offset,
    val patternId: String? = null,
    val sample: SampleItem? = null,
)

@Composable
fun ArrangerAudioBpmWarningBanner(
    warnings: List<AudioBpmWarning>,
    projectBpm: Int,
    samples: List<SampleItem>,
    onDismiss: () -> Unit,
) {
    if (warnings.isEmpty()) return
    val tokens = PulseForgeTheme.tokens
    val sampleNames = remember(samples) { samples.associate { it.id to it.name } }
    Surface(
        color = tokens.accentWarning.copy(alpha = 0.16f),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.accentWarning, RoundedCornerShape(12.dp))
            .testTag("arranger_bpm_warning_banner"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = tokens.accentWarning,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.arranger_bpm_warning_title, warnings.size),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = tokens.accentWarning,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("arranger_bpm_warning_dismiss"),
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = stringResource(R.string.action_close),
                        tint = tokens.textSecondary,
                    )
                }
            }
            Text(
                text = stringResource(R.string.arranger_bpm_warning_body, projectBpm),
                style = MaterialTheme.typography.bodySmall,
                color = tokens.textPrimary,
            )
            warnings.take(3).forEach { w ->
                val name = sampleNames[w.sampleId] ?: w.sampleId
                val srcLabel = w.sourceBpm?.let { "$it BPM" } ?: "BPM inconnu"
                Text(
                    text = "• $name ($srcLabel)",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun ArrangerProjectLibraryCard(
    patterns: List<PatternData>,
    samples: List<SampleItem>,
    onQuickTapPattern: (PatternData) -> Unit,
    onQuickTapSample: (SampleItem) -> Unit,
    onImportMediaClick: () -> Unit,
    onDragStart: (ArrangerLibraryDragState) -> Unit,
    onDragMove: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onDragCancel: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    Surface(
        color = tokens.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
            .testTag("arranger_project_library_card"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.arranger_library_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = tokens.accentPrimary,
                    )
                    Text(
                        text = stringResource(R.string.arranger_library_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.textMuted,
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                OutlinedButton(
                    onClick = onImportMediaClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("arranger_import_media_button"),
                ) {
                    Icon(
                        imageVector = Icons.Default.FileOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.arranger_import_media),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }

            // Patterns du projet (glisser ou toucher)
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                patterns.forEach { pat ->
                    var chipWindowPos by remember(pat.id) { mutableStateOf(Offset.Zero) }
                    Surface(
                        color = tokens.accentPrimary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .border(1.dp, tokens.accentPrimary.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                            .clip(RoundedCornerShape(8.dp))
                            .onGloballyPositioned { chipWindowPos = it.positionInWindow() }
                            .clickable { onQuickTapPattern(pat) }
                            .pointerInput(pat.id, pat.safeLength) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { localOffset ->
                                        onDragStart(
                                            ArrangerLibraryDragState(
                                                label = pat.name,
                                                lengthSteps = pat.safeLength,
                                                windowOffset = chipWindowPos + localOffset,
                                                patternId = pat.id,
                                            ),
                                        )
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        onDragMove(chipWindowPos + change.position)
                                    },
                                    onDragEnd = onDragEnd,
                                    onDragCancel = onDragCancel,
                                )
                            }
                            .testTag("arranger_lib_pattern_${pat.id}"),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = tokens.accentPrimary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "${pat.name} (${pat.safeLength}p)",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Boucles et prises audio de la bibliothèque
            if (samples.isNotEmpty()) {
                val sortedSamples = remember(samples) {
                    samples.sortedWith(compareByDescending<SampleItem> { it.isFavorite }.thenByDescending { it.createdAtMs })
                        .take(18)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                ) {
                    sortedSamples.forEach { sample ->
                        var chipWindowPos by remember(sample.id) { mutableStateOf(Offset.Zero) }
                        Surface(
                            color = tokens.accentWarning.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .border(1.dp, tokens.accentWarning.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .clip(RoundedCornerShape(8.dp))
                                .onGloballyPositioned { chipWindowPos = it.positionInWindow() }
                                .clickable { onQuickTapSample(sample) }
                                .pointerInput(sample.id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { localOffset ->
                                            onDragStart(
                                                ArrangerLibraryDragState(
                                                    label = sample.name,
                                                    lengthSteps = 16,
                                                    windowOffset = chipWindowPos + localOffset,
                                                    sample = sample,
                                                ),
                                            )
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            onDragMove(chipWindowPos + change.position)
                                        },
                                        onDragEnd = onDragEnd,
                                        onDragCancel = onDragCancel,
                                    )
                                }
                                .testTag("arranger_lib_sample_${sample.id}"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AudioFile,
                                    contentDescription = null,
                                    tint = tokens.accentWarning,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = sample.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = tokens.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ArrangerSelectedBlockActionBar(
    selectedBlock: ArrangerBlock?,
    hasCopiedBlock: Boolean,
    stepsPerBar: Int,
    onOpenStudio: (String) -> Unit,
    onCopyBlock: (String) -> Unit,
    onPasteAtPlayhead: () -> Unit,
    onDuplicateLinked: (String) -> Unit,
    onDuplicateFree: (String) -> Unit,
    onSplitBlock: (String) -> Unit,
    onResizeByBars: (String, Int) -> Unit,
    onToggleMute: (String) -> Unit,
    onDeleteBlock: (String) -> Unit,
) {
    if (selectedBlock == null && !hasCopiedBlock) return
    val tokens = PulseForgeTheme.tokens
    Surface(
        color = tokens.surfaceElevated,
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.borderBright, RoundedCornerShape(10.dp))
            .testTag("arranger_selected_block_bar"),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            if (selectedBlock != null) {
                val safeStepsPerBar = stepsPerBar.coerceAtLeast(1)
                FilterChip(
                    selected = true,
                    onClick = { onOpenStudio(selectedBlock.id) },
                    leadingIcon = { Icon(Icons.Default.OpenInNew, null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Studio", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("arranger_action_open_studio"),
                )
                IconButton(
                    onClick = { onCopyBlock(selectedBlock.id) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("arranger_action_copy"),
                ) {
                    Icon(Icons.Default.ContentCopy, stringResource(R.string.action_copy), tint = tokens.accentPrimary)
                }
                TextButton(
                    onClick = { onDuplicateLinked(selectedBlock.id) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("arranger_action_dup_linked"),
                ) {
                    Text("Dupl. lié", style = MaterialTheme.typography.labelSmall)
                }
                TextButton(
                    onClick = { onDuplicateFree(selectedBlock.id) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("arranger_action_dup_free"),
                ) {
                    Text("Dupl. libre", style = MaterialTheme.typography.labelSmall)
                }
                IconButton(
                    onClick = { onSplitBlock(selectedBlock.id) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("arranger_action_split"),
                ) {
                    Icon(Icons.Default.ContentCut, stringResource(R.string.arranger_block_split), tint = tokens.accentWarning)
                }
                TextButton(
                    onClick = {
                        val nextLen = (selectedBlock.lengthSteps - safeStepsPerBar).coerceAtLeast(safeStepsPerBar)
                        onResizeByBars(selectedBlock.id, nextLen)
                    },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Text("-1 mes.", style = MaterialTheme.typography.labelSmall)
                }
                TextButton(
                    onClick = {
                        onResizeByBars(selectedBlock.id, selectedBlock.lengthSteps + safeStepsPerBar)
                    },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Text("+1 mes.", style = MaterialTheme.typography.labelSmall)
                }
                IconButton(
                    onClick = { onToggleMute(selectedBlock.id) },
                    modifier = Modifier.minimumInteractiveComponentSize(),
                ) {
                    Icon(
                        imageVector = if (selectedBlock.muted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                        contentDescription = "Muet bloc",
                        tint = if (selectedBlock.muted) tokens.accentDanger else tokens.textSecondary,
                    )
                }
                IconButton(
                    onClick = { onDeleteBlock(selectedBlock.id) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("arranger_action_delete"),
                ) {
                    Icon(Icons.Default.Delete, stringResource(R.string.action_delete), tint = tokens.accentDanger)
                }
            }
            if (hasCopiedBlock) {
                Button(
                    onClick = onPasteAtPlayhead,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("arranger_action_paste"),
                ) {
                    Icon(Icons.Default.ContentPaste, null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.action_paste), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
fun ArrangerSectionsAndExtendBar(
    arrangement: ArrangementState,
    currentSongBar: Int,
    onSeekToBar: (Int) -> Unit,
    onAddSection: (name: String, type: ArrangerSectionType, lengthBars: Int) -> Unit,
    onRenameSection: (sectionId: String, name: String, type: ArrangerSectionType) -> Unit,
    onDuplicateSection: (sectionId: String) -> Unit,
    onDeleteSection: (sectionId: String) -> Unit,
    onMoveSection: (sectionId: String, targetIndex: Int) -> Unit,
    onInsertBars: (atBar: Int, countBars: Int) -> Unit,
    onDoubleSection: (sectionId: String) -> Unit,
    onSetSectionLengthBars: (sectionId: String, targetBars: Int) -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val sortedSections = remember(arrangement.sections) { arrangement.sections.sortedBy { it.startBar } }
    var showAddSectionDialog by remember { mutableStateOf(false) }
    var editingSection by remember { mutableStateOf<ArrangerSection?>(null) }
    var showInsertBarsDialog by remember { mutableStateOf(false) }

    Surface(
        color = tokens.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, tokens.border, RoundedCornerShape(12.dp))
            .testTag("arranger_sections_extend_card"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.arranger_sections_extend_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.accentSuccess,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { showInsertBarsDialog = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("arranger_insert_bars_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.arranger_insert_bars),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Button(
                        onClick = { showAddSectionDialog = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accentSuccess,
                            contentColor = tokens.background,
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("arranger_add_section_button"),
                    ) {
                        Icon(Icons.Default.Add, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.arranger_section_add),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                sortedSections.forEachIndexed { idx, sec ->
                    val secColor = arrangerSectionColor(sec.type, tokens)
                    val isCurrent = currentSongBar in sec.startBar until sec.endBar
                    Surface(
                        color = if (isCurrent) secColor.copy(alpha = 0.22f) else tokens.surfaceElevated,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .border(
                                width = if (isCurrent) 1.6.dp else 1.dp,
                                color = secColor.copy(alpha = if (isCurrent) 1f else 0.55f),
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSeekToBar(sec.startBar) }
                            .testTag("arranger_section_card_$idx"),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(secColor),
                                )
                                Text(
                                    text = sec.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.textPrimary,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "Mes.${sec.startBar + 1}-${sec.endBar} (${sec.lengthBars}m)",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = secColor,
                                )
                            }

                            // Boutons « Allonger » : ×2, 8 mes., 16 mes., 32 mes.
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    color = secColor.copy(alpha = 0.18f),
                                    shape = RoundedCornerShape(6.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { onDoubleSection(sec.id) }
                                        .testTag("arranger_sec_double_$idx"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.arranger_section_double),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = secColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    )
                                }
                                listOf(8, 16, 32).forEach { targetBars ->
                                    val active = sec.lengthBars == targetBars
                                    Surface(
                                        color = if (active) secColor.copy(alpha = 0.3f) else tokens.surface,
                                        shape = RoundedCornerShape(6.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .border(
                                                1.dp,
                                                if (active) secColor else tokens.border,
                                                RoundedCornerShape(6.dp),
                                            )
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onSetSectionLengthBars(sec.id, targetBars) }
                                            .testTag("arranger_sec_len_${idx}_$targetBars"),
                                    ) {
                                        Text(
                                            text = "${targetBars}m",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            color = if (active) secColor else tokens.textSecondary,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                        )
                                    }
                                }
                            }

                            // Boutons Section : déplacer, renommer, dupliquer, supprimer (avec contenu)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onMoveSection(sec.id, idx - 1) },
                                    enabled = idx > 0,
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                        "Déplacer avant",
                                        tint = if (idx > 0) tokens.textPrimary else tokens.textMuted,
                                    )
                                }
                                IconButton(
                                    onClick = { onMoveSection(sec.id, idx + 1) },
                                    enabled = idx < sortedSections.lastIndex,
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        "Déplacer après",
                                        tint = if (idx < sortedSections.lastIndex) tokens.textPrimary else tokens.textMuted,
                                    )
                                }
                                IconButton(
                                    onClick = { editingSection = sec },
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                ) {
                                    Icon(Icons.Default.Edit, stringResource(R.string.action_rename), tint = tokens.textSecondary)
                                }
                                IconButton(
                                    onClick = { onDuplicateSection(sec.id) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("arranger_sec_duplicate_$idx"),
                                ) {
                                    Icon(Icons.Default.ContentCopy, stringResource(R.string.action_duplicate), tint = tokens.accentPrimary)
                                }
                                IconButton(
                                    onClick = { onDeleteSection(sec.id) },
                                    enabled = sortedSections.size > 1,
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("arranger_sec_delete_$idx"),
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        stringResource(R.string.action_delete),
                                        tint = if (sortedSections.size > 1) tokens.accentDanger else tokens.textMuted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSectionDialog) {
        ArrangerSectionFormDialog(
            title = "Nouvelle section",
            initialName = "Refrain",
            initialType = ArrangerSectionType.CHORUS,
            initialBars = 8,
            showBarsField = true,
            onConfirm = { name, type, bars ->
                onAddSection(name, type, bars)
                showAddSectionDialog = false
            },
            onDismiss = { showAddSectionDialog = false },
        )
    }

    editingSection?.let { sec ->
        ArrangerSectionFormDialog(
            title = "Renommer la section",
            initialName = sec.name,
            initialType = sec.type,
            initialBars = sec.lengthBars,
            showBarsField = false,
            onConfirm = { name, type, _ ->
                onRenameSection(sec.id, name, type)
                editingSection = null
            },
            onDismiss = { editingSection = null },
        )
    }

    if (showInsertBarsDialog) {
        ArrangerInsertBarsDialog(
            defaultAtBar = currentSongBar.coerceAtLeast(0),
            onConfirm = { atBar, count ->
                onInsertBars(atBar, count)
                showInsertBarsDialog = false
            },
            onDismiss = { showInsertBarsDialog = false },
        )
    }
}

@Composable
fun ArrangerBlockContextMenuDialog(
    block: ArrangerBlock,
    stepsPerBar: Int,
    hasClipboard: Boolean,
    onDismiss: () -> Unit,
    onOpenStudio: () -> Unit,
    onCopy: () -> Unit,
    onPasteHere: () -> Unit,
    onDuplicateLinked: () -> Unit,
    onDuplicateFree: () -> Unit,
    onSplit: () -> Unit,
    onStretchBars: (Int) -> Unit,
    onToggleMute: () -> Unit,
    onDelete: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val safeBarSteps = stepsPerBar.coerceAtLeast(1)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        title = { Text(stringResource(R.string.arranger_block_menu_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Mes. ${(block.startStep / safeBarSteps) + 1} · ${(block.lengthSteps / safeBarSteps.toFloat()).let { String.format(java.util.Locale.FRANCE, "%.1f", it) }} mes.",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textSecondary,
                )
                Button(
                    onClick = {
                        onOpenStudio()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                ) {
                    Text(stringResource(R.string.arranger_block_open_studio))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onCopy(); onDismiss() },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                    ) { Text(stringResource(R.string.action_copy), maxLines = 1) }
                    if (hasClipboard) {
                        OutlinedButton(
                            onClick = { onPasteHere(); onDismiss() },
                            modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                        ) { Text(stringResource(R.string.action_paste), maxLines = 1) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onDuplicateLinked(); onDismiss() },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                    ) { Text("Dupl. lié", maxLines = 1) }
                    OutlinedButton(
                        onClick = { onDuplicateFree(); onDismiss() },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                    ) { Text("Copie libre", maxLines = 1) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onSplit(); onDismiss() },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                    ) { Text("Couper", maxLines = 1) }
                    OutlinedButton(
                        onClick = {
                            onStretchBars((block.lengthSteps + safeBarSteps))
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                    ) { Text("Étirer +1m", maxLines = 1) }
                    OutlinedButton(
                        onClick = {
                            onStretchBars((block.lengthSteps + safeBarSteps * 4))
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                    ) { Text("+4m", maxLines = 1) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { onToggleMute(); onDismiss() },
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                    ) { Text(if (block.muted) "Réactiver" else "Muet", maxLines = 1) }
                    Button(
                        onClick = { onDelete(); onDismiss() },
                        colors = ButtonDefaults.buttonColors(containerColor = tokens.accentDanger),
                        modifier = Modifier.weight(1f).minimumInteractiveComponentSize(),
                    ) { Text(stringResource(R.string.action_delete), maxLines = 1) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        },
    )
}

@Composable
fun ArrangerLinkedCopyChoiceDialog(
    arrangement: ArrangementState,
    blockId: String,
    onEditAllCopies: () -> Unit,
    onEditOnlyHere: () -> Unit,
    onOpenContextMenu: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val count = remember(arrangement, blockId) { ArrangerEditor.countLinkedCopies(arrangement, blockId) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        title = { Text(stringResource(R.string.arranger_linked_title, count)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.arranger_linked_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textPrimary,
                )
                Button(
                    onClick = onEditAllCopies,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("arranger_linked_all_button"),
                ) {
                    Text(stringResource(R.string.arranger_linked_all))
                }
                OutlinedButton(
                    onClick = onEditOnlyHere,
                    modifier = Modifier
                        .fillMaxWidth()
                        .minimumInteractiveComponentSize()
                        .testTag("arranger_linked_only_here_button"),
                ) {
                    Text(stringResource(R.string.arranger_linked_only_here))
                }
                TextButton(
                    onClick = onOpenContextMenu,
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize(),
                ) {
                    Text("Autres actions sur ce bloc…", color = tokens.textSecondary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun ArrangerSectionFormDialog(
    title: String,
    initialName: String,
    initialType: ArrangerSectionType,
    initialBars: Int,
    showBarsField: Boolean,
    onConfirm: (name: String, type: ArrangerSectionType, bars: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    var name by remember { mutableStateOf(initialName) }
    var type by remember { mutableStateOf(initialType) }
    var bars by remember { mutableIntStateOf(initialBars.coerceIn(1, 32)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nom de la section") },
                    singleLine = true,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                ) {
                    ArrangerSectionType.entries.forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = {
                                type = t
                                if (name.isBlank() || ArrangerSectionType.entries.any { it.label == name }) {
                                    name = t.label
                                }
                            },
                            label = { Text(t.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                }
                if (showBarsField) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(4, 8, 16, 32).forEach { len ->
                            FilterChip(
                                selected = bars == len,
                                onClick = { bars = len },
                                label = { Text("${len} mes.", style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.minimumInteractiveComponentSize(),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name, type, bars) }) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun ArrangerInsertBarsDialog(
    defaultAtBar: Int,
    onConfirm: (atBar: Int, countBars: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    var countBars by remember { mutableIntStateOf(4) }
    var atBar by remember { mutableIntStateOf(defaultAtBar) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        title = { Text("Insérer des mesures") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "La suite de l'arrangement (sections et blocs) se décalera automatiquement sans rien écraser.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                )
                Text(
                    text = "Position : avant mesure ${atBar + 1}",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.textPrimary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { atBar = (atBar - 1).coerceAtLeast(0) },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) { Text("-1 mes.") }
                    OutlinedButton(
                        onClick = { atBar = 0 },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) { Text("Début") }
                    OutlinedButton(
                        onClick = { atBar += 1 },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) { Text("+1 mes.") }
                }
                Text(
                    text = "Nombre de mesures à insérer :",
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.textPrimary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(2, 4, 8, 16).forEach { n ->
                        FilterChip(
                            selected = countBars == n,
                            onClick = { countBars = n },
                            label = { Text("+$n", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.minimumInteractiveComponentSize(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(atBar, countBars) }) {
                Text(stringResource(R.string.action_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
