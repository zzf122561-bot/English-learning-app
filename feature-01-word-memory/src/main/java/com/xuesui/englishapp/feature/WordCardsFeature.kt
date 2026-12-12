package com.xuesui.englishapp.feature

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import com.xuesui.englishapp.cards.CardsViewModel
import com.xuesui.englishapp.cards.WordCardsScreen

@Composable
fun WordCardsFeature() {
    WordCardsScreen(viewModel<CardsViewModel>())
}
