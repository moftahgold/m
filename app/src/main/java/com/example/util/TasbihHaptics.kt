package com.example.util

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

object TasbihHaptics {

    @Suppress("DEPRECATION")
    private fun getVibrator(context: Context): Vibrator? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    fun vibrateTap(context: Context) {
        val vibrator = getVibrator(context) ?: return
        runCatching {
            if (!vibrator.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(
                    VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                vibrator.vibrate(18L)
            }
        }
    }

    @Suppress("DEPRECATION")
    fun vibrateTargetReached(context: Context) {
        val vibrator = getVibrator(context) ?: return
        runCatching {
            if (!vibrator.hasVibrator()) return
            val timings = longArrayOf(0L, 90L, 65L, 140L, 65L, 220L)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val amplitudes = intArrayOf(0, 180, 0, 220, 0, 255)
                if (vibrator.hasAmplitudeControl()) {
                    vibrator.vibrate(VibrationEffect.createWaveform(timings, amplitudes, -1))
                } else {
                    vibrator.vibrate(VibrationEffect.createWaveform(timings, -1))
                }
            } else {
                vibrator.vibrate(timings, -1)
            }
        }
    }
}
