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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import com.example.ui.StudioDestination
import com.example.ui.theme.PulseForgeTheme
import com.example.wiki.StudioWikiCatalog
import com.example.wiki.WikiAnswer
import com.example.wiki.WikiCategory

/**
 * Wiki interactif & Assistant d'aide intégré PulseForge (MFTH Studio).
 * - Recherche par mot-clé et filtrage par catégorie
 * - Questions-réponses IA connectées au moteur actif (Mode A/B) avec bascule hors ligne instantanée
 * - Liens directs vers chacun des 12 modules concernés
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WikiHelpSheet(
    isWikiAiBusy: Boolean,
    wikiAnswer: WikiAnswer?,
    aiProviderLabel: String,
    onAskQuestion: (question: String, useAi: Boolean) -> Unit,
    onNavigateTo: (StudioDestination) -> Unit,
    onDismiss: () -> Unit,
) {
    val tokens = PulseForgeTheme.tokens
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<WikiCategory?>(null) }
    var useAiForQuestion by remember { mutableStateOf(true) }

    val articles = remember(query, selectedCategory) {
        StudioWikiCatalog.search(query, selectedCategory)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = tokens.surfaceElevated,
        modifier = Modifier.testTag("wiki_help_sheet"),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null,
                        tint = tokens.accentPrimary,
                    )
                    Column {
                        Text(
                            text = "Wiki interactif & Aide IA",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = tokens.textPrimary,
                        )
                        Text(
                            text = "MFTH Studio · Source Q&R : $aiProviderLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accentSecondary,
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("wiki_close_button")) {
                    Icon(Icons.Filled.Close, contentDescription = "Fermer le Wiki", tint = tokens.textMuted)
                }
            }

            // Barre de recherche & question directe IA / hors ligne
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Chercher ou poser une question (ex. bluetooth, hijaz, profil)…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = tokens.accentPrimary) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("wiki_search_input"),
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                FilterChip(
                    selected = useAiForQuestion,
                    onClick = { useAiForQuestion = !useAiForQuestion },
                    leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(if (useAiForQuestion) "Q&R IA + Hors ligne" else "Hors ligne seul") },
                )
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = { onAskQuestion(query, useAiForQuestion) },
                    enabled = query.isNotBlank() && !isWikiAiBusy,
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentPrimary, contentColor = tokens.background),
                    modifier = Modifier.heightIn(min = 48.dp).testTag("wiki_ask_button"),
                ) {
                    if (isWikiAiBusy) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = tokens.background, modifier = Modifier.size(16.dp))
                    } else {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("Répondre")
                }
            }

            // Réponse dynamique (IA ou Wiki hors ligne)
            if (wikiAnswer != null) {
                Surface(
                    color = tokens.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, tokens.accentSecondary.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                        .testTag("wiki_answer_card"),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = wikiAnswer.sourceLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = tokens.accentSecondary,
                        )
                        Text(
                            text = wikiAnswer.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.textPrimary,
                        )
                        if (wikiAnswer.relatedArticles.isNotEmpty()) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                wikiAnswer.relatedArticles.mapNotNull { art ->
                                    art.targetDestination?.let { dest -> art to dest }
                                }.distinctBy { it.second }.forEach { (art, dest) ->
                                    OutlinedButton(
                                        onClick = {
                                            onDismiss()
                                            onNavigateTo(dest)
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp),
                                    ) {
                                        Text(art.targetLabel.ifBlank { art.title }, maxLines = 1)
                                        Spacer(Modifier.width(4.dp))
                                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Filtres par catégorie
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("Tout (${StudioWikiCatalog.articles.size})") },
                )
                WikiCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label) },
                    )
                }
            }

            // Fiches Wiki
            if (articles.isEmpty()) {
                Text(
                    text = "Aucun article trouvé pour « $query ». Appuyez sur « Répondre » pour interroger l'assistant.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.textMuted,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                articles.forEach { article ->
                    Surface(
                        color = tokens.surface,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, tokens.border, RoundedCornerShape(12.dp)),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = article.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = tokens.accentPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    text = article.category.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.textMuted,
                                )
                            }
                            Text(article.summary, style = MaterialTheme.typography.bodySmall, color = tokens.textPrimary)
                            article.steps.forEachIndexed { idx, step ->
                                Text(
                                    text = "${idx + 1}. $step",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tokens.textSecondary,
                                )
                            }
                            if (article.shortcuts.isNotEmpty()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                ) {
                                    article.shortcuts.forEach { sc ->
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(tokens.surfaceElevated)
                                                .border(1.dp, tokens.borderBright, RoundedCornerShape(6.dp))
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
                                        ) {
                                            Text(sc, style = MaterialTheme.typography.labelSmall, color = tokens.accentWarning)
                                        }
                                    }
                                }
                            }
                            article.targetDestination?.let { dest ->
                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onNavigateTo(dest)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("wiki_goto_${article.id}"),
                                ) {
                                    Text(article.targetLabel.ifBlank { "Ouvrir le module" })
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.padding(bottom = 14.dp))
        }
    }
}
