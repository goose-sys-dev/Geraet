package com.thequartzite.geraet

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GltfTest {
    /** A two-bone skinned box with a textured material and a "Bend" animation (made by tests/make_glb.py). */
    private val arm = B64.decode("Z2xURgIAAAAcEQAAkAgAAEpTT057ImFzc2V0IjogeyJ2ZXJzaW9uIjogIjIuMCJ9LCAic2NlbmUiOiAwLCAic2NlbmVzIjogW3sibm9kZXMiOiBbMF19XSwgImltYWdlcyI6IFt7ImJ1ZmZlclZpZXciOiA0LCAibWltZVR5cGUiOiAiaW1hZ2UvcG5nIn1dLCAidGV4dHVyZXMiOiBbeyJzb3VyY2UiOiAwfV0sICJtYXRlcmlhbHMiOiBbeyJwYnJNZXRhbGxpY1JvdWdobmVzcyI6IHsiYmFzZUNvbG9yVGV4dHVyZSI6IHsiaW5kZXgiOiAwfX19XSwgIm5vZGVzIjogW3sibmFtZSI6ICJyb290IiwgImNoaWxkcmVuIjogWzEsIDNdfSwgeyJuYW1lIjogImowIiwgImNoaWxkcmVuIjogWzJdfSwgeyJuYW1lIjogImoxIiwgInRyYW5zbGF0aW9uIjogWzAsIDEsIDBdfSwgeyJuYW1lIjogIm1lc2giLCAibWVzaCI6IDAsICJza2luIjogMH1dLCAic2tpbnMiOiBbeyJqb2ludHMiOiBbMSwgMl0sICJpbnZlcnNlQmluZE1hdHJpY2VzIjogNn1dLCAiYW5pbWF0aW9ucyI6IFt7Im5hbWUiOiAiQmVuZCIsICJzYW1wbGVycyI6IFt7ImlucHV0IjogNywgIm91dHB1dCI6IDgsICJpbnRlcnBvbGF0aW9uIjogIkxJTkVBUiJ9XSwgImNoYW5uZWxzIjogW3sic2FtcGxlciI6IDAsICJ0YXJnZXQiOiB7Im5vZGUiOiAyLCAicGF0aCI6ICJyb3RhdGlvbiJ9fV19XSwgIm1lc2hlcyI6IFt7InByaW1pdGl2ZXMiOiBbeyJhdHRyaWJ1dGVzIjogeyJQT1NJVElPTiI6IDAsICJOT1JNQUwiOiAxLCAiVEVYQ09PUkRfMCI6IDIsICJKT0lOVFNfMCI6IDQsICJXRUlHSFRTXzAiOiA1fSwgImluZGljZXMiOiAzLCAibWF0ZXJpYWwiOiAwfV19XSwgImJ1ZmZlclZpZXdzIjogW3siYnVmZmVyIjogMCwgImJ5dGVPZmZzZXQiOiAwLCAiYnl0ZUxlbmd0aCI6IDM4NCwgInRhcmdldCI6IDM0OTYyfSwgeyJidWZmZXIiOiAwLCAiYnl0ZU9mZnNldCI6IDM4NCwgImJ5dGVMZW5ndGgiOiAzODQsICJ0YXJnZXQiOiAzNDk2Mn0sIHsiYnVmZmVyIjogMCwgImJ5dGVPZmZzZXQiOiA3NjgsICJieXRlTGVuZ3RoIjogMjU2LCAidGFyZ2V0IjogMzQ5NjJ9LCB7ImJ1ZmZlciI6IDAsICJieXRlT2Zmc2V0IjogMTAyNCwgImJ5dGVMZW5ndGgiOiA5NiwgInRhcmdldCI6IDM0OTYzfSwgeyJidWZmZXIiOiAwLCAiYnl0ZU9mZnNldCI6IDExMjAsICJieXRlTGVuZ3RoIjogMjEyfSwgeyJidWZmZXIiOiAwLCAiYnl0ZU9mZnNldCI6IDEzMzIsICJieXRlTGVuZ3RoIjogMTI4LCAidGFyZ2V0IjogMzQ5NjJ9LCB7ImJ1ZmZlciI6IDAsICJieXRlT2Zmc2V0IjogMTQ2MCwgImJ5dGVMZW5ndGgiOiA1MTIsICJ0YXJnZXQiOiAzNDk2Mn0sIHsiYnVmZmVyIjogMCwgImJ5dGVPZmZzZXQiOiAxOTcyLCAiYnl0ZUxlbmd0aCI6IDEyOH0sIHsiYnVmZmVyIjogMCwgImJ5dGVPZmZzZXQiOiAyMTAwLCAiYnl0ZUxlbmd0aCI6IDEyfSwgeyJidWZmZXIiOiAwLCAiYnl0ZU9mZnNldCI6IDIxMTIsICJieXRlTGVuZ3RoIjogNDh9XSwgImFjY2Vzc29ycyI6IFt7ImJ1ZmZlclZpZXciOiAwLCAiY29tcG9uZW50VHlwZSI6IDUxMjYsICJjb3VudCI6IDMyLCAidHlwZSI6ICJWRUMzIiwgIm1pbiI6IFstMC4yLCAwLCAtMC4yXSwgIm1heCI6IFswLjIsIDIsIDAuMl19LCB7ImJ1ZmZlclZpZXciOiAxLCAiY29tcG9uZW50VHlwZSI6IDUxMjYsICJjb3VudCI6IDMyLCAidHlwZSI6ICJWRUMzIn0sIHsiYnVmZmVyVmlldyI6IDIsICJjb21wb25lbnRUeXBlIjogNTEyNiwgImNvdW50IjogMzIsICJ0eXBlIjogIlZFQzIifSwgeyJidWZmZXJWaWV3IjogMywgImNvbXBvbmVudFR5cGUiOiA1MTIzLCAiY291bnQiOiA0OCwgInR5cGUiOiAiU0NBTEFSIn0sIHsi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AAEAAAABAAAAAQAAAAEAAAABAAAAAQAAAAEAAAABAAAAAQAAAAEAAAABAAAAAQAAAAEAAAABAAAAAQAAAAEAAAABAAAAAQAAAAEAAAABAAAAAIA/AAAAAAAAAAAAAAAAAACAPwAAAAAAAAAAAAAAAAAAAD8AAAA/AAAAAAAAAAAAAAA/AAAAPwAAAAAAAAAAAAAAPwAAAD8AAAAAAAAAAAAAAD8AAAA/AAAAAAAAAAAAAAAAAACAPwAAAAAAAAAAAAAAAAAAgD8AAAAAAAAAAAAAgD8AAAAAAAAAAAAAAAAAAIA/AAAAAAAAAAAAAAAAAAAAPwAAAD8AAAAAAAAAAAAAAD8AAAA/AAAAAAAAAAAAAAA/AAAAPwAAAAAAAAAAAAAAPwAAAD8AAAAAAAAAAAAAAAAAAIA/AAAAAAAAAAAAAAAAAACAPwAAAAAAAAAAAACAPwAAAAAAAAAAAAAAAAAAgD8AAAAAAAAAAAAAAAAAAAA/AAAAPwAAAAAAAAAAAAAAPwAAAD8AAAAAAAAAAAAAAD8AAAA/AAAAAAAAAAAAAAA/AAAAPwAAAAAAAAAAAAAAAAAAgD8AAAAAAAAAAAAAAAAAAIA/AAAAAAAAAAAAAIA/AAAAAAAAAAAAAAAAAACAPwAAAAAAAAAAAAAAAAAAAD8AAAA/AAAAAAAAAAAAAAA/AAAAPwAAAAAAAAAAAAAAPwAAAD8AAAAAAAAAAAAAAD8AAAA/AAAAAAAAAAAAAAAAAACAPwAAAAAAAAAAAAAAAAAAgD8AAAAAAAAAAAAAgD8AAAAAAAAAAAAAAAAAAAAAAACAPwAAAAAAAAAAAAAAAAAAAAAAAIA/AAAAAAAAAAAAAAAAAAAAAAAAgD8AAIA/AAAAAAAAAAAAAAAAAAAAAAAAgD8AAAAAAAAAAAAAAAAAAAAAAACAPwAAAAAAAAAAAACAvwAAAAAAAIA/AAAAAAAAgD8AAABAAAAAAAAAAAAAAAAAAACAP2mMED8AAAAAAAAAADJJUz8AAAAAAAAAAAAAAAAAAIA/")

    @Test fun parsesSkinnedModel() {
        val m = GltfModel.parse(arm)
        assertEquals(1, m.prims.size)
        assertEquals(16, m.triangles)
        assertEquals(listOf("Bend"), m.clips.map { it.name })
        assertEquals(2f, m.clips[0].length, 1e-6f)
        assertEquals(1, m.images.size)
        assertEquals(0f, m.boundsMin[1], 1e-5f); assertEquals(2f, m.boundsMax[1], 1e-5f)
    }

    @Test fun skinningBendsUpperHalf() {
        val m = GltfModel.parse(arm)
        val rest = m.frame(-1, 0f)[0].first
        val bent = m.frame(0, 1f)[0].first
        // the top vertices (y = 2 at rest) swing towards +z when joint 2 rotates 1.2 rad around x
        var top = -1
        for (i in 0 until rest.size / 3) if (abs(rest[i * 3 + 1] - 2f) < 1e-4f) { top = i; break }
        assertTrue(top >= 0)
        assertTrue("moved: z=", bent[top * 3 + 2] > 0.7f)
        // the bottom stays put
        for (i in 0 until rest.size / 3) if (abs(rest[i * 3 + 1]) < 1e-4f) assertEquals(rest[i * 3 + 2], bent[i * 3 + 2], 1e-4f)
    }

    @Test fun notAModel() {
        try { GltfModel.parse("hello".encodeToByteArray()); error("should fail") } catch (e: ApiError) { assertTrue(e.message!!.contains("glTF")) }
    }

    @Test fun meshyCosts() {
        assertEquals(30, Meshy.cost(Meshy.Kind.IMAGE))
        assertEquals(20, Meshy.cost(Meshy.Kind.TEXT, texture = false))
        assertEquals(35 + 5 + 10, Meshy.cost(Meshy.Kind.TEXT, texRes = "8k", geoRes = "2k", lowPoly = true))
        assertEquals(20, Meshy.cost(Meshy.Kind.TEXT, model = "meshy-t3-preview"))
        assertEquals(15, Meshy.cost(Meshy.Kind.RETEXTURE, texRes = "8k"))
        assertEquals(9, Meshy.cost(Meshy.Kind.ANIMATE, actions = 3))
        assertEquals(3, Meshy.cost(Meshy.Kind.MOTION, motionMode = "swift"))
    }

    @Test fun meshyFiles() {
        val t = buildJsonObject {
            put("model_urls", buildJsonObject { put("glb", "https://x/a.glb"); put("fbx", "https://x/a.fbx"); put("pre_remeshed_glb", "https://x/p.glb") })
            put("texture_urls", buildJsonArray { add(buildJsonObject { put("base_color", "https://x/t.png") }) })
            put("thumbnail_url", "https://x/th.png")
        }
        assertEquals(setOf("model.glb", "model.fbx", "texture_0_base_color.png", "thumbnail.png"), Meshy.files(Meshy.Kind.IMAGE, t).keys)
        val rig = buildJsonObject {
            put("result", buildJsonObject {
                put("rigged_character_glb_url", "https://x/r.glb")
                put("basic_animations", buildJsonObject { put("walking_glb_url", "https://x/w.glb"); put("running_fbx_url", "https://x/r.fbx") })
            })
        }
        assertEquals(setOf("model.glb", "walking.glb", "running.fbx"), Meshy.files(Meshy.Kind.RIG, rig).keys)
        assertEquals("Retexture failed", Meshy.taskError(JsonObject(mapOf("task_error" to buildJsonObject { put("message", "Retexture failed") }))))
        assertEquals(JsonPrimitive("x").content, "x")
    }
}
