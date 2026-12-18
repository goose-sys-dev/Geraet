package com.thequartzite.geraet

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class TagsTest {
    @Test fun insertTidiesCommas() {
        val end = Danbooru.insert(TextFieldValue("1girl, smile", TextRange(12)), listOf("watercolor (medium)"))
        assertEquals("1girl, smile, watercolor (medium)", end.text)
        assertEquals(end.text.length, end.selection.end)
        assertEquals("1girl, artist:wlop, smile", Danbooru.insert(TextFieldValue("1girl, smile", TextRange(7)), listOf("artist:wlop")).text)
        assertEquals("sketch, lineart", Danbooru.insert(TextFieldValue(""), listOf("sketch", "lineart")).text)
    }

    @Test fun counts() {
        assertEquals("2.5k", compactCount(2500)); assertEquals("900", compactCount(900)); assertEquals("1.2M", compactCount(1_200_000))
    }
}
