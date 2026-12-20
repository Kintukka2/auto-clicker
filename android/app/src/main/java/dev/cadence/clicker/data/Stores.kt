package dev.cadence.clicker.data

import android.content.Context
import android.content.SharedPreferences
import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.Preset
import dev.cadence.clicker.model.RunStats
import dev.cadence.clicker.model.Mode
import dev.cadence.clicker.model.RunStatus
import dev.cadence.clicker.model.SavedClicker
import dev.cadence.clicker.model.SavedSequence
import dev.cadence.clicker.model.StopKind
import dev.cadence.clicker.model.newId
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; explicitNulls = false }

/** Process-wide live state shared by the service, the overlay and the activity. */
object LiveState {
    val status = MutableStateFlow<RunStatus>(RunStatus.Off)
    val stats = MutableStateFlow(RunStats())
    val overlayShown = MutableStateFlow(false)
    /** Emits the index of the target that just fired. */
    val fired = MutableSharedFlow<Int>(extraBufferCapacity = 64)
    /**
     * Ids of steps added to a saved sequence since it was last saved or opened. Shown with an
     * ember border and a NEW tag; cleared on leaving Home, saving, or loading another sequence.
     */
    val newIds = MutableStateFlow<Set<String>>(emptySet())
}

/** Naming rules shared with the Windows app. */
object SequenceNames {
    const val SEQUENCE = "New-Sequence"
    const val CLICKER = "New-Clicker"

    /** `<prefix>N`, one more than the highest N already used (e.g. New-Sequence4, New-Clicker2). */
    fun nextAutoName(names: Collection<String>, prefix: String = SEQUENCE): String {
        val auto = Regex("^" + Regex.escape(prefix) + """(\d+)$""")
        val max = names.mapNotNull { auto.matchEntire(it.trim())?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull() ?: 0
        return "$prefix${max + 1}"
    }

    /** "Name", "Name (2)", "Name (3)"… whichever is free. */
    fun uniqueName(names: Collection<String>, base: String): String {
        val taken = names.toSet()
        val clean = base.trim().ifEmpty { "Untitled" }
        if (clean !in taken) return clean
        val stem = clean.replace(Regex(""" \(\d+\)$"""), "")
        var i = 2
        while ("$stem ($i)" in taken) i++
        return "$stem ($i)"
    }
}

/** The current working config, persisted on every change. */
class ConfigRepository private constructor(private val prefs: SharedPreferences) {
    private val _config = MutableStateFlow(load())
    val config: StateFlow<ClickConfig> = _config.asStateFlow()

    /**
     * Change the config. Edits to the sequence itself (targets, stop rule) mark it as
     * unsaved, unless the transform sets `dirty` on its own (library operations do).
     */
    fun update(transform: (ClickConfig) -> ClickConfig) {
        _config.update { old ->
            val new = transform(old)
            val seqChanged = new.targets != old.targets || new.stopKind != old.stopKind ||
                new.stopCycles != old.stopCycles || new.stopSeconds != old.stopSeconds ||
                new.sequenceName != old.sequenceName
            var out = if (seqChanged && new.dirty == old.dirty && !old.dirty) new.copy(dirty = true) else new
            // Same for the clicker (Single mode's interval, point, stop rule and name).
            val clickerChanged = new.clickerFields() != old.clickerFields()
            if (clickerChanged && new.clickerDirty == old.clickerDirty && !old.clickerDirty) out = out.copy(clickerDirty = true)
            out
        }
        persist()
    }

    /** Replace the config as-is (no automatic unsaved flag). */
    fun replace(config: ClickConfig) {
        _config.value = config
        persist()
    }

    private fun persist() {
        prefs.edit().putString(KEY, json.encodeToString(ClickConfig.serializer(), _config.value)).apply()
    }

    private fun load(): ClickConfig = prefs.getString(KEY, null)?.let {
        runCatching { json.decodeFromString(ClickConfig.serializer(), it).migrated() }.getOrNull()
    } ?: ClickConfig()

