package com.batteryswitch.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import com.batteryswitch.app.ble.BleScanner
import com.batteryswitch.app.ble.BleUuids
import com.batteryswitch.app.ble.FoundDevice
import com.batteryswitch.app.ble.bluetoothAdapter
import com.batteryswitch.app.data.AccountStore
import com.batteryswitch.app.data.DeviceStore
import com.batteryswitch.app.model.JsonParse
import com.batteryswitch.app.model.SavedDevice
import com.batteryswitch.app.net.CloudClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

private enum class AddStep { SCAN, CONNECTING, FORM, PROVISIONING, DONE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddDeviceScreen(
    store: DeviceStore,
    account: AccountStore,
    ble: BleConnection,
    onBack: () -> Unit,
    onDone: (SavedDevice) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scanner = remember { BleScanner(context) }

    var step by remember { mutableStateOf(AddStep.SCAN) }
    var error by remember { mutableStateOf<String?>(null) }
    var scanning by remember { mutableStateOf(false) }
    val found = remember { mutableStateMapOf<String, FoundDevice>() }
    var selected by remember { mutableStateOf<FoundDevice?>(null) }
    var permissionGranted by remember { mutableStateOf(hasBlePermissions(context)) }

    var ssid by remember { mutableStateOf(currentSsid(context)) }
    var wifiPass by remember { mutableStateOf("") }
    var deviceName by remember { mutableStateOf("") }
    var showAdvanced by remember { mutableStateOf(false) }
    var mqttEnabled by remember { mutableStateOf(false) }
    var mqttHost by remember { mutableStateOf("") }
    var mqttPort by remember { mutableStateOf("1883") }
    var mqttUser by remember { mutableStateOf("") }
    var mqttPass by remember { mutableStateOf("") }

    var provisionStatus by remember { mutableStateOf("") }
    var savedDevice by remember { mutableStateOf<SavedDevice?>(null) }
    var cloudDeviceId by remember { mutableStateOf("") }
    var cloudSecret by remember { mutableStateOf("") }
    var claiming by remember { mutableStateOf(false) }
    var claimMessage by remember { mutableStateOf<String?>(null) }
    val token by account.token.collectAsState(initial = null)

    fun startScan() {
        error = null
        val adapter = bluetoothAdapter(context)
        if (adapter == null) {
            error = "这台手机不支持蓝牙，无法配网。"
            return
        }
        if (!adapter.isEnabled) {
            error = "蓝牙没打开，请先打开手机蓝牙再重试。"
            return
        }
        found.clear()
        scanning = scanner.start { device -> found[device.address] = device }
        if (!scanning) error = "蓝牙扫描启动失败，请确认蓝牙已打开并重试。"
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionGranted = result.values.all { it }
        if (permissionGranted) {
            startScan()
        } else {
            error = "需要蓝牙权限才能扫描和连接设备，请在系统设置里允许后重试。"
        }
    }

    LaunchedEffect(Unit) {
        if (permissionGranted) startScan()
        else permissionLauncher.launch(blePermissions())
    }

    // 扫描 30 秒自动停，省电
    LaunchedEffect(scanning) {
        if (scanning) {
            delay(30_000)
            scanner.stop()
            scanning = false
        }
    }

    DisposableEffect(Unit) {
        onDispose { scanner.stop() }
    }

    fun connectTo(device: FoundDevice) {
        scanner.stop()
        scanning = false
        selected = device
        step = AddStep.CONNECTING
        error = null
        scope.launch {
            val ok = ble.connect(device.address)
            if (ok) {
                if (deviceName.isBlank()) deviceName = "battery-switch"
                if (ssid.isBlank()) ssid = currentSsid(context)
                step = AddStep.FORM
            } else {
                step = AddStep.SCAN
                error = "连接 ${device.name} 失败，请靠近设备再试一次。"
                startScan()
            }
        }
    }

    fun submitProvision() {
        val device = selected ?: return
        if (ssid.isBlank()) {
            error = "请填写家里 WiFi 的名称。"
            return
        }
        step = AddStep.PROVISIONING
        error = null
        provisionStatus = "正在把 WiFi 信息发给设备…"
        scope.launch {
            val json = JSONObject()
                .put("ssid", ssid.trim())
                .put("pass", wifiPass)
                .put("device_name", deviceName.trim().ifBlank { "battery-switch" })
            if (mqttEnabled && mqttHost.isNotBlank()) {
                json.put("mqtt_host", mqttHost.trim())
                json.put("mqtt_port", mqttPort.toIntOrNull() ?: 1883)
                json.put("mqtt_user", mqttUser.trim())
                json.put("mqtt_pass", mqttPass)
            }
            val written = ble.write(BleUuids.PROVISION, json.toString())
            if (!written) {
                step = AddStep.FORM
                error = "发送失败，蓝牙连接可能断了，请返回重新连接设备。"
                return@launch
            }
            provisionStatus = "已发送，正在等设备连上 WiFi（最多等 60 秒）…"
            var ip = ""
            var mac = device.address
            val deadline = System.currentTimeMillis() + 60_000
            while (System.currentTimeMillis() < deadline) {
                val infoJson = ble.infoJson.value ?: ble.read(BleUuids.INFO)
                if (!infoJson.isNullOrBlank()) {
                    try {
                        val info = JsonParse.info(infoJson)
                        if (info.mac.isNotBlank()) mac = info.mac
                        if (info.deviceId.isNotBlank()) cloudDeviceId = info.deviceId
                        if (info.deviceSecret.isNotBlank()) cloudSecret = info.deviceSecret
                        if (info.wifi && info.ip.isNotBlank()) {
                            ip = info.ip
                            break
                        }
                    } catch (e: Exception) {
                        // 信息还没准备好，继续等
                    }
                }
                delay(2000)
            }
            val saved = SavedDevice(
                name = deviceName.trim().ifBlank { "battery-switch" },
                mac = mac,
                ip = ip,
                bleName = device.name
            )
            store.upsert(saved)
            savedDevice = saved
            if (ip.isBlank()) {
                provisionStatus = "设备已保存，但还没确认连上 WiFi。" +
                    "请检查 WiFi 名称和密码是否正确；设备连上后，在设备页面点蓝牙连接也能查看状态。"
            } else {
                provisionStatus = "配网成功！设备 IP：$ip"
            }
            step = AddStep.DONE
        }
    }

    Scaffold(
        containerColor = WarmBackground,
        topBar = {
            TopAppBar(
                title = { Text("添加设备", fontWeight = FontWeight.Bold) },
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
            error?.let {
                Text(it, color = DangerRed, style = MaterialTheme.typography.bodyMedium)
            }

            when (step) {
                AddStep.SCAN -> {
                    Text(
                        "请确保电池切换板已通电，手机靠近设备。正在搜索 BatterySwitch 开头的设备…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.Gray
                    )
                    if (scanning) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = WarmPrimary
                            )
                            Spacer(Modifier.size(10.dp))
                            Text("扫描中…")
                        }
                    }
                    val list = found.values.sortedByDescending { it.rssi }
                    if (list.isEmpty() && !scanning) {
                        Text("没有找到设备。检查设备是否通电、蓝牙是否打开，然后重新扫描。",
                            color = Color.Gray)
                    }
                    list.forEach { device ->
                        SectionCard(
                            title = device.name,
                            modifier = Modifier.clickable { connectTo(device) }
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.Bluetooth,
                                    contentDescription = null,
                                    tint = WarmPrimary
                                )
                                Spacer(Modifier.size(8.dp))
                                Text(
                                    "信号 ${device.rssi} dBm · 点这里连接",
                                    color = Color.Gray,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            if (permissionGranted) startScan()
                            else permissionLauncher.launch(blePermissions())
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("重新扫描")
                    }
                }

                AddStep.CONNECTING -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = WarmPrimary)
                        Spacer(Modifier.size(12.dp))
                        Text("正在连接 ${selected?.name ?: "设备"}…")
                    }
                }

