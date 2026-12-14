package com.syll.features.legal

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import com.syll.BuildConfig
import com.syll.R
import com.syll.designsystem.tokens.SyllColors
import com.syll.designsystem.tokens.Typography
import com.syll.features.premium.openUrl

/** Terms of Use and Privacy Policy pages (`-PtermsUrl`, `-PprivacyPolicyUrl`); empty leaves a link out. */
object LegalLinks {
    val terms: String? = BuildConfig.TERMS_URL.ifEmpty { null }
    val privacy: String? = BuildConfig.PRIVACY_POLICY_URL.ifEmpty { null }
}

/**
 * iOS `LegalConsentNote`: "By continuing, you agree to the Terms and Privacy Policy", both names linked. Short names and
 * no blue, so it stays quieter than the links that lead somewhere in the app.
 */
@Composable
fun LegalConsentNote(modifier: Modifier = Modifier, textAlign: TextAlign = TextAlign.Center) {
    val context = LocalContext.current
    val text = consentText(
        template = stringResource(R.string.by_continuing_you_agree_to_the_x_and_x),
        links = listOf(
            stringResource(R.string.consent_terms) to LegalLinks.terms,
            stringResource(R.string.consent_privacy) to LegalLinks.privacy,
        ),
        open = { context.openUrl(it) },
    )
    Text(text, style = Typography.caption, color = SyllColors.mutedInk, textAlign = textAlign, modifier = modifier)
}

private val placeholder = Regex("%(\\d)\\\$s")

private fun consentText(template: String, links: List<Pair<String, String?>>, open: (String) -> Unit): AnnotatedString =
    buildAnnotatedString {
        val linkStyles = TextLinkStyles(SpanStyle(color = SyllColors.ink700, fontWeight = FontWeight.SemiBold))
        var last = 0
        placeholder.findAll(template).forEach { match ->
            append(template.substring(last, match.range.first))
            val (title, url) = links.getOrNull(match.groupValues[1].toInt() - 1) ?: ("" to null)
            if (url == null) {
                append(title)
            } else {
                withLink(LinkAnnotation.Clickable(title, linkStyles) { open(url) }) { append(title) }
            }
            last = match.range.last + 1
        }
        append(template.substring(last))
    }
