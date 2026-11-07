package com.xuesui.englishapp.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.xuesui.englishapp.data.NotebookEntity
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotebookDeletionUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun cancellingConfirmationDoesNotRequestDeletion() {
        var requests = 0
        composeRule.setContent {
            MaterialTheme { LibraryScreen(listOf(notebook()), {}, {}, { _, _ -> }, { requests++ }) }
        }
        composeRule.onNodeWithTag("notebook-menu-42").performClick()
        composeRule.onNodeWithText("删除").performClick()
        composeRule.onNodeWithText("删除这本学习档案？").assertIsDisplayed()
        composeRule.onNodeWithText("保留").performClick()

        composeRule.runOnIdle { assertEquals(0, requests) }
        composeRule.onNodeWithTag("notebook-card-42").assertIsDisplayed()
    }

    @Test
    fun confirmationRequestsDeletionOnceEvenWhenTheRowDisappears() {
        var requests = 0
        val notebooks = mutableStateOf(listOf(notebook()))
        composeRule.setContent {
            MaterialTheme {
                LibraryScreen(notebooks.value, {}, {}, { _, _ -> }, {
                    requests++
                    notebooks.value = emptyList()
                })
            }
        }
        composeRule.onNodeWithTag("notebook-menu-42").performClick()
        composeRule.onNodeWithText("删除").performClick()
        composeRule.onNodeWithText("删除").performClick()

        composeRule.runOnIdle { assertEquals(1, requests) }
        composeRule.onNodeWithTag("notebook-card-42").assertDoesNotExist()
    }

    private fun notebook() = NotebookEntity(42, "Notebook", "fixture.docx", 1, 0, createdAt = 1, updatedAt = 1)
}
