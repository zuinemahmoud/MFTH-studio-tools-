package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Grain
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.OfflineBolt
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.ai.AiControlMode
import com.example.ai.AiQuickAction
import com.example.ai.AiQuickActionsCatalog
import com.example.ai.SmartActionType
import com.example.ai.SmartRecommendation
import com.example.composer.StylePack
import com.example.composer.StyleTemplate
import com.example.composer.StyleTemplates
import com.example.ui.theme.PulseForgeTheme
import kotlin.math.roundToInt

private enum class SmartHubTab(val id: String, val label: String) {
    AI("ai", "IA"),
    PRESETS("presets", "Presets"),
    STUDIO("studio", "Studio"),
    AUDIO("audio", "Audio"),
}

private data class HubTileItem(
    val id: String,
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val testTag: String,
    val onClick: () -> Unit,
)

/**
 * Hub flottant intelligent, déplaçable (drag & drop) et confortable :
 * - Pilule de suggestion contextuelle en 1 tap (s'adapte gauche/droite selon la position)
 * - Panneau compact scrollable regroupant TOUTES les options intelligentes et IA :
 *   recommandation active, mode IA (Manuel / Assisté / Auto), prompt rapide inline,
 *   actions IA contextuelles, Idées IA, Secours local, transport, création/mix,
 *   santé audio, lecteur flottant, bibliothèque, diagnostic et export.
 */
