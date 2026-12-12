package com.xuesui.englishapp

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainSectionsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun cardsAreReachableAndStaySelectedAfterActivityRecreation() {
        compose.onNodeWithTag("section-WORD_MEMORY").assertIsSelected()
        compose.onNodeWithTag("section-WORD_CARDS").performClick().assertIsSelected()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("section-WORD_CARDS").assertIsSelected()
        compose.onNodeWithTag("section-DICTIONARY").performClick().assertIsSelected()
        compose.onNodeWithTag("section-WORD_MEMORY").performClick().assertIsSelected()
    }
}
