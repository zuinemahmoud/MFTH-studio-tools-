package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.core.AppLogEntry
import com.example.core.LogSeverity
import com.example.ui.theme.PulseForgeTheme
import com.example.ui.theme.ThemeCatalog
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/**
 * Écran d'accueil animé léger (~1,1 s, interruptible d'un tap) aux couleurs MFTH Studio.
 */
@Composable
fun MfthSplashOverlay(
    visible: Boolean,
    lowPowerMode: Boolean,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = PulseForgeTheme.tokens
    val scale = remember { Animatable(0.88f) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        if (lowPowerMode) {
            scale.snapTo(1f)
            alpha.snapTo(1f)
            delay(500L)
        } else {
            alpha.animateTo(1f, animationSpec = tween(260))
            scale.animateTo(1.03f, animationSpec = tween(420, easing = FastOutSlowInEasing))
            scale.animateTo(1.0f, animationSpec = tween(200))
            delay(380L)
        }
        onFinished()
    }

    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(animationSpec = tween(240)),
        modifier = modifier.fillMaxSize(),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(tokens.surfaceElevated, tokens.background),
                    ),
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onFinished,
                )
                .testTag("mfth_splash_overlay"),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .scale(scale.value)
                    .alpha(alpha.value)
                    .padding(24.dp),
            ) {
                Surface(
                    color = tokens.accentPrimary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .size(84.dp)
                        .border(2.dp, tokens.accentPrimary, RoundedCornerShape(24.dp)),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = "MFTH Studio PulseForge",
                            tint = tokens.accentPrimary,
                            modifier = Modifier.size(46.dp),
                        )
                    }
                }
                Text(
                    text = "MFTH STUDIO",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = tokens.accentSecondary,
                )
                Text(
                    text = "PulseForge",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = tokens.textPrimary,
                )
                Text(
                    text = "Audio float32 · IA Locale & Cloud · Touchez pour ouvrir",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.textMuted,
                )
            }
        }
    }
}

/**
 * Fenêtre « À propos MFTH Studio, Apparence & Journal de diagnostic ».
 */
@Composable
fun AboutStudioDialog(
    themeId: String,
    textScaleFactor: Float,
    lowPowerMode: Boolean,
    logs: List<AppLogEntry>,
    onSelectTheme: (String) -> Unit,
    onTextScaleChange: (Float) -> Unit,
    onLowPowerChange: (Boolean) -> Unit,
    onExportLogs: (Uri, String) -> Unit,
    onClearLogs: () -> Unit,
    onOpenWiki: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val versionStr = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    val exportLogLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) onExportLogs(uri, versionStr)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.surfaceElevated,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = tokens.accentPrimary)
                    Column {
                        Text("MFTH Studio · PulseForge", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text("Version $versionStr", style = MaterialTheme.typography.labelSmall, color = tokens.textMuted)
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "Fermer", tint = tokens.textMuted)
                }
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                // Identité & Changelog récent
                Surface(
                    color = tokens.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, tokens.border, RoundedCornerShape(12.dp)),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Nouveautés de cette version", style = MaterialTheme.typography.labelLarge, color = tokens.accentSecondary)
                        Text("• Sécurité audio en arrière-plan & coupure micro propre", style = MaterialTheme.typography.bodySmall)
                        Text("• Multi-profils API, SSE streaming, retries & scan ports locaux", style = MaterialTheme.typography.bodySmall)
                        Text("• 5 thèmes (dont Studio Clair & Noir OLED) + taille texte", style = MaterialTheme.typography.bodySmall)
                        Text("• Profil portable (.pulseforge-profile.json) sans clé API", style = MaterialTheme.typography.bodySmall)
                        Text("• Wiki interactif & journal d'erreurs exportable", style = MaterialTheme.typography.bodySmall)
                    }
                }

                // Apparence rapide
                Surface(
                    color = tokens.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, tokens.border, RoundedCornerShape(12.dp)),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.Palette, contentDescription = null, tint = tokens.accentPrimary, modifier = Modifier.size(18.dp))
                            Text("Thèmes & confort", style = MaterialTheme.typography.labelLarge, color = tokens.textPrimary)
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        ) {
                            ThemeCatalog.allThemes.forEach { t ->
                                FilterChip(
                                    selected = themeId == t.id,
                                    onClick = { onSelectTheme(t.id) },
                                    label = { Text(t.displayName) },
                                    modifier = Modifier.testTag("about_theme_${t.id}"),
                                )
                            }
                        }
                        Column {
                            Text(
                                "Taille du texte : ${(textScaleFactor * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.textSecondary,
                            )
                            Slider(
                                value = textScaleFactor,
                                onValueChange = onTextScaleChange,
                                valueRange = 0.9f..1.25f,
                                steps = 6,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Mode Éco batterie & mémoire", style = MaterialTheme.typography.bodySmall)
                                Text("Réduit les lueurs et animations", style = MaterialTheme.typography.labelSmall, color = tokens.textMuted)
                            }
                            Switch(checked = lowPowerMode, onCheckedChange = onLowPowerChange)
                        }
                    }
                }

                // Confidentialité & permissions (transparence Play Store)
                Surface(
                    color = tokens.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, tokens.border, RoundedCornerShape(12.dp)),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Confidentialité & permissions", style = MaterialTheme.typography.labelLarge, color = tokens.accentSuccess)
                        Text("• Zéro publicité, zéro traceur publicitaire, aucun compte obligatoire", style = MaterialTheme.typography.bodySmall)
                        Text("• Microphone (optionnel) : utilisé uniquement sur appui « Micro » et stocké en local", style = MaterialTheme.typography.bodySmall)
                        Text("• Projets & samples : enregistrés localement sur l'appareil (import via sélecteur système)", style = MaterialTheme.typography.bodySmall)
                        Text("• IA cloud (optionnelle) : requêtes chiffrées HTTPS uniquement lorsque vous les déclenchez", style = MaterialTheme.typography.bodySmall)
                    }
                }

                // Journal d'erreurs interne
                Surface(
                    color = tokens.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().border(1.dp, tokens.border, RoundedCornerShape(12.dp)),
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.BugReport, contentDescription = null, tint = tokens.accentWarning, modifier = Modifier.size(18.dp))
                                Text("Journal interne (${logs.size})", style = MaterialTheme.typography.labelLarge)
                            }
                            if (logs.isNotEmpty()) {
                                TextButton(onClick = onClearLogs) {
                                    Text("Vider", color = tokens.accentDanger)
                                }
                            }
                        }
                        if (logs.isEmpty()) {
                            Text("Aucune alerte ni erreur enregistrée.", style = MaterialTheme.typography.bodySmall, color = tokens.textMuted)
                        } else {
                            logs.take(10).forEach { entry ->
                                val color = when (entry.severity) {
                                    LogSeverity.CRASH, LogSeverity.ERROR -> tokens.accentDanger
                                    LogSeverity.WARN -> tokens.accentWarning
                                    LogSeverity.INFO -> tokens.accentSuccess
                                }
                                Text(
                                    text = "[${entry.severity.label}] ${entry.source} : ${entry.message}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = color,
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { exportLogLauncher.launch("pulseforge_diagnostic.txt") },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("about_export_logs_button"),
                        ) {
                            Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Exporter le journal (.txt)")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onOpenWiki()
            }) {
                Text("Ouvrir Wiki", color = tokens.accentSecondary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Fermer", color = tokens.accentPrimary)
            }
        },
    )
}
