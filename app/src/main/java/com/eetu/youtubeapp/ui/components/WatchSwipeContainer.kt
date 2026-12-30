package com.eetu.youtubeapp.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.RectF
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.widget.FrameLayout
import kotlin.math.abs

/**
 * Container around the Watch WebView that intercepts downward vertical swipes
 * starting inside the video player area to minimize the player into a floating miniplayer,
 * while letting taps, double-taps, horizontal scrubbing, and below-player scrolling pass through.
 */
@SuppressLint("ViewConstructor")
class WatchSwipeContainer(context: Context) : FrameLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val density = context.resources.displayMetrics.density
    private val dragTriggerSlop = maxOf(touchSlop * 2.5f, 24f * density)

    var isInteractive: Boolean = true
    var isDragEnabled: Boolean = false
    var modalOpen: Boolean = false
    var maxDragDistancePx: Float = 800f
    var canContentScrollUp: () -> Boolean = { false }

    private val playerRectPx = RectF()

    var onDragStart: () -> Unit = {}
    var onDragProgress: (Float) -> Unit = {}
    var onDragEnd: (progress: Float, velocityY: Float) -> Unit = { _, _ -> }

    private var downX = 0f
    private var downY = 0f
    private var downRawY = 0f
    private var touchInPlayer = false
    private var isDragging = false
    val isActivelyDragging: Boolean
        get() = isDragging
    private var lastProgress = 0f
    private var velocityTracker: VelocityTracker? = null

    fun updatePlayerRectCss(left: Float, top: Float, right: Float, bottom: Float, modalOpen: Boolean) {
        this.modalOpen = modalOpen
        if (right > left && bottom > top) {
            playerRectPx.set(
                left * density,
                top * density,
                right * density,
                bottom * density
            )
        } else {
            playerRectPx.setEmpty()
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!isInteractive && !isDragging) return false
        return super.dispatchTouchEvent(ev)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!isDragEnabled || modalOpen) return false

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isDragging = false
                touchInPlayer = false
                if (ev.pointerCount == 1 && !canContentScrollUp()) {
                    val effectiveRect = if (!playerRectPx.isEmpty) {
                        playerRectPx
                    } else {
                        val fallbackHeight = (width * 9f / 16f) + (48f * density)
                        RectF(0f, 0f, width.toFloat(), fallbackHeight)
                    }
                    // Exclude the bottom 28dp of the player so progress bar scrubbing isn't intercepted
                    val scrubberGuard = 28f * density
                    val maxTouchY = (effectiveRect.bottom - scrubberGuard).coerceAtLeast(effectiveRect.top + 48f * density)
                    if (ev.x >= effectiveRect.left && ev.x <= effectiveRect.right &&
                        ev.y >= effectiveRect.top && ev.y <= maxTouchY
                    ) {
                        touchInPlayer = true
                        downX = ev.x
                        downY = ev.y
                        downRawY = ev.rawY
                    }
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                touchInPlayer = false
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!touchInPlayer || ev.pointerCount > 1 || canContentScrollUp()) {
                    touchInPlayer = false
                    return false
                }
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (dy > dragTriggerSlop && dy > abs(dx) * 1.6f) {
                    isDragging = true
                    downRawY = ev.rawY
                    lastProgress = 0f
                    velocityTracker?.recycle()
                    velocityTracker = VelocityTracker.obtain()?.apply {
                        addMovement(ev)
                    }
                    parent?.requestDisallowInterceptTouchEvent(true)
                    onDragStart()
                    return true
                } else if (abs(dx) > touchSlop || dy < -touchSlop) {
                    // Horizontal scrub or upward gesture: hand off to WebView
                    touchInPlayer = false
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touchInPlayer = false
                isDragging = false
            }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isDragging) return super.onTouchEvent(event)

        velocityTracker?.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dy = (event.rawY - downRawY).coerceAtLeast(0f)
                val dist = maxDragDistancePx.coerceAtLeast(100f)
                lastProgress = (dy / dist).coerceIn(0f, 1f)
                onDragProgress(lastProgress)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                velocityTracker?.computeCurrentVelocity(1000)
                val vy = velocityTracker?.yVelocity ?: 0f
                velocityTracker?.recycle()
                velocityTracker = null
                val finalProgress = lastProgress
                isDragging = false
                touchInPlayer = false
                onDragEnd(finalProgress, vy)
                return true
            }
        }
        return true
    }
}
