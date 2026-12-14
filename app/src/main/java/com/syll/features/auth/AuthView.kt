package com.syll.features.auth

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import com.syll.BuildConfig
import com.syll.R
import com.syll.app.LocalAuthStore
import com.syll.app.text
import com.syll.designsystem.components.FieldErrorText
import com.syll.designsystem.components.LabeledField
import com.syll.designsystem.components.PasswordInput
import com.syll.designsystem.components.PrimaryButton
import com.syll.designsystem.components.ScreenTitle
import com.syll.designsystem.components.TextLink
import com.syll.designsystem.motion.LocalMotion
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.domain.PasswordPolicy
import com.syll.features.legal.LegalConsentNote
import kotlinx.coroutines.launch

/** The log-in screen and the pages it leads to (iOS `NavigationStack` destinations). [depth]: how far into the stack. */
internal enum class AuthPage(val depth: Int) { LOG_IN(1), SIGN_UP(2), EMAIL(2), RESET(3) }

/**
 * iOS `AuthView`: log in with email, Apple or Google (docs/ui-mockup.html, 0.1–0.2), opened from onboarding's Welcome
 * ("I already have an account"), which [onBack] returns to. The email form ([LogInEmailPage], which leads to
 * [ResetPasswordView]) and creating an account ([SignUpView]) are pushed pages with a back arrow.
 * The email typed on one page carries over to the others, like the iOS `@Binding`.
 */
@Composable
fun AuthView(onBack: (() -> Unit)?, onOpenGallery: () -> Unit = {}) {
    val auth = LocalAuthStore.current
    val motion = LocalMotion.current
    var page by rememberSaveable { mutableStateOf(AuthPage.LOG_IN) }
    var email by rememberSaveable { mutableStateOf("") }

    // Errors stay on the page they came up on.
    fun open(target: AuthPage) {
        auth.clearError()
        page = target
    }

    BackHandler(enabled = page != AuthPage.LOG_IN || onBack != null) {
        when (page) {
            AuthPage.LOG_IN -> onBack?.invoke()
            AuthPage.RESET -> open(AuthPage.EMAIL)
            else -> open(AuthPage.LOG_IN)
        }
    }

    AnimatedContent(
        targetState = page,
        transitionSpec = { motion.stepTransition(isMovingBack = targetState.depth < initialState.depth) },
        label = "authPage",
        modifier = Modifier.fillMaxSize().background(SyllColors.canvas),
    ) { current ->
        when (current) {
            AuthPage.LOG_IN -> LogInPage(
                showsError = page == AuthPage.LOG_IN,
                onOpen = ::open,
                onBack = onBack,
                onOpenGallery = onOpenGallery,
            )
            AuthPage.EMAIL -> LogInEmailPage(email, { email = it }, onForgotPassword = { open(AuthPage.RESET) }, onBack = { open(AuthPage.LOG_IN) })
            AuthPage.SIGN_UP -> SignUpView(email, { email = it }, onBack = { open(AuthPage.LOG_IN) })
            AuthPage.RESET -> ResetPasswordView(email, { email = it }, onBack = { open(AuthPage.EMAIL) })
        }
    }
}

/**
 * iOS `LogInPage`: choosing how to log in (0.1), Welcome's sky with Syllie, then the ways in. There is no title: the
 * email button says what the screen is. The onboarding account step has the other ways in itself, so it opens
 * [LogInEmailPage] directly.
 */
@Composable
internal fun LogInPage(
    /** False while another page is opening over this one: its errors aren't this page's. */
    showsError: Boolean,
    onOpen: (AuthPage) -> Unit,
    onBack: (() -> Unit)?,
    onOpenGallery: () -> Unit = {},
) {
    val auth = LocalAuthStore.current
    val scope = rememberCoroutineScope()
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    BoxWithConstraints(Modifier.fillMaxSize().background(SyllColors.canvas)) {
        val syllieHeight = minOf(maxHeight * 0.235f, MaxSkySyllieHeight)
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                SkyAndWays(
                    viewportHeight = maxHeight,
                    // Syllie, the room around him and the status bar.
                    minSkyHeight = syllieHeight + Spacing.xl * 2 + topInset,
                    sky = { LogInSky(syllieHeight, topInset) },
                    ways = {
                        Column(Modifier.padding(horizontal = Spacing.screenGutter, vertical = Spacing.xs)) {
                            auth.accountDeletedNotice?.let {
                                Text(
                                    it.text(),
                                    style = Typography.secondary,
                                    color = SyllColors.ink,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.m),
                                )
                            }
                            PrimaryButton(
                                stringResource(R.string.log_in_with_email),
                                onClick = { onOpen(AuthPage.EMAIL) },
                                enabled = !auth.isSubmitting,
                            )
                            SocialSignInButtons(
                                auth,
                                scope,
                                error = if (showsError) auth.errorMessage else null,
                                modifier = Modifier.padding(top = Spacing.l),
                            )
                            LegalConsentNote(Modifier.fillMaxWidth().padding(top = Spacing.m))
                            if (BuildConfig.DEBUG) {
                                TextLink(
                                    stringResource(R.string.debug_design_gallery),
                                    onClick = onOpenGallery,
                                    color = SyllColors.mutedInk,
                                    modifier = Modifier.align(Alignment.CenterHorizontally),
                                )
                            }
                        }
                    },
                )
            }
            AuthFooterLink(
                prompt = stringResource(R.string.new_here),
                link = stringResource(R.string.create_account),
                onClick = { onOpen(AuthPage.SIGN_UP) },
            )
        }
        if (onBack != null) Box(Modifier.padding(top = topInset)) { AuthBackBar(onBack) }
    }
}

