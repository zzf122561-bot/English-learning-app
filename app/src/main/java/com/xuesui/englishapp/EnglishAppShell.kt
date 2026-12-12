package com.xuesui.englishapp

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.xuesui.englishapp.dictionary.DictionaryFeature
import com.xuesui.englishapp.dictionary.DictionaryPresentation
import com.xuesui.englishapp.feature.WordMemoryFeature
import com.xuesui.englishapp.feature.WordCardsFeature
import com.xuesui.englishapp.media.MediaMiniPlayer
import com.xuesui.englishapp.media.MediaPlayButton

private enum class MainSection(val label: String, val icon: ImageVector, val activeIcon: ImageVector) {
    WORD_MEMORY("学习", Icons.Outlined.School, Icons.Filled.School),
    WORD_CARDS("记忆卡", Icons.Outlined.Style, Icons.Filled.Style),
    DICTIONARY("词典", Icons.AutoMirrored.Outlined.MenuBook, Icons.AutoMirrored.Filled.MenuBook),
}

@Composable
internal fun EnglishAppShell() {
    var selectedSectionName by rememberSaveable { mutableStateOf(MainSection.WORD_MEMORY.name) }
    var quickLookupQuery by rememberSaveable { mutableStateOf<String?>(null) }
    val stateHolder = rememberSaveableStateHolder()
    val selectedSection = MainSection.entries.firstOrNull { it.name == selectedSectionName } ?: MainSection.WORD_MEMORY
    val imports: StudyImportViewModel = viewModel()
    val importState by imports.state.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) imports.import(uri)
    }

    SaberTheme {
        // The activity ViewModel restores import journals before pending audio cleanup.
        // Playback remains owned by the media service and never auto-starts on launch.
        // Apply and consume system/IME insets once for every feature and quick lookup.
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding(),
        ) {
            val activeQuickQuery = quickLookupQuery
            if (activeQuickQuery != null) {
                stateHolder.SaveableStateProvider("quick-lookup") {
                    DictionaryFeature(
                        initialQuery = activeQuickQuery,
                        presentation = DictionaryPresentation.QUICK_LOOKUP,
                        onClose = { quickLookupQuery = null },
                    )
                }
            } else {
                Scaffold(
                    bottomBar = {
                        Column {
                            MediaMiniPlayer()
                            SectionBar(selectedSection) { selectedSectionName = it.name }
                        }
                    },
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                ) { padding ->
                    SectionEntrance(
                        selectedSection,
                        Modifier
                            .fillMaxSize()
                            .padding(padding)
                            .consumeWindowInsets(padding),
                    ) {
                        stateHolder.SaveableStateProvider("main-${selectedSection.name}") {
                            when (selectedSection) {
                                MainSection.WORD_MEMORY -> WordMemoryFeature(
                                    onLookupRequested = { word ->
                                        if (word.isNotEmpty()) quickLookupQuery = word
                                    },
                                    playbackControl = { documentId, _, paragraphs, index ->
                                        if (canPlayReadingSelection(documentId, paragraphs, index)) {
                                            MediaPlayButton(documentId = documentId, paragraphIndex = index, documents = imports.documents)
                                        } else {
                                            Text("当前播放范围无效。")
                                        }
                                    },
                                    onImportStudyPackage = { if (!importState.busy) picker.launch(arrayOf("*/*")) },
                                    onDocumentDeleted = imports::documentDeleted,
                                )

                                MainSection.DICTIONARY -> DictionaryFeature(
                                    presentation = DictionaryPresentation.FULL,
                                )
                                MainSection.WORD_CARDS -> WordCardsFeature()
                            }
                        }
                    }
                }
            }
            if (importState.message != null) {
                AlertDialog(
                    onDismissRequest = imports::dismissMessage,
                    title = { Text("学习包") },
                    text = { Column {
                        if (importState.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(importState.message.orEmpty())
                    } },
                    confirmButton = { if (!importState.busy) TextButton(onClick = imports::dismissMessage) { Text("知道了") } },
                )
            }
        }
    }
}

@Composable
private fun SectionBar(current: MainSection, select: (MainSection) -> Unit) {
    val palette = MaterialTheme.colorScheme
    HorizontalDivider(color = palette.outlineVariant)
    NavigationBar(
        containerColor = palette.surface,
        tonalElevation = 0.dp,
        windowInsets = WindowInsets(0, 0, 0, 0),
    ) {
        val colors = NavigationBarItemDefaults.colors(
            selectedIconColor = palette.onPrimaryContainer,
            selectedTextColor = palette.primary,
            indicatorColor = palette.primaryContainer,
            unselectedIconColor = palette.onSurfaceVariant,
            unselectedTextColor = palette.onSurfaceVariant,
        )
        for (section in MainSection.entries) {
            val active = current == section
            NavigationBarItem(
                modifier = Modifier.testTag("section-${section.name}"),
                selected = active,
                onClick = { select(section) },
                icon = { Icon(if (active) section.activeIcon else section.icon, contentDescription = null) },
                label = { Text(section.label) },
                colors = colors,
            )
        }
    }
}

@Composable
private fun SectionEntrance(section: MainSection, modifier: Modifier, content: @Composable () -> Unit) {
    // Animate only the incoming content so old WebViews, file pickers and back handlers
    // leave composition immediately. SaveableStateHolder owns each tab's state.
    val entrance = remember(section) { Animatable(0f) }
    LaunchedEffect(entrance) { entrance.animateTo(1f, tween(190, easing = FastOutSlowInEasing)) }
    Box(modifier.graphicsLayer {
        alpha = 0.84f + 0.16f * entrance.value
        translationY = 8.dp.toPx() * (1f - entrance.value)
    }) { content() }
}
