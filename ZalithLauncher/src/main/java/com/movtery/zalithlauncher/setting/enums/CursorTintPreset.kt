package com.movtery.zalithlauncher.setting.enums

/**
 * Built-in color styles for the launcher's virtual cursor.
 * DEFAULT keeps the original colors of imported cursor images.
 */
enum class CursorTintPreset(val argb: Long?) {
    DEFAULT(null),
    WHITE(0xFFFFFFFF),
    CYAN(0xFF35D7FF),
    PINK(0xFFFF5DA2),
    PURPLE(0xFFB388FF),
    LIME(0xFF9BE564),
    GOLD(0xFFFFC857)
}
