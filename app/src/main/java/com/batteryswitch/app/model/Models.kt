package com.batteryswitch.app.model

import org.json.JSONArray
import org.json.JSONObject

/** 本地保存的设备 */
data class SavedDevice(
    val name: String,
    val mac: String,
    val ip: String,
    val bleName: String,
    val deviceId: String = ""   // 云端设备 ID，绑定后写入；空=未绑定
) {
    fun toJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("mac", mac)
        .put("ip", ip)
        .put("bleName", bleName)
        .put("deviceId", deviceId)

    companion object {
        fun fromJson(o: JSONObject): SavedDevice = SavedDevice(
            name = o.optString("name", "电池切换板"),
            mac = o.optString("mac", ""),
            ip = o.optString("ip", ""),
            bleName = o.optString("bleName", ""),
            deviceId = o.optString("deviceId", "")
        )
    }
}

/** 云端账号下的设备 */
data class CloudDevice(
    val id: String,
    val name: String,
    val online: Boolean,
    val lastSeen: String,
    val summary: String
)

/** 云端历史电量（按天） */
data class HistoryDay(
    val date: String,
    val solarWh: Double,
    val loadWh: Double,
    val adapterWh: Double,
    val batteryWh: Double
)

/** 一段时间的电量统计（局域网完整状态里才有） */
data class EnergyPeriod(
    val label: String,
    val solarWh: Double?,
    val loadWh: Double?,
    val adapterWh: Double?,
    val solarRatio: Double? // 0~100 百分比
)

/** 设备状态：蓝牙紧凑版与局域网完整版共用，缺失字段为 null */
data class DeviceState(
    val bat: List<Double> = emptyList(),
    val adapterV: Double? = null,
    val adapterOn: Boolean? = null,
    val charging: Int = 0,      // 正在充电的组号 1~5，0=没有
    val highest: Int = 0,       // 电压最高的组号 1~5，0=未知
    val chargeA: Double? = null,
    val dischargeA: Double? = null,
    val loadV: Double? = null,
    val chargeV: Double? = null,
    val mode: String = "",
    val solarTodayWh: Double? = null,
    val loadTodayWh: Double? = null,
    val scrap: List<Boolean> = emptyList(),
    val strikes: List<Int> = emptyList(),
    val energy: List<EnergyPeriod> = emptyList(),
    val deviceId: String = "",
    val deviceSecret: String = ""
)

data class DeviceInfo(
    val fw: String = "",
    val mac: String = "",
    val ip: String = "",
    val wifi: Boolean = false,
    val ssid: String = "",
    val name: String = "",
    val deviceId: String = "",
    val deviceSecret: String = ""
)

data class DeviceSettings(
    val adapterOnV: Double = 10.5,
    val adapterOffV: Double = 11.4,
    val fullV: Double = 12.6,
    val chargeMinV: Double = 9.0,
    val dwellMin: Int = 15,
    val deviceName: String = "",
    val mqttHost: String = "",
    val mqttPort: Int = 1883,
    val mqttUser: String = "",
    val mqttEnabled: Boolean = false,
    val passSet: Boolean = false
)

object JsonParse {

    fun state(json: String): DeviceState = state(JSONObject(json))

    fun state(o: JSONObject): DeviceState {
        val bat = o.optJSONArray("bat").toDoubleList()
        val scrapArr = o.optJSONArray("scrap")
        val scrap = if (scrapArr != null) {
            (0 until scrapArr.length()).map { scrapArr.optBoolean(it, false) }
        } else emptyList()

        // 健康信息：局域网版可能带 health 数组 [{strikes, scrap}, ...]
        var strikes: List<Int> = emptyList()
        var scrapFromHealth: List<Boolean> = emptyList()
        val health = o.optJSONArray("health")
        if (health != null && health.length() > 0) {
            strikes = (0 until health.length()).map {
                health.optJSONObject(it)?.optInt("strikes", 0) ?: 0
            }
            scrapFromHealth = (0 until health.length()).map {
                health.optJSONObject(it)?.optBoolean("scrap", false) ?: false
            }
        }

        return DeviceState(
            bat = bat,
            adapterV = o.optDoubleOrNull("adapter_v"),
            adapterOn = if (o.has("adapter_on")) o.optBoolean("adapter_on") else null,
            charging = o.optInt("charging", 0),
            highest = o.optInt("highest", 0),
            chargeA = o.optDoubleOrNull("charge_a"),
            dischargeA = o.optDoubleOrNull("discharge_a"),
            loadV = o.optDoubleOrNull("load_v"),
            chargeV = o.optDoubleOrNull("charge_v"),
            mode = o.optString("mode", ""),
            solarTodayWh = o.optDoubleOrNull("solar_today_wh")
                ?: periodWh(o, "day", "solar"),
            loadTodayWh = o.optDoubleOrNull("load_today_wh")
                ?: periodWh(o, "day", "load"),
            scrap = if (scrap.isNotEmpty()) scrap else scrapFromHealth,
            strikes = strikes,
            energy = energyPeriods(o),
            deviceId = o.optString("device_id", ""),
            deviceSecret = o.optString("device_secret", "")
        )
    }

