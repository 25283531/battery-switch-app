package com.batteryswitch.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.batteryswitch.app.ble.BleConnection
import com.batteryswitch.app.data.AccountStore
import com.batteryswitch.app.data.DeviceStore
import com.batteryswitch.app.model.SavedDevice
import com.batteryswitch.app.ui.AccountScreen
import com.batteryswitch.app.ui.AddDeviceScreen
import com.batteryswitch.app.ui.DashboardScreen
import com.batteryswitch.app.ui.DeviceListScreen
import com.batteryswitch.app.ui.SettingsScreen
import com.batteryswitch.app.ui.WarmAccent
import com.batteryswitch.app.ui.WarmBackground
import com.batteryswitch.app.ui.WarmPrimary

private sealed interface Screen {
    data object DeviceList : Screen
    data object AddDevice : Screen
    data object Account : Screen
    data class Dashboard(val device: SavedDevice) : Screen
    data class Settings(val device: SavedDevice) : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            BatterySwitchTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = WarmBackground
                ) {
                    AppRoot()
                }
            }
        }
    }
}

@Composable
private fun BatterySwitchTheme(content: @Composable () -> Unit) {
    val colors = lightColorScheme(
        primary = WarmPrimary,
        secondary = WarmAccent,
        background = WarmBackground,
        surface = WarmBackground
    )
    MaterialTheme(colorScheme = colors, content = content)
}

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    val store = remember { DeviceStore(context.applicationContext) }
    val account = remember { AccountStore(context.applicationContext) }
    val ble = remember { BleConnection(context.applicationContext) }
    var screen by remember { mutableStateOf<Screen>(Screen.DeviceList) }

    BackHandler(enabled = screen !is Screen.DeviceList) {
        screen = when (val s = screen) {
            is Screen.Settings -> Screen.Dashboard(s.device)
            else -> Screen.DeviceList
        }
    }

    when (val s = screen) {
        Screen.DeviceList -> DeviceListScreen(
            store = store,
            account = account,
            onAdd = { screen = Screen.AddDevice },
            onAccount = { screen = Screen.Account },
            onOpen = { screen = Screen.Dashboard(it) }
        )
        Screen.Account -> AccountScreen(
            account = account,
            onBack = { screen = Screen.DeviceList }
        )
        Screen.AddDevice -> AddDeviceScreen(
            store = store,
            account = account,
            ble = ble,
            onBack = { screen = Screen.DeviceList },
            onDone = { screen = Screen.Dashboard(it) }
        )
        is Screen.Dashboard -> DashboardScreen(
            device = s.device,
            store = store,
            account = account,
            ble = ble,
            onBack = { screen = Screen.DeviceList },
            onSettings = { screen = Screen.Settings(s.device) }
        )
        is Screen.Settings -> SettingsScreen(
            device = s.device,
            store = store,
            account = account,
            ble = ble,
            onBack = { screen = Screen.Dashboard(s.device) }
        )
    }
}
