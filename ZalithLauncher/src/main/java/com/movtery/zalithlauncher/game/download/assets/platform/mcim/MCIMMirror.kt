/*
 * Zalith Launcher 2
 * Copyright (C) 2025 MovTery <movtery228@qq.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.movtery.zalithlauncher.game.download.assets.platform.mcim

import com.movtery.zalithlauncher.setting.AllSettings
import com.movtery.zalithlauncher.setting.enums.MirrorSourceType
import com.movtery.zalithlauncher.utils.isChinaMainland

private const val ROOT = "https://mod.mcimirror.top"

private const val CURSEFORGE_CDN = "https://edge.forgecdn.net"
private const val MODRINTH_CDN = "https://cdn.modrinth.com"

/**
 * MCIM supports CurseForge as a keyless fallback globally.
 * Modrinth mirroring remains limited to the existing China-region behavior.
 */
private fun String.toMCIMMirrorUrlOrNull(): String? {
    val origin = when {
        startsWith(CURSEFORGE_CDN) -> CURSEFORGE_CDN
        isChinaMainland() && startsWith(MODRINTH_CDN) -> MODRINTH_CDN
        else -> return null
    }
    return replaceFirst(origin, ROOT)
}

/**
 * Build download URL candidates in the configured official/mirror priority.
 * CurseForge CDN URLs can use MCIM in every region; Modrinth keeps its existing
 * China-region-only mirror policy.
 */
fun String.mapMCIMMirrorUrls(): List<String> {
    val mirroredUrl = toMCIMMirrorUrlOrNull() ?: return listOf(this)
    return when (AllSettings.assetDownloadSource.getValue()) {
        MirrorSourceType.OFFICIAL_FIRST -> listOf(this, mirroredUrl)
        MirrorSourceType.MIRROR_FIRST -> listOf(mirroredUrl, this)
    }
}

/**
 * Apply the same URL priority to a list of candidate download URLs.
 */
fun Array<String>.mapMCIMMirrorUrls(): List<String> {
    val sources = mapNotNull { it.toMCIMMirrorUrlOrNull() }
    if (sources.isEmpty()) return toList()

    return buildList {
        when (AllSettings.assetDownloadSource.getValue()) {
            MirrorSourceType.OFFICIAL_FIRST -> {
                addAll(this@mapMCIMMirrorUrls)
                addAll(sources)
            }
            MirrorSourceType.MIRROR_FIRST -> {
                addAll(sources)
                addAll(this@mapMCIMMirrorUrls)
            }
        }
    }
}
}