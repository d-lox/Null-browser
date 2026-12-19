package com.nullbrowser.app

import android.graphics.Color

object Accent {
    const val DEFAULT_HEX = "#7CB342"

    val PALETTE: List<Pair<String, String>> = listOf(
        "Green" to "#7CB342",
        "Mint" to "#4DD0A5",
        "Pink" to "#F06292",
        "Red" to "#EF5350",
        "Orange" to "#FFA726",
        "Yellow" to "#FDD835",
        "Blue" to "#64B5F6",
        "Indigo" to "#7986CB",
        "Purple" to "#BA68C8",
        "Teal" to "#26A69A",
        "White" to "#ECEFF1",
    )

    fun color(hex: String): Int = try {
        Color.parseColor(hex)
    } catch (_: Exception) {
        Color.parseColor(DEFAULT_HEX)
    }

    fun nameOf(hex: String): String =
        PALETTE.firstOrNull { it.second.equals(hex, ignoreCase = true) }?.first ?: "Custom"
}
