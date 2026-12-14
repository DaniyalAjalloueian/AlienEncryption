package com.daniyal.alienencryption.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

@Immutable
data class AlienColors(
  val bg: Color,
  val sf: Color,
  val fd: Color,
  val ln: Color,
  val tx: Color,
  val mu: Color,
  val ac: Color,
  val ai: Color,
  val sg: Color,
  val er: Color,
  val ok: Color,
  val tr: Color,
  val isDark: Boolean,
)

val LightAlienColors =
  AlienColors(
    bg = Color(0xFFEEF1F7),
    sf = Color(0xFFFFFFFF),
    fd = Color(0xFFF6F7FB),
    ln = Color(0xFFD3D9E8),
    tx = Color(0xFF161A2C),
    mu = Color(0xFF566086),
    ac = Color(0xFFA85600),
    ai = Color(0xFFFFFFFF),
    sg = Color(0xFF0A6A88),
    er = Color(0xFFB3261E),
    ok = Color(0xFF1A7A45),
    tr = Color(0xFF9AA3C4),
    isDark = false,
  )

val DarkAlienColors =
  AlienColors(
    bg = Color(0xFF0C1120),
    sf = Color(0xFF141A31),
    fd = Color(0xFF0E1326),
    ln = Color(0xFF28315A),
    tx = Color(0xFFE8EBF8),
    mu = Color(0xFF97A1C6),
    ac = Color(0xFFFFB454),
    ai = Color(0xFF1B1200),
    sg = Color(0xFF6FDCFF),
    er = Color(0xFFFF9494),
    ok = Color(0xFF7FE3A4),
    tr = Color(0xFF3A4470),
    isDark = true,
  )
