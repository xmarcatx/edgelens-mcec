package it.uniroma1.edgelens.data.settings

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import it.uniroma1.edgelens.BuildConfig
import it.uniroma1.edgelens.domain.ProcessingTier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class AppSettings(
    val edgeUrl: String = BuildConfig.DEFAULT_EDGE_URL,
    val cloudUrl: String = BuildConfig.DEFAULT_CLOUD_URL,
    val preferredTier: ProcessingTier = ProcessingTier.AUTO,
    val deadlineMs: Int = 500,
)

private val Context.dataStore by preferencesDataStore(name = "settings")

/** User preferences persisted with Jetpack DataStore and exposed as a Flow. */
class SettingsRepository(private val context: Context) {
    private object Keys {
        val EDGE = stringPreferencesKey("edge_url")
        val CLOUD = stringPreferencesKey("cloud_url")
        val TIER = stringPreferencesKey("tier")
        val DEADLINE = intPreferencesKey("deadline_ms")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            edgeUrl = p[Keys.EDGE] ?: BuildConfig.DEFAULT_EDGE_URL,
            cloudUrl = p[Keys.CLOUD] ?: BuildConfig.DEFAULT_CLOUD_URL,
            preferredTier = p[Keys.TIER]?.let { runCatching { ProcessingTier.valueOf(it) }.getOrNull() } ?: ProcessingTier.AUTO,
            deadlineMs = p[Keys.DEADLINE] ?: 500,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(edgeUrl: String, cloudUrl: String, deadlineMs: Int) {
        context.dataStore.edit {
            it[Keys.EDGE] = normalizeUrl(edgeUrl)
            it[Keys.CLOUD] = normalizeUrl(cloudUrl)
            it[Keys.DEADLINE] = deadlineMs
        }
    }

    suspend fun setTier(tier: ProcessingTier) {
        context.dataStore.edit { it[Keys.TIER] = tier.name }
    }

    companion object {
        /** Retrofit base URLs must end with '/'. */
        fun normalizeUrl(url: String): String {
            val u = url.trim()
            val withScheme = if (u.startsWith("http://") || u.startsWith("https://")) u else "http://$u"
            return if (withScheme.endsWith("/")) withScheme else "$withScheme/"
        }
    }
}
