package dev.cadence.clicker.data

import android.content.Context
import android.content.SharedPreferences
import dev.cadence.clicker.model.ClickConfig
import dev.cadence.clicker.model.Preset
import dev.cadence.clicker.model.RunStats
import dev.cadence.clicker.model.RunStatus
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** Process-wide live state shared by the service, the overlay and the activity. */
object LiveState {
    val status = MutableStateFlow<RunStatus>(RunStatus.Off)
    val stats = MutableStateFlow(RunStats())
    val overlayShown = MutableStateFlow(false)
    /** Emits the index of the target that just fired. */
    val fired = MutableSharedFlow<Int>(extraBufferCapacity = 64)
}

/** The current working config, persisted on every change. */
class ConfigRepository private constructor(private val prefs: SharedPreferences) {
    private val _config = MutableStateFlow(load())
    val config: StateFlow<ClickConfig> = _config.asStateFlow()

    fun update(transform: (ClickConfig) -> ClickConfig) {
        _config.update(transform)
        prefs.edit().putString(KEY, json.encodeToString(ClickConfig.serializer(), _config.value)).apply()
    }

    private fun load(): ClickConfig = prefs.getString(KEY, null)?.let {
        runCatching { json.decodeFromString(ClickConfig.serializer(), it) }.getOrNull()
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
        runCatching { json.decodeFromString(serializer, it) }.getOrNull()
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
