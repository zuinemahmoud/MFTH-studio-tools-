package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.composer.StylePack
import com.example.composer.StyleTemplate
import com.example.composer.StyleTemplates
import com.example.music.MusicTheory
import com.example.ui.theme.PulseForgeTheme

/**
 * Écran Créer : 12 styles musicaux complets prêts à jouer sans Internet,
 * variation intelligente en un geste et accès direct au Studio IA.
 */
@Composable
fun CreateScreen(
    activeStyleId: String?,
    currentBpm: Int,
    onApplyStyle: (StyleTemplate, Boolean) -> Unit,
    onVariation: () -> Unit,
    onOpenAiStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    var autoPlay by rememberSaveable { mutableStateOf(true) }
    var selectedPack by rememberSaveable { mutableStateOf(StylePack.ALL) }
    val visibleStyles = StyleTemplates.filterByPack(selectedPack)

    val cardAccents = listOf(
        tokens.accentSecondary,
        tokens.accentWarning,
        tokens.accentPrimary,
        tokens.accentSuccess,
        tokens.padColors.getOrElse(9) { tokens.accentPrimary },
        tokens.padColors.getOrElse(4) { tokens.accentSuccess },
        tokens.padColors.getOrElse(10) { tokens.accentPrimary },
        tokens.accentDanger,
        tokens.padColors.getOrElse(3) { tokens.accentWarning },
        tokens.padColors.getOrElse(6) { tokens.accentSecondary },
        tokens.padColors.getOrElse(12) { tokens.accentSecondary },
        tokens.padColors.getOrElse(13) { tokens.accentWarning },
    )

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 164.dp),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxSize()
            .background(tokens.background)
            .testTag("create_screen"),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Surface(
                color = tokens.surfaceElevated,
                shape = RoundedCornerShape(tokens.cardCornerRadius),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, tokens.borderBright, RoundedCornerShape(tokens.cardCornerRadius)),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Créer en un geste",
                                style = MaterialTheme.typography.titleMedium,
                                color = tokens.textPrimary,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${StyleTemplates.allStyles.size} styles · ${StylePack.entries.size - 1} packs prêts à jouer",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textSecondary,
                            )
                        }
                        Surface(
                            color = tokens.surfaceHighest,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.border(1.dp, tokens.border, RoundedCornerShape(8.dp)),
                        ) {
                            Text(
                                text = "$currentBpm BPM",
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.accentPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Écoute immédiate",
                                style = MaterialTheme.typography.labelLarge,
                                color = tokens.textPrimary,
                            )
                            Text(
                                text = "Lance la lecture dès l'application d'un style",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.textMuted,
                            )
                        }
                        Switch(
                            checked = autoPlay,
                            onCheckedChange = { autoPlay = it },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = tokens.background,
                                checkedTrackColor = tokens.accentPrimary,
                                uncheckedThumbColor = tokens.textSecondary,
                                uncheckedTrackColor = tokens.surfaceHighest,
                            ),
                            modifier = Modifier.testTag("create_autoplay_switch"),
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedButton(
                            onClick = onVariation,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("create_variation_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shuffle,
                                contentDescription = "Créer une variation",
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Variation",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FilledTonalButton(
                            onClick = onOpenAiStudio,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = tokens.accentSecondary.copy(alpha = 0.18f),
                                contentColor = tokens.accentSecondary,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("create_open_ai_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = "Ouvrir le Studio IA",
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Studio IA",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                StylePack.entries.forEach { pack ->
                    val count = StyleTemplates.filterByPack(pack).size
                    FilterChip(
                        selected = selectedPack == pack,
                        onClick = { selectedPack = pack },
                        label = {
                            Text(
                                text = "${pack.label} ($count)",
                                maxLines = 1,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = tokens.accentPrimary.copy(alpha = 0.22f),
                            selectedLabelColor = tokens.accentPrimary,
                        ),
                        modifier = Modifier.testTag("create_pack_${pack.id}"),
                    )
                }
            }
        }

        itemsIndexed(visibleStyles, key = { _, style -> style.id }) { index, style ->
            val accent = cardAccents[index % cardAccents.size]
            val selected = activeStyleId == style.id
            StyleTemplateCard(
                style = style,
                accent = accent,
                selected = selected,
                autoPlay = autoPlay,
                onApply = { onApplyStyle(style, autoPlay) },
            )
        }

        item(span = { GridItemSpan(maxLineSpan) }) {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StyleTemplateCard(
    style: StyleTemplate,
    accent: Color,
    selected: Boolean,
    autoPlay: Boolean,
    onApply: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val rootLabel = MusicTheory.ROOT_NAMES.getOrElse(style.rootNote) { "C" }
    val kitName = stringResource(style.kitType.labelRes)
    val shape = RoundedCornerShape(tokens.cardCornerRadius)

    Surface(
        color = if (selected) tokens.surfaceHighest else tokens.surfaceElevated,
        shape = shape,
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) accent else tokens.border,
                shape = shape,
            )
            .clip(shape)
            .clickable(onClick = onApply)
            .testTag("style_card_${style.id}"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Bandeau d'accent néon identifiant rapidement le style
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(accent.copy(alpha = if (selected) 1f else 0.72f)),
            )
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = style.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = tokens.textPrimary,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = "${style.bpm}",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Text(
                    text = style.mood,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    StyleBadge(
                        text = "$rootLabel ${style.scale.label}",
                        color = accent,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    StyleBadge(
                        text = kitName,
                        color = tokens.textSecondary,
                    )
                }

                Text(
                    text = "Swing ${style.swingPercent}% · ${style.activeFx.size} FX actifs",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(Modifier.height(2.dp))

                Button(
                    onClick = onApply,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selected) accent else accent.copy(alpha = 0.2f),
                        contentColor = if (selected) tokens.background else accent,
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("style_apply_${style.id}"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (autoPlay) "Créer & écouter" else "Appliquer",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StyleBadge(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    Surface(
        color = tokens.surface,
        shape = RoundedCornerShape(6.dp),
        modifier = modifier.border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(6.dp)),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        )
    }
}
