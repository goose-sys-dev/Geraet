package com.thequartzite.geraet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class OutbreakTest {
    @Test fun townIsConnected() {
        val g = Outbreak.new("marion", 9, 2, 1, Random(1))
        assertEquals(Town.rooms.size, g.roomsWithin("square", 20).size)
    }

    @Test fun randomGamesNeverCrash() {
        repeat(30) { seed ->
            val rnd = Random(seed)
            val g = Outbreak.new(Cast.templates[seed % Cast.templates.size].id, 2 + seed % 8, seed % 4, seed % 3, rnd)
            var n = 0
            while (g.over == null && n < 300) {
                val acts = g.actions()
                assertTrue(acts.isNotEmpty())
                g.play(acts[rnd.nextInt(acts.size)])
                n++
            }
            // save and load round-trips
            val back = Outbreak.fromJson(g.json())
            assertEquals(g.round, back.round)
            assertEquals(g.actors.size, back.actors.size)
            assertEquals(g.player.infection, back.player.infection)
            assertEquals(g.locksOpen, back.locksOpen)
        }
    }

    @Test fun busEscape() {
        val g = Outbreak.new("dev", 1 + 1, 0, 0, Random(3))   // a mechanic, no monsters
        g.player.room = "depot"
        repeat(Outbreak.BUS_LOCKS) {
            val work = g.actions().first { it.kind == "bus" }
            g.play(work)   // mechanic: one turn per lock
        }
        assertEquals(Outbreak.BUS_LOCKS, g.locksOpen)
        val esc = g.actions().first { it.kind == "escape" }
        g.play(esc)
        assertEquals("escaped", g.over)
    }

    @Test fun infectionTurnsYou() {
        val g = Outbreak.new("owen", 2, 1, 0, Random(4))
        val wolf = g.actors.first { it.isMonster }
        wolf.room = g.player.room
        wolf.attack = 50
        var n = 0
        while (g.over == null && n < 200) { g.play(g.actions().first { it.kind == "wait" }); wolf.room = g.player.room; n++ }
        assertEquals("turned", g.over)
        assertTrue(g.log.any { it.contains("stage 1") })
    }

    @Test fun pillsLowerInfection() {
        val g = Outbreak.new("marion", 2, 0, 0, Random(5))
        g.player.infection = 80
        g.play(g.actions().first { it.kind == "use" })
        assertTrue(g.player.infection < 80)
        assertNotNull(g.log.lastOrNull { it.contains("Infection −") })
    }

    @Test fun lockingDoors() {
        val g = Outbreak.new("rosa", 2, 0, 0, Random(6))
        val lock = g.actions().first { it.kind == "lock" } as Outbreak.Action.Lock
        g.play(lock)
        assertTrue(g.isLocked(g.player.room, lock.to))
        assertTrue(g.actions().none { it is Outbreak.Action.Move && it.to == lock.to })
    }
}
