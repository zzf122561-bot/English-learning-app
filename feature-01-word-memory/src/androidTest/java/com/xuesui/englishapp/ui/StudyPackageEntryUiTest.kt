package com.xuesui.englishapp.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StudyPackageEntryUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun wordAndStudyPackageHaveSeparateImportCallbacks() {
        var wordImports = 0
        var packageImports = 0
        composeRule.setContent {
            MaterialTheme {
                LibraryScreen(emptyList(), { wordImports++ }, {}, { _, _ -> }, {},
                    onImportStudyPackage = { packageImports++ })
            }
        }
        composeRule.onNodeWithTag("import-notebook").performClick()
        composeRule.onNodeWithTag("import-study-package").performClick()
        composeRule.runOnIdle {
            assertEquals(1, wordImports)
            assertEquals(1, packageImports)
        }
    }

    @Test
    fun oldCallerWithoutPackageCallbackKeepsWordImportOnly() {
        composeRule.setContent {
            MaterialTheme { LibraryScreen(emptyList(), {}, {}, { _, _ -> }, {}) }
        }
        composeRule.onNodeWithTag("import-notebook").fetchSemanticsNode()
        composeRule.onNodeWithTag("import-study-package").assertDoesNotExist()
    }
}