    companion object {
        private const val KEY = "config"
        @Volatile private var instance: ConfigRepository? = null
        fun get(context: Context): ConfigRepository = instance ?: synchronized(this) {
            instance ?: ConfigRepository(
                context.applicationContext.getSharedPreferences("cadence", Context.MODE_PRIVATE),
            ).also { instance = it }
        }
    }
}

/** Saved sequences, newest first. */
class SequenceLibrary private constructor(private val prefs: SharedPreferences) {
    private val serializer = ListSerializer(SavedSequence.serializer())
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<SavedSequence>> = _items.asStateFlow()

    val hasBeenInitialised: Boolean get() = prefs.contains(KEY)

    fun upsert(item: SavedSequence) = write(listOf(item) + _items.value.filterNot { it.id == item.id })
    fun addAll(list: List<SavedSequence>) = write(list + _items.value)
    fun remove(id: String) = write(_items.value.filterNot { it.id == id })
    fun restore(item: SavedSequence, index: Int) =
        write(_items.value.toMutableList().also { it.add(index.coerceIn(0, it.size), item) }, sort = false)
    fun find(id: String?) = _items.value.firstOrNull { it.id == id }
    fun markInitialised() = write(_items.value)

    private fun write(list: List<SavedSequence>, sort: Boolean = true) {
        val out = if (sort) list.sortedByDescending { it.updatedAt } else list
        _items.value = out
        prefs.edit().putString(KEY, json.encodeToString(serializer, out)).apply()
    }

    private fun load(): List<SavedSequence> = prefs.getString(KEY, null)?.let {
        runCatching { json.decodeFromString(serializer, it) }.getOrNull()
    } ?: emptyList()

    companion object {
        private const val KEY = "library"
        @Volatile private var instance: SequenceLibrary? = null
        fun get(context: Context): SequenceLibrary = instance ?: synchronized(this) {
            instance ?: SequenceLibrary(
                context.applicationContext.getSharedPreferences("cadence", Context.MODE_PRIVATE),
            ).also { instance = it }
        }
    }
}

/**
 * Library operations on the current sequence. Nothing here silently overwrites a saved
 * sequence: loading and deleting return what they replaced so the UI can offer Undo.
 */
class Sequences(private val config: ConfigRepository, private val library: SequenceLibrary) {

    private fun names(exceptId: String? = null) = library.items.value.filterNot { it.id == exceptId }.map { it.name }

    /** First run of 1.1: keep whatever was on screen as the first library entry. */
    fun migrateIfNeeded() {
        if (library.hasBeenInitialised) return
        val c = config.config.value
        if (c.targets.isEmpty()) {
            library.markInitialised()
            return
        }
        val saved = toSaved(c, newId(), "New-Sequence1")
        library.upsert(saved)
        config.replace(c.copy(sequenceName = saved.name, savedId = saved.id, dirty = false))
    }

    private fun toSaved(c: ClickConfig, id: String, name: String) =
        SavedSequence(id, name, c.targets, c.stopKind, c.stopCycles, c.stopSeconds, System.currentTimeMillis())

    /** Save in place if linked to a library entry, otherwise create one. */
    fun save(): SavedSequence {
        val c = config.config.value
        val existing = library.find(c.savedId)
        val saved = if (existing != null) {
            toSaved(c, existing.id, c.sequenceName.trim().ifEmpty { existing.name })
        } else {
            toSaved(c, newId(), SequenceNames.uniqueName(names(), c.sequenceName.trim().ifEmpty { SequenceNames.nextAutoName(names()) }))
        }
        library.upsert(saved)
        config.replace(c.copy(sequenceName = saved.name, savedId = saved.id, dirty = false))
        LiveState.newIds.value = emptySet()
        return saved
    }

