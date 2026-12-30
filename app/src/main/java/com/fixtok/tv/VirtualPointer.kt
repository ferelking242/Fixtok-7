package com.fixtok.tv

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.webkit.WebView

/**
 * On-screen pointer for pages that only react to a mouse. The D-pad moves it,
 * OK clicks where it stands.
 */
class VirtualPointer(
    private val pointerView: View,
    private val bounds: View,
    private val stepPx: Float,
) {

    var isEnabled: Boolean = false
        private set

    private var x = 0f
    private var y = 0f
    private var placed = false

    fun enable() {
        isEnabled = true
        if (!placed) {
            x = (usableWidth() - size()).coerceAtLeast(0f) / 2f
            y = (usableHeight() - size()).coerceAtLeast(0f) / 2f
            placed = true
        }
        pointerView.visibility = View.VISIBLE
        pointerView.bringToFront()
        apply()
    }

    fun disable() {
        isEnabled = false
        pointerView.visibility = View.GONE
    }

    fun move(dx: Int, dy: Int) {
        if (!isEnabled) return
        x = (x + dx * stepPx).coerceIn(0f, (usableWidth() - size()).coerceAtLeast(0f))
        y = (y + dy * stepPx).coerceIn(0f, (usableHeight() - size()).coerceAtLeast(0f))
        apply()
    }

    fun click(webView: WebView) {
        if (!isEnabled) return
        val pointX = x + size() / 2f
        val pointY = y + size() / 2f
        val downAt = SystemClock.uptimeMillis()
        sendTouch(webView, pointX, pointY, downAt, MotionEvent.ACTION_DOWN)
        sendTouch(webView, pointX, pointY, downAt, MotionEvent.ACTION_UP)
    }

    private fun sendTouch(webView: WebView, px: Float, py: Float, downAt: Long, action: Int) {
        val event = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, px, py, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        webView.dispatchTouchEvent(event)
        event.recycle()
    }

    private fun apply() {
        // The pointer sits in the root frame, the stage is centred inside it.
        pointerView.translationX = bounds.left + x
        pointerView.translationY = bounds.top + y
    }

    private fun usableWidth(): Float = bounds.width.toFloat().takeIf { it > 0 } ?: 1920f

    private fun usableHeight(): Float = bounds.height.toFloat().takeIf { it > 0 } ?: 1080f

    private fun size(): Float =
        pointerView.width.toFloat().takeIf { it > 0 } ?: pointerView.layoutParams?.width?.toFloat() ?: 48f
}
