// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.components

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.Choreographer
import android.view.View
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import io.github.oshai.kotlinlogging.KotlinLogging

private val logger = KotlinLogging.logger("snd.komelia.ui.common.components.SplashIconCapture")

/** Lighter than this share of the way from the darkest to the lightest: not part of the bud. */
private const val LIGHT_CUT = 0.1f

/** Longest the splash stays after Android hands it over, if its icon is never laid out. */
private const val MOST_WAIT_MILLIS = 500L

/** Half of it is there, of 255. */
private const val HALF_SEEN = 128

/** The launcher icon on the splash. */
private const val SPLASH_ICON_DP = 160

/** The same for an icon on one plain colour, like the app's own-site build has: Android leaves out the colour. */
private const val SPLASH_ICON_ALONE_DP = 192

/** Less difference than this between darkest and lightest: the picture is one colour. */
private const val LEAST_CONTRAST = 32

/**
 * fork: keeps the splash's own icon as it closes (Android 12 and later), so the app's bud is drawn with its very
 * pixels in its very place: one bud from the splash into the app on every device, whatever shape the device gives
 * icons. The splash is taken away a couple of frames later, once the bud is drawn under it. Before Android 12 the
 * splash shows no icon and the app draws its own.
 */
fun keepSplashIcon(activity: Activity) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    drawSplashIcon(activity)
    keepSplashIconFrom(activity)
}

/**
 * fork: the app's launcher icon as the splash draws it, for the starts without one to keep: a file opened from another
 * app, the app starting itself again after a fault. Without it the waiting bud there was another, with a longer stem.
 */
private fun drawSplashIcon(context: Context) {
    if (SplashIconHolder.icon != null) return
    try {
        val icon = context.applicationInfo.loadIcon(context.packageManager)
        val isAlone = (icon as? AdaptiveIconDrawable)?.background is ColorDrawable
        val sizeDp = if (isAlone) SPLASH_ICON_ALONE_DP else SPLASH_ICON_DP
        val size = (sizeDp * context.resources.displayMetrics.density).toInt()
        val bitmap = createBitmap(size, size)
        icon.setBounds(0, 0, size, size)
        icon.draw(Canvas(bitmap))
        SplashIconHolder.icon = mask(bitmap, 0, 0)
    } catch (e: Exception) {
        logger.warn(e) { "The launcher icon couldn't be drawn; the app draws its own bud" }
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private fun keepSplashIconFrom(activity: Activity) {
    activity.splashScreen.setOnExitAnimationListener { splash ->
        var removed = false
        fun remove() {
            if (removed) return
            removed = true
            splash.remove()
        }
        // never left on screen: gone in half a second whatever happens below
        splash.postDelayed(::remove, MOST_WAIT_MILLIS)
        val icon = splash.iconView
        if (icon == null) {
            remove()
            return@setOnExitAnimationListener
        }
        // the splash is handed over before it is laid out: its icon has no size yet. Its picture is there already
        // (Android draws the icon, in the device's shape, into one picture); the splash centres it on the window
        val picture = ((icon as? ImageView)?.drawable as? BitmapDrawable)?.bitmap
        if (picture != null) {
            try {
                SplashIconHolder.icon = mask(picture.copy(Bitmap.Config.ARGB_8888, true), 0, 0)
                val kept = SplashIconHolder.icon != null
                logger.info { "Splash icon kept from its picture (${picture.width} x ${picture.height}): $kept" }
            } catch (e: Exception) {
                logger.warn(e) { "The splash's icon couldn't be kept; the app draws its own bud" }
            }
            val frames = Choreographer.getInstance()
            frames.postFrameCallback { frames.postFrameCallback { remove() } }
            return@setOnExitAnimationListener
        }
        whenLaidOut(icon) {
            try {
                SplashIconHolder.icon = capture(icon, activity.window.decorView)
                logger.info { "Splash icon kept from its view: ${SplashIconHolder.icon != null}" }
            } catch (e: Exception) {
                logger.warn(e) { "The splash's icon couldn't be kept; the app draws its own bud" }
            } finally {
                // two frames: the bud is drawn in its place before the splash goes
                val frames = Choreographer.getInstance()
                frames.postFrameCallback { frames.postFrameCallback { remove() } }
            }
        }
    }
}

private fun whenLaidOut(view: View, then: () -> Unit) {
    if (view.isLaidOut && view.width > 0) {
        then()
        return
    }
    view.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
        override fun onLayoutChange(
            v: View, left: Int, top: Int, right: Int, bottom: Int,
            oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int,
        ) {
            if (v.width <= 0) return
            v.removeOnLayoutChangeListener(this)
            then()
        }
    })
}

/** The icon as a mask: its dark parts opaque, its light parts (background, vein) clear; where it is from the centre. */
private fun capture(icon: View, window: View): SplashIcon? {
    val width = icon.width
    val height = icon.height
    val sized = width > 0 && height > 0
    if (!sized || window.width <= 0 || window.height <= 0) return null
    val bitmap = createBitmap(width, height)
    icon.draw(Canvas(bitmap))
    val at = IntArray(2)
    icon.getLocationInWindow(at)
    return mask(bitmap, at[0] + width / 2 - window.width / 2, at[1] + height / 2 - window.height / 2)
}

/** [bitmap] (mutable) as a mask: its dark parts opaque, its light parts (background, vein) clear. */
private fun mask(bitmap: Bitmap, fromCentreX: Int, fromCentreY: Int): SplashIcon? {
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

    fun lightness(pixel: Int) =
        ((pixel shr 16 and 0xFF) * 299 + (pixel shr 8 and 0xFF) * 587 + (pixel and 0xFF) * 114) / 1000
    // not the edge of a round icon: what little there is of those pixels can be black, which made the bud paler
    val seen = pixels.filter { (it ushr 24) >= HALF_SEEN }.map { lightness(it) }
    val darkest = seen.minOrNull() ?: return null
    val lightest = seen.max()
    // one colour (the bud alone on a clear ground, as Android hands it over): its own transparency is the mask.
    // Else light and dark (a light ground drawn in): the dark parts are the bud.
    val oneColour = lightest - darkest < LEAST_CONTRAST
    val range = (lightest - darkest).toFloat()
    for (i in pixels.indices) {
        val pixel = pixels[i]
        val shown = (pixel ushr 24) / 255f
        val dark = if (oneColour) 1f else ((lightest - lightness(pixel)) / range - LIGHT_CUT) / (1 - LIGHT_CUT)
        val alpha = (shown * dark.coerceIn(0f, 1f) * 255).toInt()
        pixels[i] = alpha shl 24
    }
    bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    return SplashIcon(mask = bitmap.asImageBitmap(), fromCentreX = fromCentreX, fromCentreY = fromCentreY)
}
