package com.xuesui.englishapp.cards

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CardReviewUiTest {
    @get:Rule val rule = createComposeRule()

    @Test fun chinesePromptHasAnExplicitRevealAndSeparateGradeAndFinish() {
        rule.setContent {
            val card = WordCard("A0001", "harbour", "港口")
            var session by remember { mutableStateOf(ReviewSession(token = "test", total = 1, chineseFirst = true)) }
            MaterialTheme {
                ReviewScreen(CurrentCard(session, card.takeIf { session.position == 0 }), false,
                    flip = { s, show -> session.flip(s.token, s.position, show)?.let { session = it } },
                    grade = { s, rating -> session.grade(s.token, s.position, rating)?.let { session = it } },
                    advance = { s -> session.advance(s.token, s.position)?.let { session = it } },
                    setup = {}, modifier = Modifier.fillMaxSize())
            }
        }
        rule.onNodeWithText("港口").assertIsDisplayed()
        rule.onNodeWithText("harbour").assertDoesNotExist()
        rule.onNodeWithText("记住").assertDoesNotExist()
        rule.onNodeWithText("显示答案").performScrollTo().performClick()
        rule.onNodeWithText("harbour").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("记住").performScrollTo().performClick()
        rule.onNodeWithText("已评为「记住」").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("完成本组").performScrollTo().performClick()
        rule.onNodeWithText("已评分 1 / 1 张").assertIsDisplayed()
    }
}
