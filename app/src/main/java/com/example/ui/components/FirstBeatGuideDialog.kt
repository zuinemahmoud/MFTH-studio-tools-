package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.PulseForgeTheme

/**
 * Guide interactif de démarrage rapide (100% local, zéro compte requis)
 * permettant de créer son premier beat en 4 étapes concrètes.
 */
@Composable
fun FirstBeatGuideDialog(
    isPlaying: Boolean,
    onApplyStarterStyle: (styleId: String) -> Unit,
    onTogglePlay: () -> Unit,
    onOpenSlicerLibrary: () -> Unit,
    onOpenAutomationMixer: () -> Unit,
    onFinish: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    var pickedStyleId by remember { mutableStateOf<String?>(null) }
    var didPlay by remember { mutableStateOf(isPlaying) }
    var didExploreTool by remember { mutableStateOf(false) }

    val starterStyles = remember {
        listOf(
            "trap" to "Trap",
            "lofi" to "Lo-Fi",
            "techno" to "Techno",
            "amapiano" to "Amapiano",
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.MusicNote, contentDescription = null, tint = tokens.accentPrimary)
                Column {
                    Text("Votre premier beat en 60s", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("100% hors-ligne · Zéro compte requis", style = MaterialTheme.typography.labelSmall, color = tokens.accentSuccess)
                }
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                // Étape 1 : Choisir un style
                GuideStepCard(
                    done = pickedStyleId != null,
                    title = "1. Chargez un groove instantané",
                    subtitle = "29 styles complets disponibles (batterie, basse, synthé et FX).",
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                    ) {
                        starterStyles.forEach { (id, label) ->
                            FilterChip(
                                selected = pickedStyleId == id,
                                onClick = {
                                    pickedStyleId = id
                                    onApplyStarterStyle(id)
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("guide_style_$id"),
                            )
                        }
                    }
                }

                // Étape 2 : Lancer la lecture
                GuideStepCard(
                    done = didPlay || isPlaying,
                    title = "2. Écoutez votre pattern en boucle",
                    subtitle = "Appuyez sur Lecture puis jouez les pads en temps réel.",
                ) {
                    Button(
                        onClick = {
                            didPlay = true
                            onTogglePlay()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isPlaying) tokens.accentDanger else tokens.accentPrimary,
                        ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("guide_play_toggle"),
                    ) {
                        Icon(
                            if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isPlaying) "Pause" else "Lancer la lecture")
                    }
                }

                // Étape 3 : Explorer Slicer & Automation
                GuideStepCard(
                    done = didExploreTool,
                    title = "3. Personnalisez avec le Slicer & l'Automation",
                    subtitle = "Découpez vos boucles sur les pads ou dessinez des courbes de filtre.",
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                didExploreTool = true
                                onDismiss()
                                onOpenSlicerLibrary()
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("guide_open_slicer"),
                        ) {
                            Icon(Icons.Filled.ContentCut, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Slicer")
                        }
                        OutlinedButton(
                            onClick = {
                                didExploreTool = true
                                onDismiss()
                                onOpenAutomationMixer()
                            },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("guide_open_automation"),
                        ) {
                            Icon(Icons.Filled.Timeline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Courbes")
                        }
                    }
                }

                // Étape 4 : Stockage local
                GuideStepCard(
                    done = true,
                    title = "4. Tout reste sur votre appareil",
                    subtitle = "Vos 125 samples, projets et exports WAV/MIDI/ZIP sont 100% locaux et sauvegardés automatiquement.",
                ) {}
            }
        },
        confirmButton = {
            Button(
                onClick = onFinish,
                colors = ButtonDefaults.buttonColors(containerColor = tokens.accentPrimary),
                modifier = Modifier.heightIn(min = 48.dp).testTag("guide_finish_button"),
            ) {
                Text("C'est parti !")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Plus tard", color = tokens.textMuted)
            }
        },
    )
}

@Composable
private fun GuideStepCard(
    done: Boolean,
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    Surface(
        color = tokens.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, if (done) tokens.accentSuccess.copy(alpha = 0.45f) else tokens.border, RoundedCornerShape(12.dp)),
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    if (done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (done) tokens.accentSuccess else tokens.textMuted,
                    modifier = Modifier.size(18.dp),
                )
                Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
            }
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = tokens.textSecondary)
            content()
        }
    }
}
