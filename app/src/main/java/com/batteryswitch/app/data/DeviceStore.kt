package com.batteryswitch.app.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.batteryswitch.app.model.SavedDevice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray

private val Context.dataStore by preferencesDataStore(name = "devices")

/** 已添加设备列表，本地持久化 */
class DeviceStore(private val context: Context) {

    private val key = stringPreferencesKey("saved_devices")

    val devices: Flow<List<SavedDevice>> = context.dataStore.data.map { prefs ->
        parse(prefs[key])
    }

    suspend fun current(): List<SavedDevice> = parse(context.dataStore.data.first()[key])

    suspend fun save(list: List<SavedDevice>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        context.dataStore.edit { it[key] = arr.toString() }
    }

    suspend fun upsert(device: SavedDevice) {
        val list = current().toMutableList()
        val idx = list.indexOfFirst {
            (device.mac.isNotBlank() && it.mac.equals(device.mac, ignoreCase = true)) ||
                (device.bleName.isNotBlank() && it.bleName == device.bleName)
        }
        if (idx >= 0) list[idx] = device else list += device
        save(list)
    }

    suspend fun remove(device: SavedDevice) {
        save(current().filterNot {
            it.mac.equals(device.mac, ignoreCase = true) && it.bleName == device.bleName
        })
    }

    private fun parse(raw: String?): List<SavedDevice> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { SavedDevice.fromJson(it) }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }
}
