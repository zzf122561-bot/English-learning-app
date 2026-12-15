package com.xuesui.englishapp.media

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** Exercises the actual panel semantics using synthetic, controllable transport snapshots. */
class PlayerAccessibilityTest {
    @get:Rule val ui = createAndroidComposeRule<MediaTestActivity>()

    @Test fun idleCollapseQueueNavigationAndAccessibleSeek() {
        val document = PackageFormat.document(PackageFixtures.documentJson(count = 3).toByteArray())
        val selection = AudioSelection("d", document, "rev", (0..2).map { File("synthetic-$it.wav") }, List(3) { 48000L })
        var snapshot by mutableStateOf(MediaPlaybackState())
        val progress = mutableStateOf(PlaybackProgress())
        var seek: Pair<Long, String?>? = null
        var stopCalls = 0
        ui.setContent {
            MaterialTheme {
                PlayerPanel(snapshot, progress,
                    onToggle = { snapshot = snapshot.copy(phase = MediaPhase.PAUSED, desired = false) },
                    onAdjacent = { direction -> snapshot = snapshot.copy(paragraph = (snapshot.paragraph ?: 0) + direction) },
                    onSeek = { position, id -> seek = position to id },
                    onSpeed = {}, onSelect = { index -> snapshot = snapshot.copy(paragraph = index) },
                    onStop = { stopCalls++ },
                )
            }
        }
        ui.onNodeWithText(document.title).assertDoesNotExist()
        ui.runOnIdle {
            snapshot = MediaPlaybackState(phase = MediaPhase.PLAYING, documentId = "d", paragraph = 0,
                indexes = listOf(0, 1, 2), desired = true, selection = selection)
            progress.value = PlaybackProgress(1000, 2000, "rev:0")
        }
        ui.onNodeWithContentDescription("暂停播放").performClick()
        ui.onNodeWithContentDescription("继续播放").assertExists()
        ui.onNodeWithText(document.title).performClick()
        ui.onNodeWithContentDescription("本段播放进度").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { action -> assertTrue(action(1500f)) }
        ui.runOnIdle { assertEquals(1500L to "rev:0", seek) }
        ui.onNodeWithContentDescription("上一段").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithContentDescription("下一段").performClick()
        ui.onNodeWithContentDescription("打开播放队列").performClick()
        ui.onNodeWithText("定位当前段").performClick()
        ui.onNodeWithText("第2段").assertIsSelected()
        ui.onNodeWithText("第3段").performScrollTo().performClick()
        ui.onNodeWithContentDescription("下一段").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithContentDescription("收起播放器").performClick()
        ui.runOnIdle { assertEquals(0, stopCalls); assertEquals(2, snapshot.paragraph); assertFalse(snapshot.desired) }
    }
}
