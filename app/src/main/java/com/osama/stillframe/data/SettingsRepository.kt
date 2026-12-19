package com.osama.stillframe.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.osama.stillframe.editor.Format
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.prefs by preferencesDataStore("settings")
enum class Scheme { SYSTEM, DARK, LIGHT }
data class Settings(val scheme: Scheme=Scheme.DARK, val format: Format=Format.JPEG, val quality: Int=90)

class SettingsRepository(private val context: Context) {
    private val scheme=stringPreferencesKey("scheme")
    private val format=stringPreferencesKey("format")
    private val quality=intPreferencesKey("quality")
    val settings=context.prefs.data.catch { if(it is IOException) emit(emptyPreferences()) else throw it }
        .map { p -> Settings(Scheme.entries.find { it.name==p[scheme] } ?: Scheme.DARK,
            Format.entries.find { it.name==p[format] } ?: Format.JPEG,(p[quality] ?: 90).coerceIn(1,100)) }
    suspend fun set(value: Settings) {
        context.prefs.edit {
            it[scheme]=value.scheme.name
            it[format]=value.format.name
            it[quality]=value.quality
        }
    }
}
