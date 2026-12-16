package com.thequartzite.geraet

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ScenariosTest {
    @Test fun builtInCopyMatchesDesktop() {
        val desktop = File("../../scenarios/builtin.json").readText()
        val mobile = File("src/commonMain/composeResources/files/scenarios.json").readText()
        assertEquals("scenarios/builtin.json and composeResources/files/scenarios.json must be identical", desktop, mobile)
        val list = (JSON.parseToJsonElement(mobile) as JsonArray).map { Scenarios.fromJson(it as JsonObject, "builtin") }
        assertEquals(12, list.size)
        assertTrue(list.all { it.title.isNotBlank() && it.prompt.isNotBlank() })
    }

    @Test fun placeholders() {
        val sc = Scenario("t", memory = "\${2#keeper[Edith]Keeper's name:The keeper}", prompt = "Hi \${keeper}, \${1#x[y]X}")
        val ph = Scenarios.placeholders(sc)
        assertEquals(listOf("x", "keeper"), ph.map { it.key })
        assertEquals("Edith", ph[1].default); assertEquals("Keeper's name", ph[1].title); assertEquals("The keeper", ph[1].description)
        assertEquals("Hi Mo, y", Scenarios.fill(sc.prompt, mapOf("keeper" to "Mo")))
        assertEquals("Hello Bo", Scenarios.fill("%{1#a[x]A}\nHello \${a}", mapOf("a" to "Bo")))
        assertEquals("9 Al", Scenarios.fill("\${1Age} \${2#name}", mapOf("Age" to "9", "name" to "Al")))
    }

    @Test fun actions() {
        assertEquals("> You open the door.", Scenarios.action("do", "open the door"))
        assertEquals("> You draw my sword!", Scenarios.action("do", "I draw my sword!"))
        assertEquals("> You say, \"Hello there.\"", Scenarios.action("say", "hello there"))
        assertEquals("> You ask, \"Who goes there?\"", Scenarios.action("say", "\"who goes there?\""))
        assertEquals("> You yell, \"Run!\"", Scenarios.action("say", "run!"))
        assertEquals("> The ground shakes", Scenarios.action("story", "The ground shakes"))
        assertEquals("", Scenarios.action("do", "   "))
        assertEquals("[ Tags: magic, dragons; Genre: fantasy ]", Scenarios.attg("fantasy", listOf("magic", "dragons")))
    }

    @Test fun novelAiImport() {
        val sc = Scenarios.parseFile("""{"scenarioVersion":3,"title":"Cave","prompt":"You enter.","tags":["text adventure","caves"],
            "context":[{"text":"mem"},{"text":"note"}],"settings":{"prefix":"theme_textadventure"},
            "placeholders":[{"key":"where","defaultValue":"the cave","description":"Where","order":1}]}""", "x")
        assertTrue(sc.adventure)
        assertEquals("mem", sc.memory); assertEquals("note", sc.authorsNote); assertEquals(listOf("caves"), sc.tags)
        assertEquals("the cave", Scenarios.placeholders(sc).single().default)
    }
}
