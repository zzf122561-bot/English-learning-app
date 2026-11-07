package com.xuesui.englishapp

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import com.xuesui.englishapp.dictionary.DictionaryFeature
import com.xuesui.englishapp.dictionary.DictionaryPresentation
import com.xuesui.englishapp.feature.WordMemoryFeature
import com.xuesui.englishapp.media.MediaMiniPlayer
import com.xuesui.englishapp.media.MediaPlayButton

private enum class MainSection {
    WORD_MEMORY,
    DICTIONARY,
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
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp,
                            ) {
                                val itemColors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                NavigationBarItem(
                                    selected = selectedSection == MainSection.WORD_MEMORY,
                                    onClick = { selectedSectionName = MainSection.WORD_MEMORY.name },
                                    icon = { Icon(Icons.Default.School, contentDescription = null) },
                                    label = { Text("学习") },
                                    colors = itemColors,
                                )
                                NavigationBarItem(
                                    selected = selectedSection == MainSection.DICTIONARY,
                                    onClick = { selectedSectionName = MainSection.DICTIONARY.name },
                                    icon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
                                    label = { Text("词典") },
                                    colors = itemColors,
                                )
                            }
                        }
                    },
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                ) { padding ->
                    Box(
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
                                    playbackControl = { documentId, title, paragraphs, index ->
                                        val request = remember(documentId, title, paragraphs, index) {
                                            createPlaybackReadingRequest(documentId, title, paragraphs, index)
                                        }
                                        if (request != null) {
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
