package com.stickly.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.stickly.res.Res
import com.stickly.res.onboarding_enable
import com.stickly.res.onboarding_later
import com.stickly.res.onboarding_text
import com.stickly.res.onboarding_title
import com.stickly.ui.components.AdaptiveButtonRow
import com.stickly.ui.components.EmptyState
import com.stickly.ui.components.SticklyButton
import com.stickly.ui.components.SticklyButtonStyle
import com.stickly.ui.theme.SticklySpacing
import org.jetbrains.compose.resources.stringResource

/** Просим только уведомления: без них приложение не работает совсем. */
@Composable
fun OnboardingScreen(onEnable: () -> Unit, onLater: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
        val height = maxHeight
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.padding(top = height / 6)) {
                EmptyState(stringResource(Res.string.onboarding_title), stringResource(Res.string.onboarding_text))
            }
            AdaptiveButtonRow(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(SticklySpacing.l)) {
                SticklyButton(stringResource(Res.string.onboarding_later), onLater, style = SticklyButtonStyle.TEXT)
                SticklyButton(stringResource(Res.string.onboarding_enable), onEnable)
            }
        }
    }
}
