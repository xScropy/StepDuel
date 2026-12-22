package app.stepduel.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("settings")

data class Settings(val goal: Int, val heightCm: Int, val trackingSinceMs: Long?, val lastSyncMs: Long?,
    /** Achievement ids, kept once earned even if the goal changes later. */
    val unlocked: Set<String>,
)

class SettingsStore(private val context: Context) {
    val settings: Flow<Settings> = context.store.data.map {
        Settings(it[GOAL] ?: 8_000, it[HEIGHT] ?: 170, it[SINCE], it[LAST_SYNC], it[UNLOCKED].orEmpty())
    }

    suspend fun setGoal(steps: Int) { context.store.edit { it[GOAL] = steps } }
    suspend fun setHeight(cm: Int) { context.store.edit { it[HEIGHT] = cm } }
    suspend fun markSynced(nowMs: Long) {
        context.store.edit { if (it[SINCE] == null) it[SINCE] = nowMs; it[LAST_SYNC] = nowMs }
    }

    suspend fun unlock(ids: Set<String>) { context.store.edit { it[UNLOCKED] = it[UNLOCKED].orEmpty() + ids } }

    /** Returns the keys not announced before, and remembers them. */
    suspend fun claimNotices(keys: Set<String>): Set<String> {
        var fresh = emptySet<String>()
        context.store.edit { val seen = it[NOTICES].orEmpty(); fresh = keys - seen; it[NOTICES] = seen + keys }
        return fresh
    }

    /** Who led each challenge at the last background check, as "challengeId=uid". */
    suspend fun swapLeaders(now: Map<String, String>): Map<String, String> {
        var before = emptyMap<String, String>()
        context.store.edit {
            before = it[LEADERS].orEmpty().associate { e -> e.substringBefore('=') to e.substringAfter('=') }
            it[LEADERS] = now.map { (k, v) -> "$k=$v" }.toSet()
        }
        return before
    }

    private companion object {
        val GOAL = intPreferencesKey("goal")
        val HEIGHT = intPreferencesKey("height_cm")
        val SINCE = longPreferencesKey("tracking_since")
        val UNLOCKED = stringSetPreferencesKey("unlocked")
        val NOTICES = stringSetPreferencesKey("notices")
        val LEADERS = stringSetPreferencesKey("leaders")
        val LAST_SYNC = longPreferencesKey("last_sync")
    }
}
