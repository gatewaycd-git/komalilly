// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image

import snd.komelia.ui.reader.image.common.GestureVelocity
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.DecayAnimationSpec
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.Orientation.Horizontal
import androidx.compose.foundation.gestures.Orientation.Vertical
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.math.max
import kotlin.math.min

private val logger = KotlinLogging.logger("snd.komelia.ui.reader.image.ScreenScaleState")

class ScreenScaleState {
    val zoom = MutableStateFlow(1f)
    private val zoomLimits = MutableStateFlow(1.0f..5f)
    private var currentOffset = Offset.Zero

    val areaSize = MutableStateFlow(IntSize.Zero)
    val targetSize = MutableStateFlow(Size(1f, 1f))

    val offsetXLimits = MutableStateFlow(-1f..1f)
    val offsetYLimits = MutableStateFlow(-1f..1f)

    private val scrollScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    // fork (upstream #178): one finger followed, no fling after a pinch (see GestureVelocity)
    private val gestureVelocity = GestureVelocity()

    @Volatile
    private var isPageSwiped = false

    val scrollOrientation = MutableStateFlow<Orientation?>(null)
    val scrollReversed = MutableStateFlow(false)
    private val scrollState = MutableStateFlow<ScrollableState?>(null)

    val transformation = MutableStateFlow(Transformation(offset = Offset.Zero, scale = 1f))

    @Volatile
    var composeScope: CoroutineScope? = null

    @Volatile
    private var scrollJob: Job? = null

    @Volatile
    private var enableOverscrollArea = false

    fun scaleFor100PercentZoom() =
        max(
            areaSize.value.width.toFloat() / targetSize.value.width,
            areaSize.value.height.toFloat() / targetSize.value.height
        )

    fun scaleForFullVisibility() =
        min(
            areaSize.value.width.toFloat() / targetSize.value.width,
            areaSize.value.height.toFloat() / targetSize.value.height
        )

    fun zoomToScale(zoom: Float) = zoom * scaleFor100PercentZoom()

    private fun limitTargetInsideArea(areaSize: IntSize, targetSize: Size, zoom: Float?) {
        this.areaSize.value = areaSize
        this.targetSize.value = Size(
            width = targetSize.width,
            height = targetSize.height
        )
        updateLowestZoom()
        if (zoom != null) this.zoom.value = zoom

        applyLimits()
    }

    fun setAreaSize(areaSize: IntSize) {
        this.areaSize.value = areaSize
        if (targetSize.value == Size(1f, 1f)) {
            setTargetSize(areaSize.toSize())
        }
    }

    fun setTargetSize(targetSize: Size, zoom: Float? = null) {
        if (targetSize == this.targetSize.value && zoom == this.zoom.value) return
        limitTargetInsideArea(areaSize.value, targetSize, zoom)
    }

    /**
     * fork (10 Dec): the lowest zoom, the one that shows the whole page. With no size yet (a page loaded before the
     * screen is measured, or an empty page) the sum is 0 / 0, and the limits it gave made the zoom fail with an error
     * that ends the app: the old limits are kept then.
     */
    private fun updateLowestZoom() {
        val fullyVisible = scaleForFullVisibility() / scaleFor100PercentZoom()
        val most = zoomLimits.value.endInclusive
        if (fullyVisible.isFinite() && fullyVisible <= most) zoomLimits.value = fullyVisible..most
    }

    private fun applyLimits() {
        // fork (10 Dec): nothing to fit yet (no screen size, or a page of no size): see [updateLowestZoom]
        val noArea = areaSize.value.width <= 0 || areaSize.value.height <= 0
        val noPage = targetSize.value.width <= 0f || targetSize.value.height <= 0f
        if (noArea || noPage) return
        zoom.value = zoom.value.coerceIn(zoomLimits.value)
        val scale = zoomToScale(zoom.value)
        offsetXLimits.update { offsetLimits(targetSize.value.width * scale, areaSize.value.width.toFloat()) }
        offsetYLimits.update { offsetLimits(targetSize.value.height * scale, areaSize.value.height.toFloat()) }

        currentOffset = Offset(
            currentOffset.x.coerceIn(offsetXLimits.value),
            currentOffset.y.coerceIn(offsetYLimits.value),
        )

        val newTransform = Transformation(offset = currentOffset, scale = zoomToScale(zoom.value))
        transformation.value = newTransform
    }

    private fun offsetLimits(targetSize: Float, areaSize: Float): ClosedFloatingPointRange<Float> {
        val areaCenter = areaSize / 2
        val targetCenter = targetSize / 2
        val extra = (targetCenter - areaCenter).coerceAtLeast(0f)
        val overscroll = if (enableOverscrollArea) areaCenter else 0f
        return -extra - overscroll..extra + overscroll
    }

    fun scrollTo(offset: Offset) {
        scrollJob?.cancel()
        // fork (29 Dec): with nothing on screen to scroll it is there at once, it was an error
        val coroutineScope = composeScope ?: return setOffset(offset)
        scrollJob = coroutineScope.launch {
            logger.info { "current offset $currentOffset" }
            AnimationState(
                typeConverter = Offset.VectorConverter,
                initialValue = currentOffset,
            ).animateTo(
                targetValue = offset,
                animationSpec = tween(durationMillis = 1000)
            ) {
                currentOffset = value
                applyLimits()
            }
            logger.info { "scrolled to offset $currentOffset" }
        }
    }

    /** fork (30 Dec): all of the page (or what is in its place) in the middle, at once. */
    fun showWhole() {
        scrollJob?.cancel()
        setZoom(0f)
        setOffset(Offset.Zero)
    }

