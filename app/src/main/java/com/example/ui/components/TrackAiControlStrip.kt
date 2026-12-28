package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ai.AiQuickAction
import com.example.ai.TrackAiLock
import com.example.ui.theme.PulseForgeTheme

/**
 * Barre compacte contextuelle (Phase 4) intégrée à chaque module :
 * - Verrou individuel Manuel / Auto pour la piste concernée
 * - Raccourcis IA contextuels en 1 tap + ouverture directe de l'assistant IA filtré.
 */
@Composable
fun TrackAiControlStrip(
    lock: TrackAiLock,
    isLocked: Boolean,
    quickActions: List<AiQuickAction>,
    onToggleLock: (TrackAiLock) -> Unit,
    onTriggerQuickAction: (AiQuickAction) -> Unit,
    onOpenAiQuickSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val lockColor = if (isLocked) tokens.accentWarning else tokens.accentSuccess

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
    ) {
        // Verrou Manuel / Auto par piste
        Surface(
            color = lockColor.copy(alpha = 0.16f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .border(1.dp, lockColor.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .clickable { onToggleLock(lock) }
                .testTag("track_lock_${lock.id}"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Icon(
                    imageVector = if (isLocked) Icons.Filled.Lock else Icons.Filled.LockOpen,
                    contentDescription = if (isLocked) "Déverrouiller ${lock.label} pour l'IA" else "Verrouiller ${lock.label} en manuel",
                    tint = lockColor,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = if (isLocked) "${lock.shortLabel} : Manuel" else "${lock.shortLabel} : Auto",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = lockColor,
                    maxLines = 1,
                )
            }
        }

        // Actions IA rapides contextuelles
        quickActions.take(2).forEach { qa ->
            Surface(
                color = tokens.surfaceElevated,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .border(1.dp, tokens.accentSecondary.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !isLocked) { onTriggerQuickAction(qa) }
                    .testTag("module_quick_ai_${qa.id}"),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = if (isLocked) tokens.textMuted else tokens.accentSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = qa.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isLocked) tokens.textMuted else tokens.textPrimary,
                        maxLines = 1,
                    )
                }
            }
        }

        // Bouton IA discret contextuel
        Surface(
            color = tokens.accentSecondary.copy(alpha = 0.16f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .border(1.dp, tokens.accentSecondary.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                .clip(RoundedCornerShape(10.dp))
                .clickable { onOpenAiQuickSheet() }
                .testTag("module_ai_open_${lock.id}"),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = "Assistant IA contextuel ${lock.label}",
                    tint = tokens.accentSecondary,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "IA",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = tokens.accentSecondary,
                )
            }
        }
    }
}