@Composable
fun StudioSpeedDialOverlay(
    open: Boolean,
    onToggleOpen: () -> Unit,
    onClose: () -> Unit,
    onOpenAiQuickSheet: () -> Unit,
    onVariation: () -> Unit,
    onHumanize: () -> Unit,
    onCaptureScene: () -> Unit,
    onDuplicatePattern: () -> Unit,
    onUnmuteAll: () -> Unit,
    onOpenExport: () -> Unit,
    modifier: Modifier = Modifier,
    smartRecommendation: SmartRecommendation? = null,
    isAiBusy: Boolean = false,
    isRecording: Boolean = false,
    isPlaying: Boolean = false,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    controlMode: AiControlMode = AiControlMode.ASSISTED,
    activeDestinationId: String = "pads",
    activeDestinationLabel: String = "Pads",
    floatingPlayerVisible: Boolean = true,
    audioStatusText: String = "Audio stable",
    onExecuteSmartAction: (SmartRecommendation) -> Unit = {},
    onAutoMix: () -> Unit = {},
    onStabilizeAudio: () -> Unit = {},
    onSelectControlMode: (AiControlMode) -> Unit = {},
    onSendQuickPrompt: (String) -> Unit = {},
    onTriggerQuickAiAction: (AiQuickAction) -> Unit = {},
    onRequestAiIdeas: () -> Unit = {},
    onOfflineRescue: () -> Unit = {},
    onTogglePlay: () -> Unit = {},
    onStop: () -> Unit = {},
    onToggleRec: () -> Unit = {},
    onUndo: () -> Unit = {},
    onRedo: () -> Unit = {},
    onRandomStyle: () -> Unit = {},
    onPanic: () -> Unit = {},
    onToggleFloatingPlayer: () -> Unit = {},
    onOpenDiagnostic: () -> Unit = {},
    onOpenLibrary: () -> Unit = {},
    onOpenWiki: () -> Unit = {},
    onApplyStyleTemplate: (StyleTemplate) -> Unit = {},
    onCancelAiGeneration: () -> Unit = {},
) {
    val tokens = PulseForgeTheme.tokens
    val density = LocalDensity.current
    val rotation by animateFloatAsState(
        targetValue = if (open) 45f else 0f,
        animationSpec = spring(dampingRatio = 0.72f),
        label = "fab_rotation",
    )

    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var dismissedSuggestionId by remember { mutableStateOf<String?>(null) }
    var activeTab by remember { mutableStateOf(SmartHubTab.AI) }
    var selectedPack by remember { mutableStateOf(StylePack.CLUB) }
    var quickPrompt by remember { mutableStateOf("") }

    val activeRec = smartRecommendation
    val showSuggestionPill = !open && activeRec != null && dismissedSuggestionId != activeRec.id
    val hasAlert = activeRec?.isAlert == true

    val contextualAiActions = remember(activeDestinationId) {
        AiQuickActionsCatalog.contextualActionsFor(activeDestinationId, limit = 6)
    }
    val packStyles = remember(selectedPack) {
        StyleTemplates.filterByPack(selectedPack)
    }

    val studioTiles = listOf(
        HubTileItem(
            id = "automix",
            label = "Auto-Mix 4 bus",
            subtitle = "Équilibre instantané",
            icon = Icons.Filled.Tune,
            accent = tokens.accentPrimary,
            testTag = "fab_action_automix",
            onClick = { onClose(); onAutoMix() },
        ),
        HubTileItem(
            id = "variation",
            label = "Variation",
            subtitle = "Fait évoluer le groove",
            icon = Icons.Filled.Shuffle,
            accent = tokens.accentPrimary,
            testTag = "fab_action_variation",
            onClick = { onClose(); onVariation() },
        ),
        HubTileItem(
            id = "humanize",
            label = "Humaniser",
            subtitle = "Vélocités & feel",
            icon = Icons.Filled.Grain,
            accent = tokens.accentWarning,
            testTag = "fab_action_humanize",
            onClick = { onClose(); onHumanize() },
        ),
        HubTileItem(
            id = "random",
            label = "Style surprise",
            subtitle = "Nouveau kit + groove",
            icon = Icons.Filled.Casino,
            accent = tokens.accentSecondary,
            testTag = "fab_action_random_style",
            onClick = { onClose(); onRandomStyle() },
        ),
        HubTileItem(
            id = "dup",
            label = "Dupliquer pattern",
            subtitle = "Copie & bascule",
            icon = Icons.Filled.ContentCopy,
            accent = tokens.padColors.getOrElse(9) { tokens.accentPrimary },
            testTag = "fab_action_dup",
            onClick = { onClose(); onDuplicatePattern() },
        ),
        HubTileItem(
            id = "scene",
            label = "Capturer scène",
            subtitle = "Slot Live libre",
            icon = Icons.Filled.BookmarkAdd,
            accent = tokens.accentSuccess,
            testTag = "fab_action_scene",
            onClick = { onClose(); onCaptureScene() },
        ),
        HubTileItem(
            id = "unmute",
            label = "Tout démuter",
            subtitle = "Réactive les bus",
            icon = Icons.AutoMirrored.Filled.VolumeUp,
            accent = tokens.accentSuccess,
            testTag = "fab_action_unmute",
            onClick = { onClose(); onUnmuteAll() },
        ),
    )

    val audioTiles = listOf(
        HubTileItem(
            id = "stabilize",
            label = "Stabiliser audio",
            subtitle = audioStatusText,
            icon = Icons.Filled.Healing,
            accent = if (hasAlert) tokens.accentDanger else tokens.accentSuccess,
            testTag = "fab_action_stabilize",
            onClick = { onClose(); onStabilizeAudio() },
        ),
        HubTileItem(
            id = "diag",
            label = "Diag & Sinus",
            subtitle = "Xruns, charge & test",
            icon = Icons.Filled.Speed,
            accent = tokens.accentWarning,
            testTag = "smart_hub_diagnostic",
            onClick = { onClose(); onOpenDiagnostic() },
        ),
        HubTileItem(
            id = "player",
            label = if (floatingPlayerVisible) "Masquer lecteur" else "Afficher lecteur",
            subtitle = "Libère de l'espace",
            icon = if (floatingPlayerVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
            accent = tokens.accentPrimary,
            testTag = "smart_hub_toggle_player",
            onClick = { onToggleFloatingPlayer() },
        ),
        HubTileItem(
            id = "library",
            label = "Bibliothèque",
            subtitle = "Samples & import",
            icon = Icons.Filled.LibraryMusic,
            accent = tokens.accentSecondary,
            testTag = "smart_hub_library",
            onClick = { onClose(); onOpenLibrary() },
        ),
        HubTileItem(
            id = "export",
            label = "Export & MIDI",
            subtitle = "WAV, projet & MIDI",
            icon = Icons.Filled.FileDownload,
            accent = tokens.textPrimary,
            testTag = "fab_action_export",
            onClick = { onClose(); onOpenExport() },
        ),
        HubTileItem(
            id = "wiki",
            label = "Wiki & Aide IA",
            subtitle = "Guides & Q&R",
            icon = Icons.AutoMirrored.Filled.MenuBook,
            accent = tokens.accentPrimary,
            testTag = "smart_hub_wiki",
            onClick = { onClose(); onOpenWiki() },
        ),
    )

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val maxLeftPx = with(density) { (maxWidth - 88.dp).coerceAtLeast(0.dp).toPx() }
        val maxUpPx = with(density) { (maxHeight - 140.dp).coerceAtLeast(0.dp).toPx() }
        val isOnLeftHalf = dragOffsetX < -maxLeftPx * 0.45f
        val maxHubHeight = (maxHeight * 0.76f).coerceIn(280.dp, 620.dp)

        // Voile discret permettant de refermer d'un tap extérieur
        AnimatedVisibility(
            visible = open,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(tokens.background.copy(alpha = 0.68f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClose,
                    ),
            )
        }

        // Panneau central confortable quand le menu flottant est ouvert
        AnimatedVisibility(
            visible = open,
            enter = slideInVertically(initialOffsetY = { it / 5 }) + fadeIn() + scaleIn(initialScale = 0.94f),
            exit = slideOutVertically(targetOffsetY = { it / 5 }) + fadeOut() + scaleOut(targetScale = 0.94f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 12.dp, end = 12.dp, bottom = 84.dp),
        ) {
            Surface(
                color = tokens.surfaceElevated.copy(alpha = 0.98f),
                shape = RoundedCornerShape(22.dp),
                tonalElevation = 12.dp,
                shadowElevation = 14.dp,
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxHubHeight)
                    .border(
                        width = 1.2.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                if (hasAlert) tokens.accentDanger.copy(alpha = 0.85f) else tokens.accentPrimary.copy(alpha = 0.75f),
                                tokens.accentSecondary.copy(alpha = 0.45f),
                                tokens.borderBright,
                            ),
                        ),
                        shape = RoundedCornerShape(22.dp),
                    )
                    .testTag("smart_hub_card"),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                ) {
                    // En-tête
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (hasAlert) tokens.accentDanger.copy(alpha = 0.18f)
                                    else tokens.accentSecondary.copy(alpha = 0.18f),
                                )
                                .border(
                                    1.dp,
                                    if (hasAlert) tokens.accentDanger.copy(alpha = 0.6f)
                                    else tokens.accentSecondary.copy(alpha = 0.6f),
                                    RoundedCornerShape(12.dp),
                                ),
                        ) {
                            Icon(
                                imageVector = if (hasAlert) Icons.Filled.Warning else Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = if (hasAlert) tokens.accentDanger else tokens.accentSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Menu intelligent IA",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary,
                                maxLines = 1,
                            )
                            Text(
                                text = "Module : $activeDestinationLabel · ${controlMode.label}" +
                                    if (isAiBusy) " · IA active…" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (hasAlert) tokens.accentDanger else tokens.accentPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.testTag("smart_hub_close"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Fermer le menu intelligent",
                                tint = tokens.textMuted,
                            )
                        }
                    }

                    // Recommandation contextuelle prioritaire (1 clic)
                    if (activeRec != null) {
                        val accent = when {
                            activeRec.isAlert -> tokens.accentDanger
                            activeRec.actionType == SmartActionType.OPEN_AI_SHEET ||
                                activeRec.actionType == SmartActionType.QUICK_AI_ACTION -> tokens.accentSecondary
                            else -> tokens.accentPrimary
                        }
                        Surface(
                            color = accent.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onClose()
                                    onExecuteSmartAction(activeRec)
                                }
                                .testTag("fab_action_smart"),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                Icon(
                                    imageVector = if (activeRec.isAlert) Icons.Filled.Healing else Icons.Filled.AutoAwesome,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Recommandé : ${activeRec.label}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = tokens.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = activeRec.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = "Lancer",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                )
                            }
                        }
                    }

                    // Sélecteur rapide du mode IA (Manuel / Assisté / Automatique)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        AiControlMode.entries.forEach { mode ->
                            val selected = controlMode == mode
                            val accent = when (mode) {
                                AiControlMode.MANUAL -> tokens.textSecondary
                                AiControlMode.ASSISTED -> tokens.accentPrimary
                                AiControlMode.AUTOMATIC -> tokens.accentSecondary
                            }
                            Surface(
                                color = if (selected) accent.copy(alpha = 0.22f) else tokens.surface,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .border(
                                        width = if (selected) 1.3.dp else 1.dp,
                                        color = if (selected) accent else tokens.border,
                                        shape = RoundedCornerShape(12.dp),
                                    )
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectControlMode(mode) }
                                    .testTag("smart_hub_mode_${mode.id}"),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                                ) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) accent else tokens.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    // Onglets compacts pour un accès rapide sans surcharge
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        SmartHubTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            Surface(
                                color = if (selected) tokens.accentPrimary.copy(alpha = 0.2f) else tokens.surface,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .border(
                                        1.dp,
                                        if (selected) tokens.accentPrimary else tokens.border,
                                        RoundedCornerShape(20.dp),
                                    )
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { activeTab = tab }
                                    .testTag("smart_hub_tab_${tab.id}"),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) tokens.accentPrimary else tokens.textSecondary,
                                    )
                                }
                            }
                        }
                    }

                    // Section IA intégrée (prompt direct + actions rapides contextuelles)
                    if (activeTab == SmartHubTab.AI) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val submitPrompt = {
                                val clean = quickPrompt.trim()
                                if (clean.isNotEmpty()) {
                                    quickPrompt = ""
                                    onClose()
                                    onSendQuickPrompt(clean)
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OutlinedTextField(
                                    value = quickPrompt,
                                    onValueChange = { quickPrompt = it },
                                    placeholder = {
                                        Text(
                                            text = "Demander à l'IA ($activeDestinationLabel)…",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                    keyboardActions = KeyboardActions(onSend = { submitPrompt() }),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = tokens.accentSecondary,
                                        unfocusedBorderColor = tokens.borderBright,
                                        focusedContainerColor = tokens.surface,
                                        unfocusedContainerColor = tokens.surface,
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("smart_hub_prompt_input"),
                                )
                                Surface(
                                    color = if (quickPrompt.isNotBlank() && !isAiBusy) tokens.accentSecondary else tokens.surfaceHighest,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .size(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(enabled = quickPrompt.isNotBlank() && !isAiBusy) { submitPrompt() }
                                        .testTag("smart_hub_prompt_send"),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.Send,
                                            contentDescription = "Envoyer la demande IA",
                                            tint = if (quickPrompt.isNotBlank() && !isAiBusy) tokens.textPrimary else tokens.textMuted,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }

                            // 3 raccourcis IA clés : Assistant complet / Idées IA / Secours local
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                CompactActionButton(
                                    label = "Assistant IA",
                                    icon = Icons.AutoMirrored.Filled.OpenInNew,
                                    accent = tokens.accentSecondary,
                                    testTag = "fab_action_ai",
                                    onClick = { onClose(); onOpenAiQuickSheet() },
                                    modifier = Modifier.weight(1.25f),
                                )
                                CompactActionButton(
                                    label = "Idées IA",
                                    icon = Icons.Filled.Lightbulb,
                                    accent = tokens.accentWarning,
                                    testTag = "smart_hub_ideas",
                                    enabled = !isAiBusy,
                                    onClick = { onClose(); onRequestAiIdeas() },
                                    modifier = Modifier.weight(1f),
                                )
                                CompactActionButton(
                                    label = "Secours",
                                    icon = Icons.Filled.OfflineBolt,
                                    accent = tokens.accentSuccess,
                                    testTag = "smart_hub_rescue",
                                    onClick = { onClose(); onOfflineRescue() },
                                    modifier = Modifier.weight(0.95f),
                                )
                            }

                            if (isAiBusy) {
                                CompactActionButton(
                                    label = "Arrêter la génération IA",
                                    icon = Icons.Filled.Stop,
                                    accent = tokens.accentDanger,
                                    testTag = "smart_hub_cancel_ai",
                                    onClick = onCancelAiGeneration,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            Text(
                                text = "Actions IA en 1 geste · $activeDestinationLabel",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textMuted,
                            )
                            HubTileGrid(
                                items = contextualAiActions.map { qa ->
                                    HubTileItem(
                                        id = qa.id,
                                        label = qa.label,
                                        subtitle = qa.subtitle,
                                        icon = Icons.Filled.AutoAwesome,
                                        accent = tokens.accentSecondary,
                                        testTag = "fab_quick_ai_${qa.id}",
                                        onClick = { onClose(); onTriggerQuickAiAction(qa) },
                                    )
                                },
                            )
                        }
                    }

                    // Section Presets & Projets prêts à jouer (1 tap)
                    if (activeTab == SmartHubTab.PRESETS) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                            ) {
                                listOf(StylePack.CLUB, StylePack.URBAN, StylePack.SUN, StylePack.CHILL).forEach { pack ->
                                    val selected = selectedPack == pack
                                    Surface(
                                        color = if (selected) tokens.accentSecondary.copy(alpha = 0.22f) else tokens.surface,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .border(
                                                1.dp,
                                                if (selected) tokens.accentSecondary else tokens.border,
                                                RoundedCornerShape(16.dp),
                                            )
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable { selectedPack = pack }
                                            .testTag("smart_hub_pack_${pack.id}"),
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        ) {
                                            Text(
                                                text = pack.label,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) tokens.accentSecondary else tokens.textSecondary,
                                            )
                                        }
                                    }
                                }
                            }
                            CompactActionButton(
                                label = "Charger un style surprise",
                                icon = Icons.Filled.Casino,
                                accent = tokens.accentSecondary,
                                testTag = "smart_hub_preset_random",
                                onClick = { onClose(); onRandomStyle() },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            HubTileGrid(
                                items = packStyles.map { style ->
                                    HubTileItem(
                                        id = style.id,
                                        label = style.name,
                                        subtitle = "${style.bpm} BPM · ${style.scale.label}",
                                        icon = Icons.Filled.PlayArrow,
                                        accent = tokens.accentPrimary,
                                        testTag = "smart_hub_preset_${style.id}",
                                        onClick = { onClose(); onApplyStyleTemplate(style) },
                                    )
                                },
                            )
                        }
                    }

                    // Section Studio (transport + création / mix intelligent)
                    if (activeTab == SmartHubTab.STUDIO) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Transport & confort",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textMuted,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                TransportMiniButton(
                                    icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Lecture",
                                    accent = if (isPlaying) tokens.accentPrimary else tokens.textPrimary,
                                    highlighted = isPlaying,
                                    testTag = "smart_hub_play",
                                    onClick = onTogglePlay,
                                    modifier = Modifier.weight(1f),
                                )
                                TransportMiniButton(
                                    icon = Icons.Filled.Stop,
                                    contentDescription = "Stop",
                                    accent = tokens.textPrimary,
                                    testTag = "smart_hub_stop",
                                    onClick = onStop,
                                    modifier = Modifier.weight(1f),
                                )
                                TransportMiniButton(
                                    icon = Icons.Filled.FiberManualRecord,
                                    contentDescription = "Enregistrer",
                                    accent = if (isRecording) tokens.accentDanger else tokens.textSecondary,
                                    highlighted = isRecording,
                                    testTag = "smart_hub_rec",
                                    onClick = onToggleRec,
                                    modifier = Modifier.weight(1f),
                                )
                                TransportMiniButton(
                                    icon = Icons.AutoMirrored.Filled.Undo,
                                    contentDescription = "Annuler",
                                    accent = if (canUndo) tokens.textPrimary else tokens.textMuted,
                                    enabled = canUndo,
                                    testTag = "smart_hub_undo",
                                    onClick = onUndo,
                                    modifier = Modifier.weight(1f),
                                )
                                TransportMiniButton(
                                    icon = Icons.AutoMirrored.Filled.Redo,
                                    contentDescription = "Rétablir",
                                    accent = if (canRedo) tokens.textPrimary else tokens.textMuted,
                                    enabled = canRedo,
                                    testTag = "smart_hub_redo",
                                    onClick = onRedo,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            HubTileGrid(items = studioTiles)

                            CompactActionButton(
                                label = "Silence immédiat (Panic)",
                                icon = Icons.Filled.StopCircle,
                                accent = tokens.accentDanger,
                                testTag = "smart_hub_panic",
                                onClick = { onClose(); onPanic() },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    // Section Santé audio, Bibliothèque & Export
                    if (activeTab == SmartHubTab.AUDIO) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Santé audio & raccourcis",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.textMuted,
                            )
                            HubTileGrid(items = audioTiles)
                        }
                    }
                }
            }
        }

        // Bouton flottant principal déplaçable + pilule intelligente contextuelle
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset {
                    IntOffset(
                        x = dragOffsetX.coerceIn(-maxLeftPx, 0f).roundToInt(),
                        y = dragOffsetY.coerceIn(-maxUpPx, 0f).roundToInt(),
                    )
                }
                .padding(end = 14.dp, bottom = 14.dp),
        ) {
            if (!isOnLeftHalf) {
                SuggestionPillSlot(
                    visible = showSuggestionPill,
                    rec = activeRec,
                    onExecute = onExecuteSmartAction,
                    onDismiss = { dismissedSuggestionId = activeRec?.id },
                )
            }

            // Bouton flottant intelligent principal (glisser pour déplacer)
            Box(contentAlignment = Alignment.TopEnd) {
                val containerColor = when {
                    open -> tokens.accentSecondary
                    hasAlert -> tokens.accentDanger
                    isAiBusy -> tokens.accentSecondary
                    else -> tokens.accentPrimary
                }
                val contentColor = when {
                    open || hasAlert || isAiBusy -> tokens.textPrimary
                    else -> tokens.background
                }
                FloatingActionButton(
                    onClick = onToggleOpen,
                    shape = CircleShape,
                    containerColor = containerColor,
                    contentColor = contentColor,
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 8.dp),
                    modifier = Modifier
                        .pointerInput(open, maxLeftPx, maxUpPx) {
                            if (!open) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    dragOffsetX = (dragOffsetX + dragAmount.x).coerceIn(-maxLeftPx, 0f)
                                    dragOffsetY = (dragOffsetY + dragAmount.y).coerceIn(-maxUpPx, 0f)
                                }
                            }
                        }
                        .border(
                            1.5.dp,
                            when {
                                hasAlert -> tokens.accentWarning
                                isRecording -> tokens.accentDanger
                                open -> tokens.accentSecondary
                                else -> tokens.accentPrimary.copy(alpha = 0.85f)
                            },
                            CircleShape,
                        )
                        .testTag("studio_speed_dial_fab"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isAiBusy && !open) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = tokens.textPrimary,
                                modifier = Modifier.size(34.dp),
                            )
                        }
                        Icon(
                            imageVector = when {
                                open -> Icons.Filled.Add
                                hasAlert -> Icons.Filled.Warning
                                else -> Icons.Filled.AutoAwesome
                            },
                            contentDescription = if (open) "Fermer le menu intelligent IA" else "Ouvrir le menu intelligent IA",
                            modifier = Modifier
                                .size(25.dp)
                                .rotate(rotation),
                        )
                    }
                }

                // Badge d'état discret (Alerte `!`, REC, AUTO ou IA)
                val badge = activeRec?.badgeText ?: if (isRecording) "REC" else null
                if (!open && badge != null) {
                    Surface(
                        color = when {
                            hasAlert || isRecording -> tokens.accentDanger
                            else -> tokens.accentSecondary
                        },
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.border(1.dp, tokens.background, RoundedCornerShape(8.dp)),
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                    }
                }
            }

            if (isOnLeftHalf) {
                SuggestionPillSlot(
                    visible = showSuggestionPill,
                    rec = activeRec,
                    onExecute = onExecuteSmartAction,
                    onDismiss = { dismissedSuggestionId = activeRec?.id },
                )
            }
        }
    }
}

