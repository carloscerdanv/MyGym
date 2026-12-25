package com.mygym.app.ui

import androidx.compose.ui.graphics.Color
import com.mygym.app.data.Category

/** "Atardecer" palette (dark variants). Letters and badge shapes back the colours up for colour-blind users. */
object Palette {
    val Strength = Color(0xFF9A92E6)
    val Cardio = Color(0xFF54C0D3)
    val Hiit = Color(0xFFF27C95)
    val Activity = Color(0xFFF5BC7A)
    val OnCategory = Color(0xFF000000)

    fun of(c: Category): Color = when (c) {
        Category.STRENGTH -> Strength
        Category.CARDIO -> Cardio
        Category.HIIT -> Hiit
        Category.ACTIVITY -> Activity
    }

    // App surfaces (shared with the widgets)
    val Page = Color(0xFF1C1C1C)
    val Card = Color(0xFF2A2A2A)
    val Elevated = Color(0xFF3A3A3A)
    val Button = Color(0xFF444444)
    val Accent = Color(0xFF4A8DE6)
    val TextMain = Color(0xFFFFFFFF)
    val TextDim = Color(0xFFD0D0D0)
    val Border = Color(0xFF8C8C8C)
    val BorderSoft = Color(0xFF4D4D4D)
}
