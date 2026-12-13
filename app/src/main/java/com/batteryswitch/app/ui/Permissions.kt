package com.batteryswitch.app.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat

/** 当前系统版本下蓝牙扫描/连接需要的运行时权限 */
fun blePermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= 31) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }

fun hasBlePermissions(context: Context): Boolean =
    blePermissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

/** 手机当前连接的 WiFi 名称，读不到返回空串（配网表单预填用） */
fun currentSsid(context: Context): String {
    return try {
        val wifi = context.applicationContext
            .getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return ""
        @Suppress("DEPRECATION")
        val ssid = wifi.connectionInfo?.ssid ?: return ""
        val clean = ssid.trim().removeSurrounding("\"")
        if (clean.isBlank() || clean == "<unknown ssid>") "" else clean
    } catch (e: Exception) {
        ""
    }
}
