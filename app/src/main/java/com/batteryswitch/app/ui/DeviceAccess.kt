package com.batteryswitch.app.ui

import com.batteryswitch.app.model.SavedDevice
import com.batteryswitch.app.net.LanClient

/** 局域网访问候选地址：保存的 IP 优先，其次 mDNS 名称 */
fun lanHosts(device: SavedDevice): List<String> {
    val hosts = mutableListOf<String>()
    if (device.ip.isNotBlank()) hosts += device.ip
    val name = device.name.trim()
    if (name.isNotBlank() && !name.contains(" ")) hosts += "$name.local"
    return hosts.distinct()
}

/** 依次尝试候选地址读状态，成功返回 (地址, JSON) */
suspend fun lanGetState(device: SavedDevice): Pair<String, String>? {
    for (host in lanHosts(device)) {
        try {
            return host to LanClient.getState(host)
        } catch (e: Exception) {
            // 换下一个地址
        }
    }
    return null
}

suspend fun lanGetSettings(device: SavedDevice): Pair<String, String>? {
    for (host in lanHosts(device)) {
        try {
            return host to LanClient.getSettings(host)
        } catch (e: Exception) {
            // 换下一个地址
        }
    }
    return null
}

suspend fun lanPostSettings(device: SavedDevice, json: String): Boolean {
    for (host in lanHosts(device)) {
        try {
            LanClient.postSettings(host, json)
            return true
        } catch (e: Exception) {
            // 换下一个地址
        }
    }
    return false
}

suspend fun lanPostCmd(device: SavedDevice, json: String): Boolean {
    for (host in lanHosts(device)) {
        try {
            LanClient.postCmd(host, json)
            return true
        } catch (e: Exception) {
            // 换下一个地址
        }
    }
    return false
}
