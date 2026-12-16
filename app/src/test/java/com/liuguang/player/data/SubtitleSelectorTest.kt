package com.liuguang.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleSelectorTest {
    @Test
    fun selectsFirstChineseByLanguageCode() {
        val tracks = listOf(
            TrackOption(id = 1, title = "English", language = "eng"),
            TrackOption(id = 2, title = "Simplified", language = "chs"),
            TrackOption(id = 3, title = "Traditional", language = "cht"),
        )
        assertEquals(2, SubtitleSelector.selectDefaultChineseSubtitle(tracks)?.id)
    }

    @Test
    fun matchesChiZhoAndTitleContainingZhong() {
        val tracksChi = listOf(
            TrackOption(id = 1, title = "JP", language = "jpn"),
            TrackOption(id = 2, title = "Sub 2", language = "chi"),
        )
        assertEquals(2, SubtitleSelector.selectDefaultChineseSubtitle(tracksChi)?.id)

        val tracksZho = listOf(
            TrackOption(id = 1, title = "Sub 1", language = "zho"),
        )
        assertEquals(1, SubtitleSelector.selectDefaultChineseSubtitle(tracksZho)?.id)

        val tracksTitle = listOf(
            TrackOption(id = 1, title = "Track 1", language = "und"),
            TrackOption(id = 2, title = "简体中文字幕", language = "und"),
        )
        assertEquals(2, SubtitleSelector.selectDefaultChineseSubtitle(tracksTitle)?.id)
    }

    @Test
    fun returnsNullWhenNoChineseSubtitleExists() {
        val tracks = listOf(
            TrackOption(id = 1, title = "English", language = "eng"),
            TrackOption(id = 2, title = "Japanese", language = "jpn"),
        )
        assertNull(SubtitleSelector.selectDefaultChineseSubtitle(tracks))
    }
}