    fun saveAs(name: String): SavedSequence {
        val c = config.config.value
        val saved = toSaved(c, newId(), SequenceNames.uniqueName(names(), name))
        library.upsert(saved)
        config.replace(c.copy(sequenceName = saved.name, savedId = saved.id, dirty = false))
        LiveState.newIds.value = emptySet()
        return saved
    }

    /** Returns the config that was on screen, for Undo. */
    fun load(id: String): ClickConfig? {
        val s = library.find(id) ?: return null
        val before = config.config.value
        config.replace(
            before.copy(
                mode = dev.cadence.clicker.model.Mode.Sequence,
                targets = s.targets, stopKind = s.stopKind, stopCycles = s.stopCycles, stopSeconds = s.stopSeconds,
                sequenceName = s.name, savedId = s.id, dirty = false,
            ),
        )
        LiveState.newIds.value = emptySet()
        return before
    }

    /** Start an empty sequence with the next auto name. Returns what was on screen, for Undo. */
    fun newSequence(): ClickConfig {
        val before = config.config.value
        val name = SequenceNames.nextAutoName(names() + before.sequenceName)
        config.replace(before.copy(mode = dev.cadence.clicker.model.Mode.Sequence, targets = emptyList(), sequenceName = name, savedId = null, dirty = false))
        LiveState.newIds.value = emptySet()
        return before
    }

    fun duplicate(id: String): SavedSequence? {
        val s = library.find(id) ?: return null
        val copy = s.copy(id = newId(), name = SequenceNames.uniqueName(names(), "${s.name} copy"), updatedAt = System.currentTimeMillis())
        library.upsert(copy)
        return copy
    }

    /** Returns the deleted entry and its position, for Undo. */
    fun delete(id: String): Pair<SavedSequence, Int>? {
        val list = library.items.value
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) return null
        val item = list[index]
        library.remove(id)
        // The open sequence stays on screen, just no longer linked to a saved copy.
        if (config.config.value.savedId == id) config.replace(config.config.value.copy(savedId = null, dirty = true))
        return item to index
    }

    fun undoDelete(item: SavedSequence, index: Int) {
        library.restore(item, index)
        val c = config.config.value
        if (c.savedId == null && c.sequenceName == item.name) config.replace(c.copy(savedId = item.id))
    }

    fun rename(id: String, name: String) {
        val s = library.find(id) ?: return
        val clean = name.trim().ifEmpty { return }
        library.upsert(s.copy(name = clean))
        val c = config.config.value
        if (c.savedId == id) config.replace(c.copy(sequenceName = clean))
    }

    fun undoReplace(previous: ClickConfig) = config.replace(previous)

    companion object {
        @Volatile private var instance: Sequences? = null
        fun get(context: Context): Sequences = instance ?: synchronized(this) {
            instance ?: Sequences(ConfigRepository.get(context), SequenceLibrary.get(context)).also { instance = it }
        }
    }
}

/** Saved clickers (single-target setups), newest first. */
class ClickerLibrary private constructor(private val prefs: SharedPreferences) {
    private val serializer = ListSerializer(SavedClicker.serializer())
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<SavedClicker>> = _items.asStateFlow()

    fun upsert(item: SavedClicker) = write(listOf(item) + _items.value.filterNot { it.id == item.id })
    fun addAll(list: List<SavedClicker>) = write(list + _items.value)
    fun remove(id: String) = write(_items.value.filterNot { it.id == id })
    fun restore(item: SavedClicker, index: Int) =
        write(_items.value.toMutableList().also { it.add(index.coerceIn(0, it.size), item) }, sort = false)
    fun find(id: String?) = _items.value.firstOrNull { it.id == id }

    private fun write(list: List<SavedClicker>, sort: Boolean = true) {
        val out = if (sort) list.sortedByDescending { it.updatedAt } else list
        _items.value = out
        prefs.edit().putString(KEY, json.encodeToString(serializer, out)).apply()
    }

    private fun load(): List<SavedClicker> = prefs.getString(KEY, null)?.let {
        runCatching { json.decodeFromString(serializer, it) }.getOrNull()
    } ?: emptyList()