                AddStep.FORM -> {
                    Text(
                        "已连接 ${selected?.name}。填家里 WiFi，设备连上后手机就能在局域网里查看和设置；" +
                            "家里没有 Home Assistant 也完全能用。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.Gray
                    )
                    SectionCard(title = "WiFi 配网") {
                        LabeledField(
                            label = "WiFi 名称",
                            value = ssid,
                            onValueChange = { ssid = it },
                            hint = "家里路由器的 WiFi 名"
                        )
                        Spacer(Modifier.height(12.dp))
                        LabeledField(
                            label = "WiFi 密码",
                            value = wifiPass,
                            onValueChange = { wifiPass = it },
                            isPassword = true
                        )
                        Spacer(Modifier.height(12.dp))
                        LabeledField(
                            label = "设备名称",
                            value = deviceName,
                            onValueChange = { deviceName = it },
                            hint = "英文或数字，如 battery-switch"
                        )
                        Text(
                            "设备名称会用作局域网地址（名称.local），建议只用英文、数字和短横线。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    SectionCard(title = "高级 / 可选") {
                        TextButton(onClick = { showAdvanced = !showAdvanced }) {
                            Text(if (showAdvanced) "收起" else "Home Assistant / MQTT 设置（没有可不填）")
                        }
                        if (showAdvanced) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("启用 MQTT 上报", modifier = Modifier.weight(1f))
                                Switch(
                                    checked = mqttEnabled,
                                    onCheckedChange = { mqttEnabled = it }
                                )
                            }
                            if (mqttEnabled) {
                                Spacer(Modifier.height(8.dp))
                                LabeledField("MQTT 服务器地址", mqttHost, { mqttHost = it },
                                    hint = "如 192.168.1.10")
                                Spacer(Modifier.height(12.dp))
                                LabeledField("MQTT 端口", mqttPort, { mqttPort = it },
                                    isNumber = true)
                                Spacer(Modifier.height(12.dp))
                                LabeledField("MQTT 用户名", mqttUser, { mqttUser = it })
                                Spacer(Modifier.height(12.dp))
                                LabeledField("MQTT 密码", mqttPass, { mqttPass = it },
                                    isPassword = true)
                            }
                        }
                    }
                    Button(
                        onClick = { submitProvision() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = WarmPrimary)
                    ) {
                        Text("发送配网信息", fontWeight = FontWeight.Bold)
                    }
                }

                AddStep.PROVISIONING -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(color = WarmPrimary)
                        Spacer(Modifier.size(12.dp))
                        Text(provisionStatus)
                    }
                }

                AddStep.DONE -> {
                    SectionCard(title = "添加完成") {
                        Text(provisionStatus)
                    }
                    claimMessage?.let {
                        Text(
                            it,
                            color = if (it.startsWith("已绑定")) WarmPrimary else DangerRed
                        )
                    }
                    if (!token.isNullOrBlank() && cloudDeviceId.isNotBlank() &&
                        cloudSecret.isNotBlank() &&
                        savedDevice?.deviceId.isNullOrBlank()
                    ) {
                        OutlinedButton(
                            onClick = {
                                claiming = true
                                scope.launch {
                                    try {
                                        CloudClient.claim(
                                            token!!, cloudDeviceId, cloudSecret,
                                            deviceName.trim().ifBlank { "battery-switch" }
                                        )
                                        savedDevice?.let { saved ->
                                            val updated = saved.copy(deviceId = cloudDeviceId)
                                            store.upsert(updated)
                                            savedDevice = updated
                                        }
                                        claimMessage = "已绑定到云端账号，不在家里也能远程查看。"
                                    } catch (e: Exception) {
                                        claimMessage = "绑定失败：${e.message ?: "网络错误"}"
                                    } finally {
                                        claiming = false
                                    }
                                }
                            },
                            enabled = !claiming,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (claiming) "绑定中…" else "绑定到云端账号（远程查看）")
                        }
                    }
                    Button(
                        onClick = { savedDevice?.let(onDone) ?: onBack() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = WarmPrimary)
                    ) {
                        Text("查看设备", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
