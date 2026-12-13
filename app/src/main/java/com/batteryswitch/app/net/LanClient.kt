package com.batteryswitch.app.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** 设备局域网 HTTP API：GET /api/state、GET/POST /api/settings、POST /api/cmd */
object LanClient {

    suspend fun getState(host: String): String = get(host, "/api/state")

    suspend fun getSettings(host: String): String = get(host, "/api/settings")

    suspend fun postSettings(host: String, json: String): String =
        post(host, "/api/settings", json)

    suspend fun postCmd(host: String, json: String): String = post(host, "/api/cmd", json)

    private suspend fun get(host: String, path: String): String = withContext(Dispatchers.IO) {
        val conn = open(host, path)
        conn.requestMethod = "GET"
        readResponse(conn)
    }

    private suspend fun post(host: String, path: String, json: String): String =
        withContext(Dispatchers.IO) {
            val conn = open(host, path)
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            readResponse(conn)
        }

    private fun open(host: String, path: String): HttpURLConnection {
        val clean = host.trim().removePrefix("http://").removeSuffix("/")
        val conn = URL("http://$clean$path").openConnection() as HttpURLConnection
        conn.connectTimeout = 2500
        conn.readTimeout = 4000
        conn.setRequestProperty("Accept", "application/json")
        return conn
    }

    private fun readResponse(conn: HttpURLConnection): String {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()
        if (code !in 200..299) throw RuntimeException("设备返回错误（HTTP $code）")
        if (body.isBlank()) throw RuntimeException("设备没有返回数据")
        return body
    }
}