/** The sky takes what the buttons leave, never less than [minSkyHeight]: at large text sizes the page scrolls instead. */
@Composable
private fun SkyAndWays(viewportHeight: Dp, minSkyHeight: Dp, sky: @Composable () -> Unit, ways: @Composable () -> Unit) {
    Layout(contents = listOf(sky, ways), modifier = Modifier.verticalScroll(rememberScrollState())) { (skies, columns), constraints ->
        val loose = constraints.copy(minHeight = 0)
        val buttons = columns.single().measure(loose)
        val skyHeight = maxOf(viewportHeight.roundToPx() - buttons.height, minSkyHeight.roundToPx())
        val backdrop = skies.single().measure(Constraints.fixed(constraints.maxWidth, skyHeight))
        layout(constraints.maxWidth, skyHeight + buttons.height) {
            backdrop.place(0, 0)
            buttons.place(0, skyHeight)
        }
    }
}

/** iOS `LogInEmailPage`: the log-in form (0.1a, with an error 0.2). Resetting a password is pushed from here. */
@Composable
internal fun LogInEmailPage(
    email: String,
    onEmailChange: (String) -> Unit,
    onForgotPassword: () -> Unit,
    onBack: () -> Unit,
) {
    val auth = LocalAuthStore.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    var password by rememberSaveable { mutableStateOf("") }
    var emailFocused by remember { mutableStateOf(false) }
    var passwordFocused by remember { mutableStateOf(false) }
    val emailFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }

    val error = auth.errorMessage
    val trimmedEmail = email.trim()
    val canSubmit = !auth.isSubmitting && trimmedEmail.isNotEmpty() && PasswordPolicy.hasAllowedLength(password)

    fun submit() {
        if (!canSubmit) return
        focusManager.clearFocus()
        scope.launch { auth.logIn(trimmedEmail, password) }
    }

    AuthPageScaffold(onBack = onBack) {
        ScreenTitle(stringResource(R.string.log_in), Modifier.padding(top = Spacing.xs))

        Column(Modifier.padding(top = Spacing.xl), verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
            AuthEmailField(
                email = email,
                onEmailChange = {
                    onEmailChange(it)
                    if (error != null) auth.clearError()
                },
                isFocused = emailFocused,
                onFocusChange = { emailFocused = it },
                focusRequester = emailFocus,
                onSubmit = { passwordFocus.requestFocus() },
                isError = error != null,
            )
            LabeledField(stringResource(R.string.password), isFocused = passwordFocused, isError = error != null) {
                PasswordInput(
                    value = password,
                    onValueChange = {
                        password = it
                        if (error != null) auth.clearError()
                    },
                    placeholder = stringResource(R.string.at_least_8_characters),
                    focusRequester = passwordFocus,
                    onFocusChange = { passwordFocused = it },
                    onSubmit = ::submit,
                )
            }
        }

        error?.let { FieldErrorText(it.text(), Modifier.padding(top = Spacing.s)) }

        Box(Modifier.fillMaxWidth().padding(top = Spacing.xs), contentAlignment = Alignment.CenterEnd) {
            TextLink(
                stringResource(R.string.forgot_password),
                onClick = {
                    focusManager.clearFocus()
                    // The reset's new password must not reuse what was typed to log in.
                    password = ""
                    onForgotPassword()
                },
            )
        }

        PrimaryButton(
            title = stringResource(R.string.log_in),
            onClick = ::submit,
            enabled = canSubmit,
            modifier = Modifier.padding(top = Spacing.m),
        )

        if (auth.isSubmitting) BusyIndicator()
    }
}

/**
 * The layout every auth page shares: a scrolling column with the practice gutter on the canvas, an optional
 * back bar on top and an optional footer pinned above the keyboard.
 */
@Composable
internal fun AuthPageScaffold(
    onBack: (() -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(SyllColors.canvas).safeDrawingPadding().imePadding()) {
        if (onBack != null) AuthBackBar(onBack)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screenGutter)
                .padding(bottom = Spacing.l),
            content = content,
        )
        footer?.invoke()
    }
}

@Composable
internal fun ColumnScope.BusyIndicator() {
    CircularProgressIndicator(
        color = SyllColors.mutedInk,
        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = Spacing.s),
    )
}
