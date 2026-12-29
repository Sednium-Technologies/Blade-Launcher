/*
 * Zalith Launcher 2
 * Copyright (C) 2025-2026 MovTery <movtery228@qq.com> and contributors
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

package com.sednium.bladelauncher.game.addons.mirror

import com.sednium.bladelauncher.setting.enums.MirrorSourceType
import org.junit.Assert.assertEquals
import org.junit.Test

class NeoForgeCDNUrlTest {
    @Test
    fun testNeoForgeMavenTreeMirrorCandidates() {
        val url = "https://maven.neoforged.net/releases/net/neoforged/installertools/binarypatcher/2.1.2/binarypatcher-2.1.2-fatjar.jar"
        assertEquals(
            listOf(
                "https://bmclapi2.bangbang93.com/maven/net/neoforged/installertools/binarypatcher/2.1.2/binarypatcher-2.1.2-fatjar.jar",
                url
            ),
            url.mapBMCLMirrorUrls(MirrorSourceType.MIRROR_FIRST)
        )
        assertEquals(
            listOf(
                url,
                "https://bmclapi2.bangbang93.com/maven/net/neoforged/installertools/binarypatcher/2.1.2/binarypatcher-2.1.2-fatjar.jar"
            ),
            url.mapBMCLMirrorUrls(MirrorSourceType.OFFICIAL_FIRST)
        )
    }

    @Test
    fun testNeoForgeArtifactMirrorCandidates() {
        val url = "https://maven.neoforged.net/releases/net/neoforged/neoforge/21.4.0/neoforge-21.4.0-installer.jar"
        assertEquals(
            listOf(
                "https://bmclapi2.bangbang93.com/maven/net/neoforged/neoforge/21.4.0/neoforge-21.4.0-installer.jar",
                url
            ),
            url.mapBMCLMirrorUrls(MirrorSourceType.MIRROR_FIRST)
        )
    }
}
