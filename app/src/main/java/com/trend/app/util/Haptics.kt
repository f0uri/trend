package com.trend.app.util

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

object Haptics {

    /** Every control: light, immediate, and the same on every tap. */
    fun tap(view: View) {
        view.performHapticFeedback(
            HapticFeedbackConstants.CONTEXT_CLICK,
            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
        )
    }

    /** A like is worth a firmer tick than a tap, on the phones that have one. */
    fun like(view: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(
                HapticFeedbackConstants.CONFIRM,
                HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
            )
        } else {
            tap(view)
        }
    }
}