    companion object {
        private const val KEY = "clickers"
        @Volatile private var instance: ClickerLibrary? = null
        fun get(context: Context): ClickerLibrary = instance ?: synchronized(this) {
            instance ?: ClickerLibrary(
                context.applicationContext.getSharedPreferences("cadence", Context.MODE_PRIVATE),
            ).also { instance = it }
        }
    }
}

/**
 * Library operations on the open clicker. Mirrors [Sequences]: loading and deleting return
 * what they replaced so the UI can offer Undo. Loading a clicker never touches the sequence.
 */
class Clickers(private val config: ConfigRepository, private val library: ClickerLibrary) {

    private fun names(exceptId: String? = null) = library.items.value.filterNot { it.id == exceptId }.map { it.name }

    private fun toSaved(c: ClickConfig, id: String, name: String) = SavedClicker(
        id = id, name = name, intervalMs = c.intervalMs, target = c.singleTarget,
        stopKind = c.singleStopKind ?: StopKind.Never, stopCycles = c.singleStopCycles, stopSeconds = c.singleStopSeconds,
        updatedAt = System.currentTimeMillis(),
    )

    fun save(): SavedClicker {
        val c = config.config.value
        val existing = library.find(c.clickerSavedId)
        val saved = if (existing != null) {
            toSaved(c, existing.id, c.clickerName.trim().ifEmpty { existing.name })
        } else {
            toSaved(c, newId(), SequenceNames.uniqueName(names(), c.clickerName.trim().ifEmpty { SequenceNames.nextAutoName(names(), SequenceNames.CLICKER) }))
        }
        library.upsert(saved)
        config.replace(c.copy(clickerName = saved.name, clickerSavedId = saved.id, clickerDirty = false))
        return saved
    }

    fun saveAs(name: String): SavedClicker {
        val c = config.config.value
        val saved = toSaved(c, newId(), SequenceNames.uniqueName(names(), name))
        library.upsert(saved)
        config.replace(c.copy(clickerName = saved.name, clickerSavedId = saved.id, clickerDirty = false))
        return saved
    }

    /** Returns the config that was on screen, for Undo. */
    fun load(id: String): ClickConfig? {
        val s = library.find(id) ?: return null
        val before = config.config.value
        config.replace(
            before.copy(
                mode = Mode.Single, intervalMs = s.intervalMs, singleTarget = s.target ?: before.singleTarget,
                singleStopKind = s.stopKind, singleStopCycles = s.stopCycles, singleStopSeconds = s.stopSeconds,
                clickerName = s.name, clickerSavedId = s.id, clickerDirty = false,
            ),
        )
        return before
    }

    /** Start a fresh clicker name (settings stay as they are). Returns what was on screen, for Undo. */
    fun newClicker(): ClickConfig {
        val before = config.config.value
        val name = SequenceNames.nextAutoName(names() + before.clickerName, SequenceNames.CLICKER)
        config.replace(before.copy(mode = Mode.Single, clickerName = name, clickerSavedId = null, clickerDirty = false))
        return before
    }

    fun duplicate(id: String): SavedClicker? {
        val s = library.find(id) ?: return null
        val copy = s.copy(id = newId(), name = SequenceNames.uniqueName(names(), "${s.name} copy"), updatedAt = System.currentTimeMillis())
        library.upsert(copy)
        return copy
    }

    fun rename(id: String, name: String) {
        val s = library.find(id) ?: return
        val clean = name.trim().ifEmpty { return }
        library.upsert(s.copy(name = clean))
        val c = config.config.value
        if (c.clickerSavedId == id) config.replace(c.copy(clickerName = clean))
    }