@Composable
private fun SuggestionPillSlot(
    visible: Boolean,
    rec: SmartRecommendation?,
    onExecute: (SmartRecommendation) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    AnimatedVisibility(
        visible = visible && rec != null,
        enter = fadeIn() + scaleIn(initialScale = 0.92f),
        exit = fadeOut() + scaleOut(targetScale = 0.92f),
    ) {
        if (rec != null) {
            val pillBorder = when {
                rec.isAlert -> tokens.accentDanger
                rec.actionType == SmartActionType.OPEN_AI_SHEET ||
                    rec.actionType == SmartActionType.QUICK_AI_ACTION -> tokens.accentSecondary
                else -> tokens.accentPrimary
            }
            Surface(
                color = tokens.surfaceElevated.copy(alpha = 0.96f),
                shape = RoundedCornerShape(24.dp),
                tonalElevation = 8.dp,
                modifier = Modifier
                    .border(1.2.dp, pillBorder.copy(alpha = 0.85f), RoundedCornerShape(24.dp))
                    .widthIn(max = 220.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onExecute(rec) }
                            .padding(vertical = 8.dp, horizontal = 2.dp)
                            .testTag("smart_suggestion_pill"),
                    ) {
                        Icon(
                            imageVector = if (rec.isAlert) Icons.Filled.Warning else Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = pillBorder,
                            modifier = Modifier.size(16.dp),
                        )
                        Column {
                            Text(
                                text = rec.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = tokens.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = rec.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss)
                            .testTag("smart_suggestion_dismiss"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Masquer la suggestion",
                            tint = tokens.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HubTileGrid(items: List<HubTileItem>) {
    val rows = items.chunked(2)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { rowItems ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                rowItems.forEach { item ->
                    HubActionTile(
                        item = item,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun HubActionTile(
    item: HubTileItem,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    Surface(
        color = tokens.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .heightIn(min = 52.dp)
            .border(1.dp, item.accent.copy(alpha = 0.36f), RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = item.onClick)
            .testTag(item.testTag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(item.accent.copy(alpha = 0.16f)),
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = item.accent,
                    modifier = Modifier.size(16.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CompactActionButton(
    label: String,
    icon: ImageVector,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val tokens = PulseForgeTheme.tokens
    Surface(
        color = if (enabled) accent.copy(alpha = 0.14f) else tokens.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .heightIn(min = 48.dp)
            .border(1.dp, if (enabled) accent.copy(alpha = 0.55f) else tokens.border, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) accent else tokens.textMuted,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (enabled) tokens.textPrimary else tokens.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TransportMiniButton(
    icon: ImageVector,
    contentDescription: String,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlighted: Boolean = false,
) {
    val tokens = PulseForgeTheme.tokens
    Surface(
        color = if (highlighted) accent.copy(alpha = 0.22f) else tokens.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
            .height(48.dp)
            .border(
                1.dp,
                if (highlighted) accent else tokens.border,
                RoundedCornerShape(12.dp),
            )
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = accent,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
