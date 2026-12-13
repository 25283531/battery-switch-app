package com.batteryswitch.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.batteryswitch.app.ble.BleConnection
import com.batteryswitch.app.ble.BleUuids
import com.batteryswitch.app.data.AccountStore
import com.batteryswitch.app.data.DeviceStore
import com.batteryswitch.app.model.DeviceState
import com.batteryswitch.app.model.HistoryDay
import com.batteryswitch.app.model.JsonParse
import com.batteryswitch.app.model.SavedDevice
import com.batteryswitch.app.net.CloudClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    device: SavedDevice,
    store: DeviceStore,
    account: AccountStore,
    ble: BleConnection,
    onBack: () -> Unit,
    onSettings: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<DeviceState?>(null) }
    var source by remember { mutableStateOf("未连接") }
    var lanOk by remember { mutableStateOf(false) }
    var connectingBle by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val bleConnected by ble.connected.collectAsState()
    val bleStateJson by ble.stateJson.collectAsState()
    val token by account.token.collectAsState(initial = null)
    var cloudLastSeen by remember { mutableStateOf("") }
    var cloudOnline by remember { mutableStateOf<Boolean?>(null) }
    var history by remember { mutableStateOf<List<HistoryDay>>(emptyList()) }
    var knownDeviceId by remember { mutableStateOf(device.deviceId) }
    var knownSecret by remember { mutableStateOf("") }
    var claiming by remember { mutableStateOf(false) }

    // 局域网优先：每 3 秒拉一次完整状态
    LaunchedEffect(device) {
        while (true) {
            val result = lanGetState(device)
            if (result != null) {
                try {
                    val parsed = JsonParse.state(result.second)
                    state = parsed
                    source = "局域网"
                    lanOk = true
                    message = null
                    if (parsed.deviceId.isNotBlank()) knownDeviceId = parsed.deviceId
                    if (parsed.deviceSecret.isNotBlank()) knownSecret = parsed.deviceSecret
                } catch (e: Exception) {
                    message = "设备返回的数据看不懂，请确认固件版本。"
                }
            } else {
                lanOk = false
                if (!bleConnected && (token.isNullOrBlank() || knownDeviceId.isBlank())) {
                    source = "未连接"
                    message = "局域网连不上设备（手机和设备要在同一个 WiFi 下）。" +
                        "靠近设备后可以点下面按钮用蓝牙查看；" +
                        "登录云端账号并绑定设备后，不在家里也能远程查看。"
                }
            }
            delay(3000)
        }
    }

    // 云端兜底：局域网不通时每 15 秒拉一次云端状态
    LaunchedEffect(device, token, lanOk) {
        val t = token
        if (t.isNullOrBlank() || knownDeviceId.isBlank()) return@LaunchedEffect
        while (!lanOk) {
            try {
                val raw = CloudClient.deviceState(t, knownDeviceId)
                val root = JSONObject(raw)
                val stateObj = root.optJSONObject("state") ?: root
                state = JsonParse.state(stateObj)
                source = "云端"
                cloudLastSeen = root.optString("last_seen", "")
                cloudOnline = if (root.has("online")) root.optBoolean("online") else null
                message = null
            } catch (e: Exception) {
                if (state == null) {
                    message = "云端也连不上：${e.message ?: "网络错误"}"
                }
            }
            delay(15_000)
        }
    }

    // 云端历史电量（图表）
    LaunchedEffect(device, token) {
        val t = token
        if (!t.isNullOrBlank() && knownDeviceId.isNotBlank()) {
            try {
                history = CloudClient.history(t, knownDeviceId, 30)
            } catch (e: Exception) {
                // 历史拉取失败不打扰主状态显示
            }
        }
    }

    // 蓝牙通知状态（局域网不可用时采用）
    LaunchedEffect(bleStateJson, lanOk) {
        val json = bleStateJson
        if (!lanOk && !json.isNullOrBlank()) {
            try {
                state = JsonParse.state(json)
                source = "蓝牙"
                message = null
            } catch (e: Exception) {
                // 忽略不完整通知
            }
        }
    }

    fun connectBle() {
        if (device.mac.isBlank()) {
            message = "这台设备没有保存蓝牙地址，请重新添加设备。"
            return
        }
        connectingBle = true
        message = null
        scope.launch {
            val ok = ble.connect(device.mac)
            connectingBle = false
            if (ok) {
                source = "蓝牙"
                // 读一次状态和信息，顺手更新保存的 IP
                ble.read(BleUuids.STATE)?.let { json ->
                    try {
                        if (!lanOk) state = JsonParse.state(json)
                    } catch (e: Exception) {
                        // 忽略
                    }
                }
                ble.read(BleUuids.INFO)?.let { json ->
                    try {
                        val info = JsonParse.info(json)
                        if (info.deviceId.isNotBlank()) knownDeviceId = info.deviceId
                        if (info.deviceSecret.isNotBlank()) knownSecret = info.deviceSecret
                        if (info.ip.isNotBlank() && info.ip != device.ip) {
                            store.upsert(device.copy(ip = info.ip, deviceId = knownDeviceId))
                        }
                    } catch (e: Exception) {
                        // 忽略
                    }
                }
            } else {
                message = "蓝牙连接失败，请靠近设备、确认设备通电后重试。"
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        if (result.values.all { it }) connectBle()
        else message = "需要蓝牙权限才能连接设备，请在系统设置里允许后重试。"
    }

    fun claimToCloud() {
        val t = token ?: return
        claiming = true
        scope.launch {
            try {
                CloudClient.claim(
                    t, knownDeviceId, knownSecret,
                    device.name.ifBlank { "battery-switch" }
                )
                store.upsert(device.copy(deviceId = knownDeviceId))
                message = "已绑定到云端账号，不在家里也能远程查看和设置。"
            } catch (e: Exception) {
                message = "绑定失败：${e.message ?: "网络错误"}"
            } finally {
                claiming = false
            }
        }
    }

    Scaffold(
        containerColor = WarmBackground,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            device.name.ifBlank { "电池切换板" },
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "数据来源：$source",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "设置")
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
                    color = if (it.startsWith("已绑定")) WarmPrimary else DangerRed
                )
            }

            if (source == "云端") {
                SectionCard(title = if (cloudOnline == false) "设备离线" else "云端数据") {
                    Text(
                        buildString {
                            append("数据更新时间：")
                            append(
                                if (cloudLastSeen.isBlank()) "未知"
                                else formatLastSeen(cloudLastSeen)
                            )
                            if (cloudOnline == false) {
                                append("\n设备已有一段时间没上报了，下面是最后一次的数据。" +
                                    "请检查设备是否通电、家里网络是否正常。")
                            }
                        },
                        color = if (cloudOnline == false) DangerRed else Color.Gray
                    )
                }
            }

            val s = state
            if (s == null) {
                SectionCard(title = "正在获取状态…") {
                    Text(
                        "如果一直没数据：确认设备通电、手机和设备在同一个 WiFi；" +
                            "或者靠近设备用蓝牙连接。",
                        color = Color.Gray
                    )
                }
            } else {
                // 总览
                SectionCard(title = "当前状态：${modeText(s.mode)}") {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        StatItem("充电电流", fmtA(s.chargeA), Modifier.weight(1f))
                        StatItem("放电电流", fmtA(s.dischargeA), Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        StatItem("负载母线", fmtV(s.loadV), Modifier.weight(1f))
                        StatItem("充电母线", fmtV(s.chargeV), Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        StatItem("今日发电", fmtWh(s.solarTodayWh), Modifier.weight(1f))
                        StatItem("今日用电", fmtWh(s.loadTodayWh), Modifier.weight(1f))
                    }
                }

                // 电池组
                SectionCard(title = "电池组") {
                    if (s.bat.isEmpty()) {
                        Text("没有电池数据", color = Color.Gray)
                    }
                    s.bat.forEachIndexed { index, voltage ->
                        val pack = index + 1
                        PackRow(
                            pack = pack,
                            voltage = voltage,
                            charging = s.charging == pack,
                            supplying = s.highest == pack,
                            scrap = s.scrap.getOrElse(index) { false },
                            strikes = s.strikes.getOrElse(index) { 0 }
                        )
                        if (index < s.bat.lastIndex) Spacer(Modifier.height(12.dp))
                    }
                }

                // 适配器
                SectionCard(title = "适配器（市电备份）") {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        StatItem("适配器电压", fmtV(s.adapterV), Modifier.weight(1f))
                        StatItem(
                            "状态",
                            when (s.adapterOn) {
                                true -> "已接入供电"
                                false -> "未接入"
                                null -> "--"
                            },
                            Modifier.weight(1f)
                        )
                    }
                }

                // 电量统计（局域网完整版）
                if (s.energy.isNotEmpty()) {
                    SectionCard(title = "电量统计") {
                        s.energy.forEach { period ->
                            Text(
                                period.label,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(modifier = Modifier.fillMaxWidth()) {
                                StatItem("太阳能发电", fmtWh(period.solarWh), Modifier.weight(1f))
                                StatItem("用电", fmtWh(period.loadWh), Modifier.weight(1f))
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(modifier = Modifier.fillMaxWidth()) {
                                StatItem("适配器供电", fmtWh(period.adapterWh), Modifier.weight(1f))
                                StatItem(
                                    "太阳能占比",
                                    fmtPercent(period.solarRatio),
                                    Modifier.weight(1f)
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                        }
                        Text(
                            "太阳能占比 = 太阳能发电 ÷（太阳能发电 + 适配器供电）。" +
                                "蓝牙连接时只有今日数据，连上局域网可看周/月/年统计。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray
                        )
                    }
                }
            }

            // 云端历史图表
            if (history.isNotEmpty()) {
                SectionCard(title = "历史电量（云端）") {
                    HistoryChart(history)
                }
            }

            // 绑定云端
            if (!token.isNullOrBlank() && device.deviceId.isBlank() &&
                knownDeviceId.isNotBlank() && knownSecret.isNotBlank()
            ) {
                Button(
                    onClick = { claimToCloud() },
                    enabled = !claiming,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = WarmPrimary)
                ) {
                    Text(
                        if (claiming) "绑定中…" else "绑定到云端账号（远程查看）",
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            if (!bleConnected) {
                Button(
                    onClick = {
                        if (hasBlePermissions(context)) connectBle()
                        else permissionLauncher.launch(blePermissions())
                    },
                    enabled = !connectingBle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = WarmAccent)
                ) {
                    Icon(Icons.Filled.Bluetooth, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text(if (connectingBle) "蓝牙连接中…" else "用蓝牙连接（靠近设备时）")
                }
            } else {
                Text("蓝牙已连接", color = WarmPrimary, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StatItem(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun PackRow(
    pack: Int,
    voltage: Double,
    charging: Boolean,
    supplying: Boolean,
    scrap: Boolean,
    strikes: Int
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "第 $pack 组",
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (charging) Badge("充电中", WarmAccent)
            if (supplying) Badge("供电中", WarmPrimary)
            if (scrap) Badge("待报废", DangerRed)
            Spacer(Modifier.size(8.dp))
            Text(fmtV(voltage), fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(4.dp))
        // 9.0V（空）~12.6V（满）映射到进度条
        val fraction = ((voltage - 9.0) / (12.6 - 9.0)).coerceIn(0.0, 1.0).toFloat()
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp)),
            color = when {
                scrap -> DangerRed
                voltage < 10.0 -> WarmAccent
                else -> WarmPrimary
            },
            trackColor = Color(0xFFE8E0D4)
        )
        if (scrap || strikes > 0) {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = null,
                    tint = DangerRed,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    if (scrap) "这组电池多次异常，已标记待报废并停止充电，请检查或更换。"
                    else "这组电池已出现 $strikes 次异常（满 3 次标记待报废）。",
                    color = DangerRed,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .padding(end = 6.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(color)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(text, color = Color.White, style = MaterialTheme.typography.labelSmall)
    }
}