    suspend fun performFling(spec: DecayAnimationSpec<Offset>) {
        val scale = transformation.value.scale
        val velocity = (gestureVelocity.finish() ?: return).div(scale)

        var lastValue = Offset(0f, 0f)
        AnimationState(
            typeConverter = Offset.VectorConverter,
            initialValue = Offset.Zero,
            initialVelocity = Offset(velocity.x, velocity.y),
        ).animateDecay(spec) {
            val delta = value - lastValue
            lastValue = value

            if (scrollState.value == null) {
                val canPanHorizontally = when {
                    delta.x < 0 -> canPanLeft()
                    delta.x > 0 -> canPanRight()
                    else -> false
                }
                val canPanVertically = when {
                    delta.y > 0 -> canPanDown()
                    delta.y < 0 -> canPanUp()
                    else -> false
                }
                if (!canPanHorizontally && !canPanVertically) {
                    this.cancelAnimation()
                    return@animateDecay
                }
            }

            addPan(delta)
        }
    }

    /** Whether a drag with the finger moving left (or right) would still pan the page rather than hit its edge. */
    fun canPanHorizontally(fingerMovesLeft: Boolean): Boolean = if (fingerMovesLeft) canPanLeft() else canPanRight()

    /** fork (23 Dec): how much of the window's width the page takes. */
    fun widthInView(): Float =
        (targetSize.value.width * transformation.value.scale).coerceAtMost(areaSize.value.width.toFloat())

    /** fork (23 Dec): the same up and down. */
    fun canPanVertically(fingerMovesUp: Boolean): Boolean = if (fingerMovesUp) canPanUp() else canPanDown()

    private fun canPanUp(): Boolean {
        return currentOffset.y > offsetYLimits.value.start
    }

    private fun canPanDown(): Boolean {
        return currentOffset.y < offsetYLimits.value.endInclusive
    }

    private fun canPanLeft(): Boolean {
        return currentOffset.x > offsetXLimits.value.start
    }

    private fun canPanRight(): Boolean {
        return currentOffset.x < offsetXLimits.value.endInclusive
    }

    fun addPan(pan: Offset) {
        val zoomToScale = zoomToScale(zoom.value)
        val newOffset = currentOffset + (pan * zoomToScale)
        currentOffset = newOffset
        applyLimits()
        val delta = (newOffset - currentOffset)

        when (scrollOrientation.value) {
            Vertical -> applyScroll((delta / -zoomToScale).y)
            Horizontal -> applyScroll((delta / -zoomToScale).x)
            null -> {}
        }
    }

    fun addPan(changes: List<PointerInputChange>, pan: Offset) {
        if (isPageSwiped) return
        gestureVelocity.track(changes)
        addPan(pan)
    }

    /** fork: a finger went down: a new gesture, measured afresh. */
    fun onGestureStart() {
        isPageSwiped = false
        gestureVelocity.start()
    }

    /** fork (23 Dec): this gesture turns the page: the finger moves the whole page, not the part of it that shows. */
    fun onPageSwipe() {
        isPageSwiped = true
        gestureVelocity.zoomed()
    }

    /** fork (23 Dec): a second finger joined: a pinch, and it moves the page as ever. */
    fun onPageSwipeOver() {
        isPageSwiped = false
    }

    /** fork: a pinch zoom: this gesture ends without a fling. */
    fun onPinchZoom() = gestureVelocity.zoomed()

    private fun applyScroll(value: Float) {
        if (value == 0f) return
        val scrollState = this.scrollState.value
        if (scrollState != null) {
            scrollScope.launch { scrollState.scrollBy(if (scrollReversed.value) -value else value) }
        }
    }

    fun multiplyZoom(zoomMultiplier: Float, focus: Offset = Offset.Zero) {
        setZoom(zoom.value * zoomMultiplier, focus)
    }

    fun addZoom(addZoom: Float, focus: Offset = Offset.Zero) {
        setZoom(zoom.value + addZoom, focus)
    }

    fun setScrollState(scrollableState: ScrollableState?) {
        this.scrollState.value = scrollableState
    }

    fun setScrollOrientation(orientation: Orientation, reversed: Boolean) {
        this.scrollOrientation.value = orientation
        this.scrollReversed.value = reversed
    }

    fun setZoom(zoom: Float, focus: Offset = Offset.Zero) {
        val newZoom = zoom.coerceIn(zoomLimits.value)
        val newOffset = Transformation.offsetOf(
            point = transformation.value.pointOf(focus),
            transformedPoint = focus,
            scale = zoomToScale(newZoom)
        )
        this.currentOffset = newOffset
        this.zoom.value = newZoom
        applyLimits()
    }

    fun setOffset(offset: Offset) {
        currentOffset = offset
        applyLimits()
    }

    fun enableOverscrollArea(enable: Boolean) {
        this.enableOverscrollArea = enable
        applyLimits()
    }

    fun apply(other: ScreenScaleState) {
        scrollJob?.cancel()
        currentOffset = other.currentOffset

        if (other.targetSize.value != this.targetSize.value || other.zoom.value != this.zoom.value) {
            this.areaSize.value = other.areaSize.value
            this.targetSize.value = Size(
                width = other.targetSize.value.width,
                height = other.targetSize.value.height
            )
            updateLowestZoom()
            this.zoom.value = other.zoom.value
        }
        applyLimits()
    }

    data class Transformation(
        val offset: Offset,
        val scale: Float,
    ) {
        fun pointOf(transformedPoint: Offset) = (transformedPoint - offset) / scale

        companion object {
            // is derived from the equation `point = (transformedPoint - offset) / scale`
            fun offsetOf(point: Offset, transformedPoint: Offset, scale: Float) =
                transformedPoint - point * scale
        }
    }
}
