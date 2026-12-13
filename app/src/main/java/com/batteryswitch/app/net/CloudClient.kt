package com.batteryswitch.app.net

import com.batteryswitch.app.model.CloudDevice
import com.batteryswitch.app.model.HistoryDay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * 云端后端（Cloudflare）API：https://bat.250886.xyz
 * 账号 JWT Bearer 鉴权。云端是可选增强，本地蓝牙/局域网模式不依赖它。
 */
object CloudClient {

    const val BASE = "https://bat.250886.xyz"

    class CloudException(message: String, val httpCode: Int = 0) : RuntimeException(message)

    suspend fun register(email: String, password: String): String {
        val body = JSONObject().put("email", email).put("password", password)
        val resp = request("POST", "/api/auth/register", body.toString(), null)
        return JSONObject(resp).optString("token", "")
            .ifBlank { throw CloudException("注册成功但服务器没返回登录凭证，请直接登录。") }
    }

    suspend fun login(email: String, password: String): String {
        val body = JSONObject().put("email", email).put("password", password)
        val resp = request("POST", "/api/auth/login", body.toString(), null)
        return JSONObject(resp).optString("token", "")
            .ifBlank { throw CloudException("登录失败：服务器没返回登录凭证。") }
    }

    suspend fun devices(token: String): List<CloudDevice> {
        val resp = request("GET", "/api/devices", null, token)
        val arr = parseArray(resp, "devices")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            CloudDevice(
                id = o.optString("id", o.optString("device_id", "")),
                name = o.optString("name", "电池切换板"),
                online = o.optBoolean("online", false),
                lastSeen = o.optString("last_seen", ""),
                summary = summaryText(o.opt("summary"))
            )
        }.filter { it.id.isNotBlank() }
    }

    suspend fun claim(token: String, deviceId: String, deviceSecret: String, name: String) {
        val body = JSONObject()
            .put("device_id", deviceId)
            .put("device_secret", deviceSecret)
            .put("name", name)
        request("POST", "/api/devices/claim", body.toString(), token)
    }

    /** 返回原始 JSON（完整状态 + last_seen + online），由调用方解析 */
    suspend fun deviceState(token: String, id: String): String =
        request("GET", "/api/devices/${enc(id)}/state", null, token)

    suspend fun history(token: String, id: String, days: Int = 30): List<HistoryDay> {
        val resp = request("GET", "/api/devices/${enc(id)}/history?days=$days", null, token)
        val arr = parseArray(resp, "history")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            HistoryDay(
                date = o.optString("date", ""),
                solarWh = o.optDouble("solar_wh", 0.0),
                loadWh = o.optDouble("load_wh", 0.0),
                adapterWh = o.optDouble("adapter_wh", 0.0),
                batteryWh = o.optDouble("battery_wh", 0.0)
            )
        }
    }

    suspend fun postSettings(token: String, id: String, settingsJson: String) {
        request("POST", "/api/devices/${enc(id)}/settings", settingsJson, token)
    }

    suspend fun postCmd(token: String, id: String, cmdJson: String) {
        request("POST", "/api/devices/${enc(id)}/cmd", cmdJson, token)
    }

    suspend fun deleteDevice(token: String, id: String) {
        request("DELETE", "/api/devices/${enc(id)}", null, token)
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun parseArray(resp: String, key: String): JSONArray {
        val trimmed = resp.trim()
        return if (trimmed.startsWith("[")) JSONArray(trimmed)
        else JSONObject(trimmed).optJSONArray(key) ?: JSONArray()
    }

    private fun summaryText(summary: Any?): String = when (summary) {
        null, JSONObject.NULL -> ""
        is String -> summary
        is JSONObject -> {
            val parts = mutableListOf<String>()
            if (summary.has("mode")) parts += summary.optString("mode")
            if (summary.has("solar_today_wh")) {
                parts += "今日发电 ${summary.optDouble("solar_today_wh").toInt()} Wh"
            }
            if (summary.has("load_today_wh")) {
                parts += "用电 ${summary.optDouble("load_today_wh").toInt()} Wh"
            }
            parts.joinToString(" · ")
        }
        else -> ""
    }

    private suspend fun request(
        method: String,
        path: String,
        jsonBody: String?,
        token: String?
    ): String = withContext(Dispatchers.IO) {
        val conn = URL(BASE + path).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 8000
        conn.readTimeout = 12000
        conn.setRequestProperty("Accept", "application/json")
        if (!token.isNullOrBlank()) {
            conn.setRequestProperty("Authorization", "Bearer $token")
        }
        if (jsonBody != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) {
            val serverMsg = try {
                JSONObject(body).optString("error", "")
                    .ifBlank { JSONObject(body).optString("message", "") }
            } catch (e: Exception) {
                ""
            }
            throw CloudException(
                when {
                    serverMsg.isNotBlank() -> serverMsg
                    code == 401 -> "登录已过期，请重新登录。"
                    code == 404 -> "云端没有这台设备，可能已被解绑。"
                    else -> "云端请求失败（HTTP $code），请检查网络后重试。"
                },
                code
            )
        }
        body
    }
}
