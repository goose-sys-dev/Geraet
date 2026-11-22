package com.thequartzite.geraet

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
    @Test fun fragmentAtEnd() = assertEquals(Triple("sil", 7, 10), tagFragment("1girl, sil", 10))
    @Test fun fragmentWithoutWeights() = assertEquals("silv", tagFragment("silv, smile", 4).first)
    @Test fun fragmentAfterWeight() = assertEquals("cat", tagFragment("1.2::cat", 8).first)

    @Test fun insertAddsComma() {
        val v = insertTag(TextFieldValue("1girl, sil", TextRange(10)), "silver hair")
        assertEquals("1girl, silver hair, ", v.text)
        assertEquals(20, v.selection.start)
    }
    @Test fun insertMidText() =
        assertEquals("silver hair, smile", insertTag(TextFieldValue("silvv, smile", TextRange(4)), "silver hair").text)

    @Test fun costMatchesWebFormula() {
        assertEquals(20, NovelAI.anlasPerImage("nai-diffusion-4-5-full", 832, 1216, 28))
        assertEquals(27, NovelAI.anlasPerImage("nai-diffusion-4-5-full", 832, 1216, 40))
        assertEquals(14, NovelAI.anlasPerImage("nai-diffusion-4-5-full", 832, 1216, 28, 0.7))
    }
    @Test fun opusFreeAndBatches() {
        val opus = NovelAI.Account(3, true, 10000, null, false)
        assertTrue(NovelAI.estimate("nai-diffusion-4-5-full", 832, 1216, 28, 4, opus, null).free)
        val e = NovelAI.estimate("nai-diffusion-4-5-full", 832, 1216, 40, 3, opus, null)
        assertFalse(e.free); assertEquals(81, e.total)
        assertFalse(NovelAI.estimate("nai-diffusion-4-5-full", 832, 1216, 28, 1, opus, 0.7).free)
    }
    @Test fun effectiveCaps() = assertEquals(Triple(1024, 1024, 28), NovelAI.effective(1216, 1216, 40, true))

    @Test fun payloadShape() {
        val pl = NovelAI.imagePayload("nai-diffusion-5-curated", "goose", "bad", 832, 1216, 28, 5.0, 0.0,
            "k_euler_ancestral", "karras", 1234, false, listOf(NovelAI.Character("girl", "")))
        assertEquals("generate", pl.str("action"))
        val params = pl.obj("parameters")
        assertEquals("4", params.str("params_version"))
        assertEquals("girl", params.obj("v4_prompt").obj("caption").arr("char_captions")!![0].str("char_caption"))
    }
}