    fun info(json: String): DeviceInfo {
        val o = JSONObject(json)
        return DeviceInfo(
            fw = o.optString("fw", ""),
            mac = o.optString("mac", ""),
            ip = o.optString("ip", ""),
            wifi = o.optBoolean("wifi", false),
            ssid = o.optString("ssid", ""),
            name = o.optString("name", ""),
            deviceId = o.optString("device_id", ""),
            deviceSecret = o.optString("device_secret", "")
        )
    }

    fun settings(json: String): DeviceSettings {
        val o = JSONObject(json)
        return DeviceSettings(
            adapterOnV = o.optDouble("adapter_on_v", 10.5),
            adapterOffV = o.optDouble("adapter_off_v", 11.4),
            fullV = o.optDouble("full_v", 12.6),
            chargeMinV = o.optDouble("charge_min_v", 9.0),
            dwellMin = o.optInt("dwell_min", 15),
            deviceName = o.optString("device_name", ""),
            mqttHost = o.optString("mqtt_host", ""),
            mqttPort = o.optInt("mqtt_port", 1883),
            mqttUser = o.optString("mqtt_user", ""),
            mqttEnabled = o.optBoolean("mqtt_enabled", false),
            passSet = o.optBoolean("pass_set", false)
        )
    }

    /**
     * 局域网完整状态的电量统计，兼容几种可能的字段形状：
     * energy: {day:{solar_wh,load_wh,adapter_wh,solar_ratio}, week:{...}, month:{...}, year:{...}}
     * 或平铺 solar_week_wh / load_month_wh 等。
     */
    private fun energyPeriods(o: JSONObject): List<EnergyPeriod> {
        val defs = listOf(
            "day" to "今日", "week" to "本周", "month" to "本月", "year" to "今年"
        )
        val energy = o.optJSONObject("energy")
        val result = mutableListOf<EnergyPeriod>()
        for ((key, label) in defs) {
            val p = energy?.optJSONObject(key)
            val solar = p?.optDoubleOrNull("solar_wh") ?: o.optDoubleOrNull("solar_${key}_wh")
                ?: if (key == "day") o.optDoubleOrNull("solar_today_wh") else null
            val load = p?.optDoubleOrNull("load_wh") ?: o.optDoubleOrNull("load_${key}_wh")
                ?: if (key == "day") o.optDoubleOrNull("load_today_wh") else null
            val adapter = p?.optDoubleOrNull("adapter_wh") ?: o.optDoubleOrNull("adapter_${key}_wh")
            var ratio = p?.optDoubleOrNull("solar_ratio") ?: o.optDoubleOrNull("solar_ratio_$key")
            if (ratio != null && ratio <= 1.0) ratio *= 100.0
            if (ratio == null && solar != null && adapter != null && solar + adapter > 0) {
                ratio = solar / (solar + adapter) * 100.0
            }
            if (solar != null || load != null || adapter != null) {
                result += EnergyPeriod(label, solar, load, adapter, ratio)
            }
        }
        return result
    }

    private fun periodWh(o: JSONObject, period: String, kind: String): Double? =
        o.optJSONObject("energy")?.optJSONObject(period)?.optDoubleOrNull("${kind}_wh")
}

fun JSONArray?.toDoubleList(): List<Double> {
    if (this == null) return emptyList()
    return (0 until length()).map { optDouble(it, 0.0) }
}

fun JSONObject.optDoubleOrNull(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    val v = optDouble(key, Double.NaN)
    return if (v.isNaN()) null else v
}
