package com.batteryswitch.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.batteryswitch.app.ble.BleConnection
import com.batteryswitch.app.ble.BleUuids
import com.batteryswitch.app.data.AccountStore
import com.batteryswitch.app.data.DeviceStore
import com.batteryswitch.app.model.DeviceSettings
import com.batteryswitch.app.model.JsonParse
import com.batteryswitch.app.model.SavedDevice
import com.batteryswitch.app.net.CloudClient
import kotlinx.coroutines.launch
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    device: SavedDevice,
    store: DeviceStore,
    account: AccountStore,
    ble: BleConnection,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bleConnected by ble.connected.collectAsState()
    val token by account.token.collectAsState(initial = null)
    val cloudAvailable = !token.isNullOrBlank() && device.deviceId.isNotBlank()

    var loading by remember { mutableStateOf(true) }
    var loaded by remember { mutableStateOf(false) }
    var channel by remember { mutableStateOf("") } // 局域网 / 蓝牙
    var message by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    var adapterOnV by remember { mutableStateOf("") }
    var adapterOffV by remember { mutableStateOf("") }
    var fullV by remember { mutableStateOf("") }
    var chargeMinV by remember { mutableStateOf("") }
    var dwellMin by remember { mutableStateOf("") }
    var deviceName by remember { mutableStateOf("") }
    var mqttEnabled by remember { mutableStateOf(false) }
    var mqttHost by remember { mutableStateOf("") }
    var mqttPort by remember { mutableStateOf("1883") }
    var mqttUser by remember { mutableStateOf("") }
    var mqttPass by remember { mutableStateOf("") }
    var passSet by remember { mutableStateOf(false) }

    var scrap by remember { mutableStateOf<List<Boolean>>(emptyList()) }
    var confirmAction by remember { mutableStateOf<Pair<String, String>?>(null) }
    var warnFullV by remember { mutableStateOf(false) }

    fun applySettings(s: DeviceSettings) {
        adapterOnV = s.adapterOnV.toString()
        adapterOffV = s.adapterOffV.toString()
        fullV = s.fullV.toString()
        chargeMinV = s.chargeMinV.toString()
        dwellMin = s.dwellMin.toString()
        deviceName = s.deviceName
        mqttEnabled = s.mqttEnabled
        mqttHost = s.mqttHost
        mqttPort = s.mqttPort.toString()
        mqttUser = s.mqttUser
        passSet = s.passSet
    }

    suspend fun load() {
        loading = true
        message = null
        // 局域网优先
        val lan = lanGetSettings(device)
        if (lan != null) {
            try {
                applySettings(JsonParse.settings(lan.second))
                channel = "局域网"
                loaded = true
                lanGetState(device)?.let { scrap = JsonParse.state(it.second).scrap }
                loading = false
                return
            } catch (e: Exception) {
                // 落到蓝牙
            }
        }
        if (bleConnected) {
            val json = ble.read(BleUuids.SETTINGS)
            if (!json.isNullOrBlank()) {
                try {
                    applySettings(JsonParse.settings(json))
                    channel = "蓝牙"
                    loaded = true
                    ble.read(BleUuids.STATE)?.let { scrap = JsonParse.state(it).scrap }
                    loading = false
                    return
                } catch (e: Exception) {
                    // 下面统一报错
                }
            }
        }
        loading = false
        if (cloudAvailable) {
            // 云端只能下发设置、读不到当前值：用默认值填表，保存后设备约 20 秒内生效
            applySettings(DeviceSettings(deviceName = device.name))
            channel = "云端"
            loaded = true
            message = "当前通过云端连接，读不到设备现在的设置，下面是默认值。" +
                "改好保存后，设备约 20 秒内生效。"
        } else {
            message = "连不上设备：手机和设备要在同一个 WiFi 下；" +
                "或者靠近设备，点下面按钮用蓝牙连接后再改设置。" +
                "登录云端账号并绑定设备后也能远程改。"
        }
    }

    LaunchedEffect(device) { load() }
    LaunchedEffect(bleConnected) {
        if (bleConnected && !loaded) load()
    }

    fun connectBle() {
        if (device.mac.isBlank()) {
            message = "这台设备没有保存蓝牙地址，请重新添加设备。"
            return
        }
        scope.launch {
            val ok = ble.connect(device.mac)
            if (ok) load()
            else message = "蓝牙连接失败，请靠近设备、确认设备通电后重试。"
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.all { it }) connectBle()
        else message = "需要蓝牙权限才能连接设备，请在系统设置里允许后重试。"
    }

    // 校验
    val adapterOn = adapterOnV.toDoubleOrNull()
    val adapterOff = adapterOffV.toDoubleOrNull()
    val full = fullV.toDoubleOrNull()
    val chargeMin = chargeMinV.toDoubleOrNull()
    val dwell = dwellMin.toIntOrNull()

    val adapterOnError = when {
        adapterOn == null -> "请输入数字"
        adapterOn !in 9.0..12.0 -> "范围 9.0~12.0V"
        else -> null
    }
    val adapterOffError = when {
        adapterOff == null -> "请输入数字"
        adapterOff !in 9.5..12.6 -> "范围 9.5~12.6V"
        adapterOn != null && adapterOff <= adapterOn ->
            "退出电压必须大于接入电压，否则适配器会反复开关"
        else -> null
    }
    val fullError = when {
        full == null -> "请输入数字"
        full !in 11.0..12.8 -> "范围 11.0~12.8V（3 串锂电满电 12.6V）"
        else -> null
    }
    val chargeMinError = when {
        chargeMin == null -> "请输入数字"
        chargeMin !in 8.0..11.0 -> "范围 8.0~11.0V"
        else -> null
    }
    val dwellError = when {
        dwell == null -> "请输入整数"
        dwell !in 1..120 -> "范围 1~120 分钟"
        else -> null
    }
    val hasError = listOf(
        adapterOnError, adapterOffError, fullError, chargeMinError, dwellError
    ).any { it != null }

    suspend fun doSave() {
        saving = true
        message = null
        val json = JSONObject()
            .put("adapter_on_v", adapterOn)
            .put("adapter_off_v", adapterOff)
            .put("full_v", full)
            .put("charge_min_v", chargeMin)
            .put("dwell_min", dwell)
            .put("device_name", deviceName.trim())
            .put("mqtt_enabled", mqttEnabled)
            .put("mqtt_host", mqttHost.trim())
            .put("mqtt_port", mqttPort.toIntOrNull() ?: 1883)
            .put("mqtt_user", mqttUser.trim())
        if (mqttPass.isNotEmpty()) json.put("mqtt_pass", mqttPass)

        var ok = lanPostSettings(device, json.toString())
        var viaCloud = false
        if (!ok && bleConnected) {
            ok = ble.write(BleUuids.SETTINGS, json.toString())
        }
        if (!ok && cloudAvailable) {
            ok = try {
                CloudClient.postSettings(token!!, device.deviceId, json.toString())
                viaCloud = true
                true
            } catch (e: Exception) {
                false
            }
        }
        saving = false
        if (ok) {
            message = if (viaCloud) "设置已发送到云端，设备约 20 秒内生效。"
            else "设置已保存。"
            mqttPass = ""
            // 设备改名后同步本地列表
            val newName = deviceName.trim()
            if (newName.isNotBlank() && newName != device.name) {
                store.upsert(device.copy(name = newName))
            }
            if (!viaCloud) load()
        } else {
            message = "保存失败：设备连不上，请确认在同一 WiFi 下、蓝牙已连接或云端已绑定。"
        }
    }

    fun save() {
        if (hasError) {
            message = "有填写不对的地方，请按红色提示修改。"
            return
        }
        if (full != null && full > 12.6) {
            warnFullV = true
            return
        }
        scope.launch { doSave() }
    }

    fun sendCmd(json: JSONObject, successText: String) {
        scope.launch {
            var ok = lanPostCmd(device, json.toString())
            var viaCloud = false
            if (!ok && bleConnected) ok = ble.write(BleUuids.COMMAND, json.toString())
            if (!ok && cloudAvailable) {
                ok = try {
                    CloudClient.postCmd(token!!, device.deviceId, json.toString())
                    viaCloud = true
                    true
                } catch (e: Exception) {
                    false
                }
            }
            message = when {
                ok && viaCloud -> "指令已发送到云端，设备约 20 秒内执行。"
                ok -> successText
                else -> "发送失败：设备连不上。"
            }
            if (ok && !viaCloud) load()
        }
    }

    Scaffold(
        containerColor = WarmBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("设备设置", fontWeight = FontWeight.Bold)
                        if (channel.isNotEmpty()) {
                            Text(
                                "通过${channel}连接",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.Gray
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = WarmBackground)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            message?.let {
                Text(
                    it,
                    color = if (it.contains("已保存") || it.contains("已发送") ||
                        it.contains("已清除") || it.contains("云端连接")
                    ) WarmPrimary
                    else DangerRed
                )
            }

            if (loading) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = WarmPrimary)
                    Spacer(Modifier.size(12.dp))
                    Text("正在读取设备设置…")
                }
            }

            if (!bleConnected) {
                OutlinedButton(
                    onClick = {
                        if (hasBlePermissions(context)) connectBle()
                        else permissionLauncher.launch(blePermissions())
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Bluetooth, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("用蓝牙连接（靠近设备时）")
                }
            }

            if (loaded) {
                SectionCard(title = "充放电阈值") {
                    LabeledField(
                        "适配器接入电压（最高组低于此值接入市电）",
                        adapterOnV, { adapterOnV = it },
                        isDecimal = true, error = adapterOnError
                    )
                    Spacer(Modifier.height(12.dp))
                    LabeledField(
                        "适配器退出电压（有一组高于此值退出市电）",
                        adapterOffV, { adapterOffV = it },
                        isDecimal = true, error = adapterOffError
                    )
                    Spacer(Modifier.height(12.dp))
                    LabeledField(
                        "充满电压（充到此值换下一组）",
                        fullV, { fullV = it },
                        isDecimal = true, error = fullError
                    )
                    Text(
                        "3 串三元锂满电 12.6V，不要超过。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    LabeledField(
                        "充电禁入电压（低于此值不充，报故障）",
                        chargeMinV, { chargeMinV = it },
                        isDecimal = true, error = chargeMinError
                    )
                    Spacer(Modifier.height(12.dp))
                    LabeledField(
                        "每组最短充电时间（分钟）",
                        dwellMin, { dwellMin = it },
                        isNumber = true, error = dwellError
                    )
                }

                SectionCard(title = "设备名称") {
                    LabeledField(
                        "名称（局域网地址 名称.local）",
                        deviceName, { deviceName = it },
                        hint = "英文或数字，如 battery-switch"
                    )
                }

                SectionCard(title = "Home Assistant / MQTT（可选）") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("启用 MQTT 上报", modifier = Modifier.weight(1f))
                        Switch(checked = mqttEnabled, onCheckedChange = { mqttEnabled = it })
                    }
                    Text(
                        "家里没有 HA 服务器就不用开，App 照常使用。",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray
                    )
                    if (mqttEnabled) {
                        Spacer(Modifier.height(8.dp))
                        LabeledField("MQTT 服务器地址", mqttHost, { mqttHost = it },
                            hint = "如 192.168.1.10")
                        Spacer(Modifier.height(12.dp))
                        LabeledField("MQTT 端口", mqttPort, { mqttPort = it }, isNumber = true)
                        Spacer(Modifier.height(12.dp))
                        LabeledField("MQTT 用户名", mqttUser, { mqttUser = it })
                        Spacer(Modifier.height(12.dp))
                        LabeledField(
                            if (passSet) "MQTT 新密码（留空不改）" else "MQTT 密码",
                            mqttPass, { mqttPass = it },
                            isPassword = true
                        )
                    }
                }

                Button(
                    onClick = { save() },
                    enabled = !saving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = WarmPrimary)
                ) {
                    Text(if (saving) "保存中…" else "保存设置", fontWeight = FontWeight.Bold)
                }

                // 待报废清除
                val scrapPacks = scrap.mapIndexedNotNull { i, v -> if (v) i + 1 else null }
                SectionCard(title = "电池报废标记") {
                    if (scrapPacks.isEmpty()) {
                        Text("目前没有被标记待报废的电池组。", color = Color.Gray)
                    } else {
                        Text(
                            "以下组已被标记待报废并停止充电。更换电池后清除标记，恢复充电：",
                            color = DangerRed
                        )
                        Spacer(Modifier.height(8.dp))
                        scrapPacks.forEach { pack ->
                            OutlinedButton(
                                onClick = {
                                    sendCmd(
                                        JSONObject()
                                            .put("cmd", "clear_scrap")
                                            .put("pack", pack),
                                        "已清除第 $pack 组的待报废标记。"
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("清除第 $pack 组待报废标记")
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        OutlinedButton(
                            onClick = {
                                sendCmd(
                                    JSONObject().put("cmd", "clear_scrap_all"),
                                    "已清除全部待报废标记。"
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("清除全部标记")
                        }
                    }
                }

                SectionCard(title = "设备操作") {
                    OutlinedButton(
                        onClick = {
                            confirmAction = "reboot" to
                                "设备会重启，重启期间负载由电池/适配器硬件自动供电，不会断电。确定重启吗？"
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("重启设备")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            confirmAction = "factory_reset" to
                                "恢复出厂会清除 WiFi、MQTT 和全部设置，需要重新用蓝牙配网。确定吗？"
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("恢复出厂设置", color = DangerRed)
                    }
                }
            }
        }
    }

    if (warnFullV) {
        AlertDialog(
            onDismissRequest = { warnFullV = false },
            title = { Text("充满电压偏高") },
            text = {
                Text(
                    "充满电压 ${full}V 超过 3 串三元锂满电 12.6V，长期这样充电会伤电池，" +
                        "甚至有安全风险。确定要保存吗？"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    warnFullV = false
                    scope.launch { doSave() }
                }) { Text("确定保存", color = DangerRed) }
            },
            dismissButton = {
                TextButton(onClick = { warnFullV = false }) { Text("改回 12.6V 以内") }
            }
        )
    }

    confirmAction?.let { (cmd, text) ->
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            title = { Text(if (cmd == "reboot") "重启设备" else "恢复出厂设置") },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = {
                    confirmAction = null
                    sendCmd(
                        JSONObject().put("cmd", cmd),
                        if (cmd == "reboot") "重启指令已发送。" else "恢复出厂指令已发送，请重新配网。"
                    )
                }) { Text("确定", color = DangerRed) }
            },
            dismissButton = {
                TextButton(onClick = { confirmAction = null }) { Text("取消") }
            }
        )
    }
}
