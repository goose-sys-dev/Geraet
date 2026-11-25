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

    @Test fun comfyGraphWithLoras() {
        val wf = Comfy.workflow("illustrious.safetensors", listOf(Comfy.Lora("a.safetensors", 0.7), Comfy.Lora("b.safetensors", 1.0)),
            "1girl", "bad", 840, 1216, 28, 5.0, "k_euler_ancestral", "native", 42, 2, null, 0.5)
        assertEquals("LoraLoader", wf.obj("101").str("class_type"))
        assertEquals("[\"100\",0]", wf.obj("101").obj("inputs")!!["model"].toString())
        assertEquals("[\"101\",0]", wf.obj("7").obj("inputs")!!["model"].toString())
        assertEquals("euler_ancestral", wf.obj("7").obj("inputs").str("sampler_name"))
        assertEquals("normal", wf.obj("7").obj("inputs").str("scheduler"))
        assertEquals("-2", wf.obj("2").obj("inputs")!!["stop_at_clip_layer"].toString())
        assertEquals("EmptyLatentImage", wf.obj("6").str("class_type"))
        assertEquals("1.0", wf.obj("7").obj("inputs")!!["denoise"].toString())
        val i2i = Comfy.withBaseName(Comfy.workflow("m", emptyList(), "p", "n", 64, 64, 10, 5.0, "k_euler", "karras", 1, 1, "", 0.55), "up.png")
        assertEquals("up.png", i2i.obj("5").obj("inputs").str("image"))
        assertEquals("0.55", i2i.obj("7").obj("inputs")!!["denoise"].toString())
    }

    @Test fun referenceCosts() {
        val opus = NovelAI.Account(3, true, 10000, null, false)
        val free = NovelAI.estimate("nai-diffusion-4-5-full", 832, 1216, 28, 2, opus, null)
        assertEquals(20, Refs.adjust(free, "precise", 2, 0, 2).total)
        assertEquals(4, Refs.adjust(free, "vibe", 2, 2, 2).total)
        assertTrue(Refs.adjust(free, "vibe", 2, 0, 2).free)
        assertTrue(Refs.supportsPrecise("nai-diffusion-4-5-curated") && !Refs.supportsPrecise("nai-diffusion-4-full"))
        assertFalse(Refs.supportsVibe("nai-diffusion-5-full"))
    }

    @Test fun v5PreciseReference() {
        assertTrue(Refs.supportsPrecise("nai-diffusion-5-full") && Refs.supportsPrecise("nai-diffusion-5-curated"))
        assertEquals(97, Refs.V5_BUCKETS.size)
        assertEquals(832 to 1216, Refs.bucket(600, 900))
        assertEquals(1024 to 1024, Refs.bucket(500, 500))
        assertEquals("character_mainoutfit", Refs.caption("character", true, true))
        assertEquals("character", Refs.caption("character", false, true))
        assertEquals("character&style_anyoutfit", Refs.caption("character&style", false, true))
        assertEquals("character&style", Refs.caption("character&style", true, true))
        assertEquals("costume", Refs.caption("costume", false, true))
        assertEquals(null, Refs.caption("costume", false, false))
        assertEquals("character", Refs.caption("character", true, false))
    }
}
