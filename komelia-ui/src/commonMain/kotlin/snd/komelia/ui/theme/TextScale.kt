// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.bricolage_grotesque_bold
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.fraunces_bold
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.fraunces_semibold
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.fraunces_medium
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.literata_bold
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.literata_semibold
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.literata_medium
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.bricolage_grotesque_medium
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.bricolage_grotesque_semibold
import org.jetbrains.compose.resources.Font
import org.jetbrains.compose.resources.FontResource
import snd.komelia.settings.model.HeadingFont
import snd.komelia.settings.model.TextSize
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.WindowSizeClass

/** How much bigger body text and headings are than Material's defaults. */
data class TextScale(val body: Float, val heading: Float)

/**
 * The screen's own sizing: phones as designed; tablets grow body text a little and headings more, the wider the
 * screen; desktop windows grow only headings. Automatic uses it as is; Small / Medium / Large set the body size and
 * keep the screen's heading proportion.
 */
fun textScale(size: TextSize, platform: PlatformType, width: WindowSizeClass): TextScale {
    val screen = when {
        platform != PlatformType.MOBILE -> TextScale(1f, 1.1f)
        width == WindowSizeClass.COMPACT -> TextScale(1f, 1f)
        width == WindowSizeClass.MEDIUM -> TextScale(1.06f, 1.12f)
        else -> TextScale(1.10f, 1.20f)
    }
    val body = when (size) {
        TextSize.AUTO -> return screen
        TextSize.SMALL -> 0.9f
        TextSize.MEDIUM -> 1f
        TextSize.LARGE -> 1.15f
    }
    return TextScale(body, body * screen.heading / screen.body)
}

private fun TextUnit.times(f: Float): TextUnit = if (isSpecified) this * f else this
private fun TextStyle.scaled(f: Float) = copy(fontSize = fontSize.times(f), lineHeight = lineHeight.times(f))
private fun TextStyle.heading(f: Float, family: FontFamily?) =
    scaled(f).let { if (family == null) it
        else it.copy(fontFamily = family, fontWeight = it.fontWeight ?: FontWeight.Medium) }

/**
 * The heading typeface picked in Settings > Appearance. Bricolage Grotesque, Literata and Fraunces are bundled (SIL
 * Open Font License) so they work offline; [HeadingFont.SYSTEM] is null: headings stay in the device's own typeface.
 */
@Composable
fun headingFontFamily(font: HeadingFont = HeadingFont.LITERATA): FontFamily? = when (font) {
    HeadingFont.SYSTEM -> null
    HeadingFont.BRICOLAGE -> headingFamily(
        Res.font.bricolage_grotesque_medium, Res.font.bricolage_grotesque_semibold, Res.font.bricolage_grotesque_bold,
    )
    HeadingFont.LITERATA -> headingFamily(Res.font.literata_medium, Res.font.literata_semibold, Res.font.literata_bold)
    HeadingFont.FRAUNCES -> headingFamily(Res.font.fraunces_medium, Res.font.fraunces_semibold, Res.font.fraunces_bold)
}

@Composable
private fun headingFamily(medium: FontResource, semibold: FontResource, bold: FontResource) = FontFamily(
    Font(medium, FontWeight.Normal),
    Font(medium, FontWeight.Medium),
    Font(semibold, FontWeight.SemiBold),
    Font(bold, FontWeight.Bold),
)

/**
 * Material's type scale with body sizes multiplied by [scale].body and headings (display, headline, title large) by
 * [scale].heading and set in [headingFamily].
 */
fun scaledTypography(scale: TextScale, headingFamily: FontFamily? = null, base: Typography = Typography()): Typography =
    base.copy(
        displayLarge = base.displayLarge.heading(scale.heading, headingFamily),
        displayMedium = base.displayMedium.heading(scale.heading, headingFamily),
        displaySmall = base.displaySmall.heading(scale.heading, headingFamily),
        headlineLarge = base.headlineLarge.heading(scale.heading, headingFamily),
        headlineMedium = base.headlineMedium.heading(scale.heading, headingFamily),
        headlineSmall = base.headlineSmall.heading(scale.heading, headingFamily),
        titleLarge = base.titleLarge.heading(scale.heading, headingFamily),
        titleMedium = base.titleMedium.scaled(scale.body), titleSmall = base.titleSmall.scaled(scale.body),
        bodyLarge = base.bodyLarge.scaled(scale.body), bodyMedium = base.bodyMedium.scaled(scale.body),
        bodySmall = base.bodySmall.scaled(scale.body), labelLarge = base.labelLarge.scaled(scale.body),
        labelMedium = base.labelMedium.scaled(scale.body), labelSmall = base.labelSmall.scaled(scale.body),
    )

/**
 * Page measurements for the screen size: side margins, how wide long text may run before it wraps, and the cover
 * width on the series and book pages ([cover], used when the page is not COMPACT wide).
 */
data class PageLayout(val margin: Dp, val readingWidth: Dp, val wide: Boolean, val cover: Dp = 190.dp)

fun pageLayout(platform: PlatformType, width: WindowSizeClass, height: WindowSizeClass): PageLayout = when {
    // a short window (phone in landscape) is wide but low: a full-height cover filled the screen and squeezed
    // the details beside the summary into a column one word wide; details go below the summary instead
    height == WindowSizeClass.COMPACT && width != WindowSizeClass.COMPACT ->
        PageLayout(24.dp, 640.dp, wide = false, cover = 130.dp)

    platform != PlatformType.MOBILE ->
        PageLayout(32.dp, 640.dp, wide = width != WindowSizeClass.COMPACT, cover = 230.dp)

    width == WindowSizeClass.COMPACT -> PageLayout(16.dp, Dp.Unspecified, wide = false)
    width == WindowSizeClass.MEDIUM -> PageLayout(24.dp, 640.dp, wide = false)
    else -> PageLayout(32.dp, 640.dp, wide = true, cover = 230.dp)
}

val LocalPageLayout = staticCompositionLocalOf { PageLayout(16.dp, Dp.Unspecified, wide = false) }
