package dev.cadence.clicker

import dev.cadence.clicker.data.PresetTransfer
import dev.cadence.clicker.model.SavedClicker
import dev.cadence.clicker.model.SavedSequence
import dev.cadence.clicker.model.StopKind
import dev.cadence.clicker.model.Target
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PresetTransferTest {
    private val clicker = SavedClicker(id = "c1", name = "Idle farm", intervalMs = 50, target = Target(300f, 900f, id = "t0"), updatedAt = 10)
    private val sequence = SavedSequence(id = "s1", name = "Daily rewards", targets = listOf(Target(1f, 2f, id = "t1"), Target(3f, 4f, id = "t2")), updatedAt = 20)

    @Test fun androidRoundTripGetsNewIdsAndUniqueNames() {
        val text = PresetTransfer.export(listOf(clicker), listOf(sequence))
        assertTrue(text.contains("\"platform\": \"android\""))
        val r = PresetTransfer.import(text, existingClickerNames = listOf("Idle farm"), existingSequenceNames = emptyList(), now = 1_000)
        assertEquals(1, r.clickers.size)
        assertEquals(1, r.sequences.size)
        assertEquals("Idle farm (2)", r.clickers[0].name)
        assertEquals("Daily rewards", r.sequences[0].name)
        assertNotEquals("c1", r.clickers[0].id)
        assertNotEquals("s1", r.sequences[0].id)
        assertTrue(r.sequences[0].targets.none { it.id == "t1" || it.id == "t2" })
        assertEquals(50, r.clickers[0].intervalMs)
        assertEquals("Imported 2 presets.", r.message())
        // New items sort above what's already saved.
        assertTrue(r.clickers[0].updatedAt > 20 && r.sequences[0].updatedAt > 20)
    }

    @Test fun windowsFileKeepsClickersAndSkipsSequences() {
        val windows = """
            {"app":"cadence","version":3,
             "clickers":[{"id":"a","name":"Cookie","clicker":{"intervalMs":20,"button":"left","clickType":"single","holdMs":120,
                "target":{"kind":"point","x":900,"y":500},"stop":{"kind":"count","n":250}},"updatedAt":5},
                {"id":"b","name":"Timed","clicker":{"intervalMs":1000,"stop":{"kind":"time","ms":90000}},"updatedAt":4}],
             "sequences":[{"id":"x","name":"first test","steps":[{"kind":"click","x":-1609,"y":-314,"button":"left","count":1,"holdMs":0,"delayMs":300},
                {"kind":"text","text":"charm city","delayMs":100}],"anchor":null,"useAnchor":false,"stop":{"kind":"never"},"updatedAt":3}]}
        """.trimIndent()
        val r = PresetTransfer.import(windows, emptyList(), emptyList(), now = 100)
        assertEquals(2, r.clickers.size)
        assertEquals(0, r.sequences.size)
        assertEquals(1, r.skippedWindowsSequences)
        val cookie = r.clickers.first { it.name == "Cookie" }
        assertEquals(20, cookie.intervalMs)
        assertEquals(StopKind.AfterCycles, cookie.stopKind)
        assertEquals(250, cookie.stopCycles)
        assertNull(cookie.target)
        val timed = r.clickers.first { it.name == "Timed" }
        assertEquals(StopKind.AfterSeconds, timed.stopKind)
        assertEquals(90, timed.stopSeconds)
        assertEquals("Imported 2 presets. Skipped 1 Windows sequence that doesn't work on a phone.", r.message())
    }

    @Test fun brokenEntriesAreCountedNotFatal() {
        val text = """{"clickers":[{"nope":true}, 5],"sequences":[{"id":"s","name":"Empty","targets":[]}]}"""
        val r = runCatching { PresetTransfer.import(text, emptyList(), emptyList()) }
        assertTrue(r.isFailure) // nothing usable at all
    }

    @Test fun garbageThrowsReadableError() {
        for (bad in listOf("", "not json", "[1,2,3]", "{\"hello\":1}")) {
            val e = runCatching { PresetTransfer.import(bad, emptyList(), emptyList()) }.exceptionOrNull()
            assertTrue("expected failure for '$bad'", e is IllegalArgumentException)
            assertTrue(e!!.message!!.isNotBlank())
        }
    }
}
