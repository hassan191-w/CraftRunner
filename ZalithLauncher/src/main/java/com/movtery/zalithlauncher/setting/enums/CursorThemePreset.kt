package com.movtery.zalithlauncher.setting.enums

/**
 * Built-in, offline cursor looks inspired by familiar desktop cursor families.
 * Arrow artwork is bundled in the APK; the other pointer roles use the same
 * selected palette so the complete cursor set stays visually consistent.
 */
enum class CursorThemePreset(val tintArgb: Long?, val arrowDrawable: Int) {
    WINDOWS_11(null, com.movtery.zalithlauncher.R.drawable.cursor_theme_windows_11),
    WINDOWS_7(0xFF2D6DB5, com.movtery.zalithlauncher.R.drawable.cursor_theme_windows_7),
    WINDOWS_XP(0xFF2864B5, com.movtery.zalithlauncher.R.drawable.cursor_theme_windows_xp),
    LINUX(0xFF30343B, com.movtery.zalithlauncher.R.drawable.cursor_theme_linux),
    MACOS(null, com.movtery.zalithlauncher.R.drawable.cursor_theme_macos),
    CUSTOM(null, com.movtery.zalithlauncher.R.drawable.cursor_theme_windows_11)
}
