package dev.cadence.clicker.data

import android.content.Context
import android.content.SharedPreferences
import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.Preset
import dev.cadence.clicker.model.RunStats
import dev.cadence.clicker.model.RunStatus
import dev.cadence.clicker.model.SavedSequence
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
    private val auto = Regex("""^New-Sequence(\d+)$""")

    /** `New-SequenceN`, one more than the highest N already used. */
    fun nextAutoName(names: Collection<String>): String {
        val max = names.mapNotNull { auto.matchEntire(it.trim())?.groupValues?.get(1)?.toIntOrNull() }.maxOrNull() ?: 0
        return "New-Sequence${max + 1}"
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
            if (seqChanged && new.dirty == old.dirty && !old.dirty) new.copy(dirty = true) else new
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

    fun undoReplace(previous: ClickConfig) = config.replace(previous)

    companion object {
        @Volatile private var instance: Sequences? = null
        fun get(context: Context): Sequences = instance ?: synchronized(this) {
            instance ?: Sequences(ConfigRepository.get(context), SequenceLibrary.get(context)).also { instance = it }
        }
    }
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

class PresetStore private constructor(private val prefs: SharedPreferences) {
    private val serializer = ListSerializer(Preset.serializer())
    private val _presets = MutableStateFlow(load())
    val presets: StateFlow<List<Preset>> = _presets.asStateFlow()

    fun save(name: String, config: ClickConfig) {
        val clean = name.trim().ifEmpty { "Preset ${_presets.value.size + 1}" }
        write(_presets.value.filterNot { it.name.equals(clean, ignoreCase = true) } + Preset(clean, config))
    }

    fun delete(name: String) = write(_presets.value.filterNot { it.name == name })

    private fun write(list: List<Preset>) {
        val sorted = list.sortedByDescending { it.savedAt }
        _presets.value = sorted
        prefs.edit().putString(KEY, json.encodeToString(serializer, sorted)).apply()
    }

    private fun load(): List<Preset> = prefs.getString(KEY, null)?.let {
        runCatching { json.decodeFromString(serializer, it) }.getOrNull()?.map { p -> p.copy(config = p.config.migrated()) }
    } ?: emptyList()

    companion object {
        private const val KEY = "presets"
        @Volatile private var instance: PresetStore? = null
        fun get(context: Context): PresetStore = instance ?: synchronized(this) {
            instance ?: PresetStore(
                context.applicationContext.getSharedPreferences("cadence", Context.MODE_PRIVATE),
            ).also { instance = it }
        }
    }
}
