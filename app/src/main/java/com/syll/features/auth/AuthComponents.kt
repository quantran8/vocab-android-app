package com.syll.features.auth

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.syll.R
import com.syll.app.UserMessage
import com.syll.app.text
import com.syll.designsystem.components.ActionButton
import com.syll.designsystem.components.ActionButtonKind
import com.syll.designsystem.components.CardDivider
import com.syll.designsystem.components.FieldErrorText
import com.syll.designsystem.components.FieldInput
import com.syll.designsystem.components.LabeledField
import com.syll.designsystem.components.SyllieMood
import com.syll.designsystem.components.SyllieView
import com.syll.designsystem.tokens.Spacing
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// Pieces shared by the log-in, sign-up and reset screens (docs/ui-mockup.html, flow 0).

/** iOS `AuthFooterLink`: "New here? Create account", the whole line is the button, pinned to the bottom. */
@Composable
fun AuthFooterLink(prompt: String, link: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = SyllColors.bodyInk)) { append(prompt) }
        append(" ")
        withStyle(SpanStyle(color = SyllColors.link, fontWeight = FontWeight.SemiBold)) { append(link) }
    }
    Text(
        text,
        style = Typography.secondary,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .background(SyllColors.canvas)
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = Spacing.minTouchTarget)
            .padding(horizontal = Spacing.screenGutter, vertical = Spacing.s)
            .padding(bottom = Spacing.xs),
    )
}

/** iOS `AuthMessage`: a 16 sp Ink 600 explanation, with [address] (if any) bold in Ink 950. */
@Composable
fun AuthMessage(text: String, modifier: Modifier = Modifier, address: String? = null, textAlign: TextAlign? = null) {
    val annotated = buildAnnotatedString {
        append(text)
        val start = address?.let { text.indexOf(it) } ?: -1
        if (address != null && start >= 0) {
            addStyle(SpanStyle(color = SyllColors.ink, fontWeight = FontWeight.Bold), start, start + address.length)
        }
    }
    Text(
        annotated,
        style = Typography.body.copy(lineHeight = 22.sp),
        color = SyllColors.bodyInk,
        textAlign = textAlign,
        modifier = modifier,
    )
}

/** iOS `AuthEmailField`: the email input shared by every auth form. */
@Composable
fun AuthEmailField(
    email: String,
    onEmailChange: (String) -> Unit,
    isFocused: Boolean,
    onFocusChange: (Boolean) -> Unit,
    focusRequester: FocusRequester,
    onSubmit: () -> Unit,
    isError: Boolean = false,
    imeAction: ImeAction = ImeAction.Next,
) {
    LabeledField(stringResource(R.string.email), isFocused = isFocused, isError = isError) {
        FieldInput(
            value = email,
            onValueChange = onEmailChange,
            placeholder = stringResource(R.string.you_example_com),
            focusRequester = focusRequester,
            onFocusChange = onFocusChange,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                autoCorrectEnabled = false,
                imeAction = imeAction,
            ),
            onSubmit = onSubmit,
        )
    }
}

/** The pushed pages' bar: the platform back arrow only (iOS `iconOnlyBackButton`). */
@Composable
fun AuthBackBar(onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xxs), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = SyllColors.ink)
        }
    }
}

private enum class SocialProvider { APPLE, GOOGLE }

/**
 * iOS `SocialSignInButtons`: "or continue with", then Apple and Google side by side, logo only: the line above stands in
 * for their labels. On the log-in screen and the onboarding account step. Either provider creates the account on first
 * use, so sign up offers only email and password. Apple runs its web flow in a Custom Tab ([AppleSignIn]).
 * [error] is shown right under the buttons.
 */
@Composable
fun SocialSignInButtons(auth: AuthStore, scope: CoroutineScope, error: UserMessage?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // The provider whose sheet is open or whose token is being checked.
    var busy by remember { mutableStateOf<SocialProvider?>(null) }

    fun signIn(provider: SocialProvider) {
        if (busy != null) return
        auth.clearError()
        busy = provider
        scope.launch {
            try {
                when (provider) {
                    SocialProvider.APPLE -> signInWithApple(context, auth)
                    SocialProvider.GOOGLE -> signInWithGoogle(context, auth)
                }
            } finally {
                busy = null
            }
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        // Decorative for TalkBack: each button says what it continues with.
        Row(
            Modifier.clearAndSetSemantics { },
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardDivider(Modifier.weight(1f))
            Text(stringResource(R.string.or_continue_with), style = Typography.micro, color = SyllColors.mutedInk, textAlign = TextAlign.Center)
            CardDivider(Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.gridGutter)) {
            SocialButton(
                stringResource(R.string.continue_with_apple),
                isBusy = busy == SocialProvider.APPLE,
                enabled = !auth.isSubmitting && busy == null,
                onClick = { signIn(SocialProvider.APPLE) },
                modifier = Modifier.weight(1f),
            ) {
                Icon(painterResource(R.drawable.ic_apple_logo), contentDescription = null, Modifier.size(20.dp), tint = SyllColors.ink)
            }
            SocialButton(
                stringResource(R.string.continue_with_google),
                isBusy = busy == SocialProvider.GOOGLE,
                enabled = !auth.isSubmitting && busy == null,
                onClick = { signIn(SocialProvider.GOOGLE) },
                modifier = Modifier.weight(1f),
            ) {
                // Google's own file; its colours and proportions must not change.
                Image(painterResource(R.drawable.google_logo), contentDescription = null, Modifier.size(20.dp))
            }
        }
        error?.let { FieldErrorText(it.text()) }
    }
}

/** The flat outline button with only a logo, which a spinner replaces while its provider is signing in. */
@Composable
private fun SocialButton(
    label: String,
    isBusy: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    logo: @Composable () -> Unit,
) {
    ActionButton(
        kind = ActionButtonKind.OUTLINE,
        onClick = onClick,
        modifier = modifier.height(Spacing.socialButtonHeight).semantics { contentDescription = label },
        enabled = enabled,
    ) {
        if (isBusy) CircularProgressIndicator(Modifier.size(20.dp), color = SyllColors.mutedInk, strokeWidth = 2.dp) else logo()
    }
}

private suspend fun signInWithApple(context: Context, auth: AuthStore) {
    try {
        val result = AppleSignIn.signIn(context)
        auth.logInWithApple(result.idToken, result.nonce)
    } catch (e: AppleSignIn.Failure.Cancelled) {
        return
    } catch (e: AppleSignIn.Failure.NotConfigured) {
        auth.providerSignInFailed(UserMessage.Resource(R.string.apple_sign_in_isn_t_set_up_yet))
    } catch (e: AppleSignIn.Failure) {
        auth.providerSignInFailed()
    }
}

private suspend fun signInWithGoogle(context: Context, auth: AuthStore) {
    try {
        val result = GoogleSignIn.signIn(context)
        auth.logInWithGoogle(result.idToken, result.nonce)
    } catch (e: GoogleSignIn.Failure.Cancelled) {
        return
    } catch (e: GoogleSignIn.Failure.NotConfigured) {
        auth.providerSignInFailed(UserMessage.Resource(R.string.google_sign_in_isn_t_set_up_yet))
    } catch (e: GoogleSignIn.Failure) {
        auth.providerSignInFailed()
    }
}
