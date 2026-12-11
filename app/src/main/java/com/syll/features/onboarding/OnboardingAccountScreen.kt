package com.syll.features.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.syll.R
import com.syll.app.LocalAppScope
import com.syll.app.LocalAuthStore
import com.syll.app.LocalOnboardingStore
import com.syll.app.LocalPracticeSessionStore
import com.syll.app.text
import com.syll.designsystem.components.FieldErrorText
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.SecondaryButton
import com.syll.designsystem.components.StatusScreen
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.domain.practice.SessionMode
import com.syll.features.auth.AuthFooterLink
import com.syll.features.auth.AuthPage
import com.syll.features.auth.AuthPageScaffold
import com.syll.features.auth.AuthStore
import com.syll.features.auth.LogInPage
import com.syll.features.auth.ResetPasswordView
import com.syll.features.auth.SignUpView
import com.syll.features.auth.SocialSignInButtons
import com.syll.features.legal.LegalConsentNote
import kotlinx.coroutines.launch

/**
 * iOS `OnboardingAccountScreen`: the account step after Ready (docs/ui-mockup.html, 0b.8). The plan is shown,
 * an account keeps it. Once signed in (here, after confirming an email, or on a relaunch) the plan is sent and the
 * first lesson starts.
 */
@Composable
internal fun OnboardingAccountScreen() {
    val auth = LocalAuthStore.current
    if (auth.phase == AuthStore.Phase.SIGNED_IN) SavingPlanScreen() else CreateAccountScreen()
}

/** The account root, with sign-up, log-in and reset as pushed pages (`null` is the root). */
@Composable
private fun CreateAccountScreen() {
    val store = LocalOnboardingStore.current
    val auth = LocalAuthStore.current
    val motion = LocalMotion.current
    // Outlives this screen: signing in swaps it for the saving screen.
    val appScope = LocalAppScope.current
    var page by rememberSaveable { mutableStateOf<AuthPage?>(null) }
    var email by rememberSaveable { mutableStateOf("") }

    fun open(target: AuthPage?) {
        auth.clearError()
        page = target
    }

    BackHandler(enabled = page != null) { open(if (page == AuthPage.RESET) AuthPage.LOG_IN else null) }

    AnimatedContent(
        targetState = page,
        transitionSpec = { motion.stepTransition(isMovingBack = targetState == null) },
        label = "accountPage",
        modifier = Modifier.fillMaxSize().background(SyllColors.canvas),
    ) { current ->
        when (current) {
            null -> AuthPageScaffold(
                onBack = store::back,
                footer = {
                    AuthFooterLink(
                        prompt = stringResource(R.string.already_have_an_account),
                        link = stringResource(R.string.log_in),
                        onClick = { open(AuthPage.LOG_IN) },
                    )
                },
            ) {
                OnboardingTitle(
                    stringResource(R.string.save_your_study_plan),
                    stringResource(R.string.create_a_free_account_to_keep_your_plan_and_prog),
                )
                PrimaryButton(
                    stringResource(R.string.sign_up_with_email),
                    onClick = { open(AuthPage.SIGN_UP) },
                    modifier = Modifier.padding(top = Spacing.xl),
                )
                Box(Modifier.padding(top = Spacing.l)) {
                    SocialSignInButtons(auth, appScope)
                }
                auth.errorMessage?.let { FieldErrorText(it.text(), Modifier.padding(top = Spacing.s)) }
                LegalConsentNote(Modifier.fillMaxWidth().padding(top = Spacing.m))
            }
            AuthPage.SIGN_UP -> SignUpView(email, { email = it }, onBack = { open(null) }, onLogIn = { open(AuthPage.LOG_IN) })
            AuthPage.LOG_IN -> LogInPage(email, { email = it }, onOpen = ::open, onBack = { open(null) })
            AuthPage.RESET -> ResetPasswordView(email, { email = it }, onBack = { open(AuthPage.LOG_IN) })
        }
    }
}

/**
 * Sends the plan as soon as it appears, then starts the first lesson Ready offered. A failure offers a retry, or
 * logging out of an unintended account.
 */
@Composable
private fun SavingPlanScreen() {
    val store = LocalOnboardingStore.current
    val auth = LocalAuthStore.current
    val practice = LocalPracticeSessionStore.current
    // Starting the lesson swaps this screen out, which would cancel a scope of its own.
    val appScope = LocalAppScope.current

    fun saveAndStart() {
        appScope.launch {
            if (!store.submitPlan()) return@launch
            // Both in one turn, as on Ready, so Home never shows in between.
            store.finish()
            practice.start(SessionMode.DAILY)
        }
    }

    LaunchedEffect(Unit) { saveAndStart() }

    val error = store.errorMessage
    if (error != null && !store.isSaving) {
        StatusScreen(
            title = stringResource(R.string.couldn_t_save_your_plan),
            message = error.text(),
            modifier = Modifier.safeDrawingPadding(),
        ) {
            PrimaryButton(stringResource(R.string.try_again), onClick = ::saveAndStart)
            SecondaryButton(stringResource(R.string.log_out), onClick = { appScope.launch { auth.signOut() } })
        }
    } else {
        StatusScreen(stringResource(R.string.saving_your_plan), isBusy = true, modifier = Modifier.safeDrawingPadding())
    }
}