    fun delete(id: String): Pair<SavedClicker, Int>? {
        val list = library.items.value
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) return null
        val item = list[index]
        library.remove(id)
        if (config.config.value.clickerSavedId == id) config.replace(config.config.value.copy(clickerSavedId = null, clickerDirty = true))
        return item to index
    }

    fun undoDelete(item: SavedClicker, index: Int) {
        library.restore(item, index)
        val c = config.config.value
        if (c.clickerSavedId == null && c.clickerName == item.name) config.replace(c.copy(clickerSavedId = item.id))
    }

    fun undoReplace(previous: ClickConfig) = config.replace(previous)

    companion object {
        @Volatile private var instance: Clickers? = null
        fun get(context: Context): Clickers = instance ?: synchronized(this) {
            instance ?: Clickers(ConfigRepository.get(context), ClickerLibrary.get(context)).also { instance = it }
        }
    }
}

/** Moves pre-1.2 presets into the clicker and sequence libraries. Pure, so it can be tested. */
object PresetMigration {
    fun map(
        presets: List<Preset>,
        clickerNames: Collection<String>,
        sequenceNames: Collection<String>,
    ): Pair<List<SavedClicker>, List<SavedSequence>> {
        val cNames = clickerNames.toMutableList()
        val sNames = sequenceNames.toMutableList()
        val clickers = mutableListOf<SavedClicker>()
        val sequences = mutableListOf<SavedSequence>()
        for (p in presets) {
            val c = p.config.migrated()
            if (c.mode == Mode.Sequence && c.targets.isNotEmpty()) {
                val name = SequenceNames.uniqueName(sNames, p.name).also { sNames += it }
                sequences += SavedSequence(newId(), name, c.targets, c.stopKind, c.stopCycles, c.stopSeconds, p.savedAt)
            } else {
                val name = SequenceNames.uniqueName(cNames, p.name).also { cNames += it }
                clickers += SavedClicker(
                    newId(), name, c.intervalMs, c.singleTarget ?: c.targets.firstOrNull(),
                    c.singleStopKind ?: c.stopKind, c.singleStopCycles, c.singleStopSeconds, p.savedAt,
                )
            }
        }
        return clickers to sequences
    }

    /** One-time move on first launch of 1.2. The old JSON is kept under a backup key. */
    fun runIfNeeded(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences("cadence", Context.MODE_PRIVATE)
        if (prefs.getBoolean(DONE, false)) return
        val raw = prefs.getString(OLD_KEY, null)
        val presets = raw?.let { runCatching { json.decodeFromString(ListSerializer(Preset.serializer()), it) }.getOrNull() } ?: emptyList()
        if (presets.isNotEmpty()) {
            val clickers = ClickerLibrary.get(context)
            val seqs = SequenceLibrary.get(context)
            val (c, s) = map(presets, clickers.items.value.map { it.name }, seqs.items.value.map { it.name })
            clickers.addAll(c)
            s.forEach { seqs.upsert(it) }
        }
        prefs.edit().apply {
            if (raw != null) putString(BACKUP_KEY, raw)
            remove(OLD_KEY)
            putBoolean(DONE, true)
        }.apply()
    }

    private const val OLD_KEY = "presets"
    private const val BACKUP_KEY = "presets_backup_v11"
    private const val DONE = "presets_migrated_v12"
}

/** Small app preferences. */
class AppSettings private constructor(private val prefs: SharedPreferences) {
    private val _glow = MutableStateFlow(prefs.getBoolean(KEY_GLOW, true))
    /** Subtle ember glow around the screen edge while a run is active. */
    val screenGlow: StateFlow<Boolean> = _glow.asStateFlow()

    fun setScreenGlow(on: Boolean) {
        _glow.value = on
        prefs.edit().putBoolean(KEY_GLOW, on).apply()
    }

    companion object {
        private const val KEY_GLOW = "screen_glow"
        @Volatile private var instance: AppSettings? = null
        fun get(context: Context): AppSettings = instance ?: synchronized(this) {
            instance ?: AppSettings(
                context.applicationContext.getSharedPreferences("cadence", Context.MODE_PRIVATE),
            ).also { instance = it }
        }
    }
}
