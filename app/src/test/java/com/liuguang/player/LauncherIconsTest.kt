package com.liuguang.player.ui.settings

import android.content.pm.PackageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherIconsTest {
    @Test
    fun catalogUsesPermanentAliasIdsAndDistinctPreviews() {
        assertEquals((0..41).map { it.toString().padStart(2, '0') }, launcherIcons.map { it.id })
        assertEquals(42, launcherIcons.map { it.preview }.distinct().size)
    }

    @Test
    fun eachSwitchAndRestoreKeepsALauncherAndLeavesExactlyOne() {
        val startingStates = launcherIcons.map { setOf(it) } + listOf(launcherIcons.take(3).toSet())
        for (start in startingStates) for (target in launcherIcons) {
            val active = start.toMutableSet()
            val changes = iconChanges(start, target)
            if (start == setOf(target)) assertTrue(changes.isEmpty())
            for ((icon, state) in changes) {
                when (state) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> active.add(icon)
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> active.remove(icon)
                    else -> error("Invalid launcher state")
                }
                assertTrue(active.isNotEmpty())
            }
            assertEquals(setOf(target), active)
        }
    }
}
