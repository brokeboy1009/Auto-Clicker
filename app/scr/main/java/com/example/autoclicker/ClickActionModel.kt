package com.example.autoclicker

import android.view.View
import android.view.WindowManager

enum class ActionType {
    CLICK,
    SWIPE
}

data class ClickActionModel(
    val id: Int,
    val type: ActionType,
    var startX: Int,
    var startY: Int,
    var endX: Int = startX,
    var endY: Int = startY,
    var delayAfterMs: Long = 150L,
    var swipeDurationMs: Long = 350L,
    var startView: View? = null,
    var startParams: WindowManager.LayoutParams? = null,
    var endView: View? = null,
    var endParams: WindowManager.LayoutParams? = null
)
