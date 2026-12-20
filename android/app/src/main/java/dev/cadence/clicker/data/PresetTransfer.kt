package dev.cadence.clicker.data

import dev.cadence.clicker.model.SavedClicker
import dev.cadence.clicker.model.SavedSequence
import dev.cadence.clicker.model.StopKind
import dev.cadence.clicker.model.newId
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** The file Cadence writes when you export presets. Windows uses the same envelope. */
@Serializable
data class PresetFile(
    val app: String = "cadence",
    val platform: String = "android",
    val version: Int = 3,
    val clickers: List<SavedClicker> = emptyList(),
    val sequences: List<SavedSequence> = emptyList(),
)

/** What an import found, ready to add to the libraries (new ids, unique names, newest first). */
data class ImportResult(
    val clickers: List<SavedClicker>,
    val sequences: List<SavedSequence>,
    /** Windows sequences: desktop clicks, keys and text can't run on a phone. */
    val skippedWindowsSequences: Int,
    /** Entries that couldn't be read at all. */
    val skippedBroken: Int,
) {
    val imported get() = clickers.size + sequences.size

    fun message(): String {
        val n = imported
        val base = "Imported $n preset${if (n == 1) "" else "s"}."
        val parts = mutableListOf<String>()
        if (skippedWindowsSequences > 0) {
            parts += "Skipped $skippedWindowsSequences Windows sequence${if (skippedWindowsSequences == 1) "" else "s"} that ${if (skippedWindowsSequences == 1) "doesn't" else "don't"} work on a phone."
        }
        if (skippedBroken > 0) parts += "Skipped $skippedBroken that couldn't be read."
        return (listOf(base) + parts).joinToString(" ")
    }
}

/** Pure export/import of the preset libraries, so it can be unit-tested. */
object PresetTransfer {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false; prettyPrint = true }
    private val lenient = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    fun export(clickers: List<SavedClicker>, sequences: List<SavedSequence>): String =
        json.encodeToString(PresetFile.serializer(), PresetFile(clickers = clickers, sequences = sequences))

    /**
     * Reads an Android or Windows export. Windows clickers keep their interval and stop rule
     * (desktop coordinates mean nothing on a phone, so you place the point again); Windows
     * sequences are skipped. Throws [IllegalArgumentException] with a readable message if the
     * file isn't a Cadence export or holds nothing usable.
     */
    fun import(
        text: String,
        existingClickerNames: Collection<String>,
        existingSequenceNames: Collection<String>,
        now: Long = System.currentTimeMillis(),
    ): ImportResult {
        val root = runCatching { lenient.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: throw IllegalArgumentException("That file isn't a Cadence preset export.")
        val clickerArr = root["clickers"] as? JsonArray
        val sequenceArr = root["sequences"] as? JsonArray
        if (clickerArr == null && sequenceArr == null) throw IllegalArgumentException("No presets in that file.")

        val clickerNames = existingClickerNames.toMutableList()
        val sequenceNames = existingSequenceNames.toMutableList()
        val clickers = mutableListOf<SavedClicker>()
        val sequences = mutableListOf<SavedSequence>()
        var windowsSeq = 0
        var broken = 0
        // Keep the file's order, newest-looking first, all just above what's already saved.
        var stamp = now

        clickerArr.orEmpty().forEach { el ->
            val obj = el as? JsonObject ?: run { broken++; return@forEach }
            val parsed = if (obj["clicker"] is JsonObject) fromWindowsClicker(obj) else runCatching { lenient.decodeFromJsonElement<SavedClicker>(obj) }.getOrNull()
            if (parsed == null) { broken++; return@forEach }
            val name = SequenceNames.uniqueName(clickerNames, parsed.name.ifBlank { "Imported clicker" })
            clickerNames += name
            clickers += parsed.copy(id = newId(), name = name, target = parsed.target?.copy(id = newId()), updatedAt = stamp--)
        }
        sequenceArr.orEmpty().forEach { el ->
            val obj = el as? JsonObject ?: run { broken++; return@forEach }
            if (obj.containsKey("steps") && !obj.containsKey("targets")) { windowsSeq++; return@forEach }
            val parsed = runCatching { lenient.decodeFromJsonElement<SavedSequence>(obj) }.getOrNull()
            if (parsed == null || parsed.targets.isEmpty()) { broken++; return@forEach }
            val name = SequenceNames.uniqueName(sequenceNames, parsed.name.ifBlank { "Imported sequence" })
            sequenceNames += name
            sequences += parsed.copy(id = newId(), name = name, targets = parsed.targets.map { it.copy(id = newId()) }, updatedAt = stamp--)
        }
        if (clickers.isEmpty() && sequences.isEmpty() && windowsSeq == 0) throw IllegalArgumentException("No presets in that file.")
        return ImportResult(clickers, sequences, windowsSeq, broken)
    }

    /** Windows clicker: `{ name, clicker: { intervalMs, stop: { kind, n | ms } } }`. */
    private fun fromWindowsClicker(obj: JsonObject): SavedClicker? {
        val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return null
        val c = obj["clicker"]?.jsonObject ?: return null
        val interval = c["intervalMs"]?.jsonPrimitive?.longOrNull ?: return null
        val stop = c["stop"] as? JsonObject
        val kind = stop?.get("kind")?.jsonPrimitive?.contentOrNull
        val n = stop?.get("n")?.jsonPrimitive?.longOrNull
        val ms = stop?.get("ms")?.jsonPrimitive?.longOrNull
        return SavedClicker(
            id = newId(),
            name = name,
            intervalMs = interval.coerceAtLeast(10),
            target = null,
            stopKind = when (kind) {
                "count" -> StopKind.AfterCycles
                "time" -> StopKind.AfterSeconds
                else -> StopKind.Never
            },
            stopCycles = (n ?: 100).toInt().coerceAtLeast(1),
            stopSeconds = ((ms ?: 60_000) / 1000).toInt().coerceAtLeast(1),
        )
    }
}
