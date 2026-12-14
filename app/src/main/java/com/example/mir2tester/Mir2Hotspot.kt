package com.example.mir2tester

import android.view.MotionEvent
import android.view.View

/**
 * Pointer-safe hit zone for bitmap buttons.
 * The hit region is the rendered view bounds; ACTION_UP outside the bounds
 * never activates the control, and CANCEL always clears the pressed state.
 */
object Mir2Hotspot {
    fun bind(view: View, pressedAlpha: Float = 0.72f, action: () -> Unit) {
        var trackingPointer = -1
        view.setOnTouchListener { target, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    trackingPointer = event.getPointerId(0)
                    target.alpha = pressedAlpha
                    true
                }
                MotionEvent.ACTION_POINTER_DOWN -> true
                MotionEvent.ACTION_MOVE -> {
                    val index = event.findPointerIndex(trackingPointer)
                    val inside = index >= 0 && event.getX(index) >= 0f &&
                        event.getY(index) >= 0f && event.getX(index) < target.width &&
                        event.getY(index) < target.height
                    target.alpha = if (inside) pressedAlpha else 1f
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val index = event.findPointerIndex(trackingPointer)
                    val inside = index >= 0 && event.getX(index) >= 0f &&
                        event.getY(index) >= 0f && event.getX(index) < target.width &&
                        event.getY(index) < target.height
                    target.alpha = 1f
                    trackingPointer = -1
                    if (inside) action()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    target.alpha = 1f
                    trackingPointer = -1
                    true
                }
                else -> true
            }
        }
    }
}
