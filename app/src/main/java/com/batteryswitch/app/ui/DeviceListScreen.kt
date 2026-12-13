package com.batteryswitch.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.batteryswitch.app.data.AccountStore
import com.batteryswitch.app.data.DeviceStore
import com.batteryswitch.app.model.CloudDevice
import com.batteryswitch.app.model.SavedDevice
import com.batteryswitch.app.net.CloudClient
import kotlinx.coroutines.launch

/** 列表展示项：本地设备与云端设备合并（按 deviceId 去重） */
private data class ListItem(
    val device: SavedDevice,
    val cloud: CloudDevice?,
    val local: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceListScreen(
    store: DeviceStore,
    account: AccountStore,
    onAdd: () -> Unit,
    onAccount: () -> Unit,
    onOpen: (SavedDevice) -> Unit
) {
    val devices by store.devices.collectAsState(initial = emptyList())
    val token by account.token.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var toDelete by remember { mutableStateOf<SavedDevice?>(null) }
    var cloudDevices by remember { mutableStateOf<List<CloudDevice>>(emptyList()) }
    var cloudError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(token) {
        val t = token
        if (t.isNullOrBlank()) {
            cloudDevices = emptyList()
            cloudError = null
        } else {
            try {
                cloudDevices = CloudClient.devices(t)
                cloudError = null
            } catch (e: Exception) {
                cloudError = "云端设备列表拉取失败：${e.message ?: "网络错误"}"
            }
        }
    }

    val items: List<ListItem> = run {
        val cloudById = cloudDevices.associateBy { it.id }
        val merged = devices.map { local ->
            ListItem(local, cloudById[local.deviceId], local = true)
        }
        val localIds = devices.map { it.deviceId }.filter { it.isNotBlank() }.toSet()
        val cloudOnly = cloudDevices.filter { it.id !in localIds }.map { cloud ->
            ListItem(
                SavedDevice(
                    name = cloud.name, mac = "", ip = "", bleName = "",
                    deviceId = cloud.id
                ),
                cloud,
                local = false
            )
        }
        merged + cloudOnly
    }

    Scaffold(
        containerColor = WarmBackground,
        topBar = {
            TopAppBar(
                title = { Text("电池切换", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onAccount) {
                        Icon(
                            Icons.Filled.AccountCircle,
                            contentDescription = "云端账号",
                            tint = if (token.isNullOrBlank()) Color.Gray else WarmPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = WarmBackground)
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAdd, containerColor = WarmPrimary) {
                Icon(Icons.Filled.Add, contentDescription = "添加设备", tint = Color.White)
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column {
                cloudError?.let {
                    Text(
                        it,
                        color = DangerRed,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
                if (items.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "还没有设备",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "点右下角 + 号，通过蓝牙给电池切换板配网并添加进来。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.Gray
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(items, key = { it.device.mac + it.device.bleName + it.device.deviceId }) { item ->
                        val device = item.device
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpen(device) },
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        device.name.ifBlank { "电池切换板" },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        buildString {
                                            if (device.ip.isNotBlank()) append("IP ${device.ip}")
                                            if (device.bleName.isNotBlank()) {
                                                if (isNotEmpty()) append("  ·  ")
                                                append(device.bleName)
                                            }
                                            item.cloud?.let { cloud ->
                                                if (isNotEmpty()) append("  ·  ")
                                                append(if (cloud.online) "云端在线" else "云端离线")
                                                if (cloud.lastSeen.isNotBlank()) {
                                                    append(" · 更新 ${formatLastSeen(cloud.lastSeen)}")
                                                }
                                            }
                                        }.ifBlank { "未配网" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (item.cloud?.online == false) DangerRed
                                        else Color.Gray
                                    )
                                    item.cloud?.summary?.takeIf { it.isNotBlank() }?.let {
                                        Text(
                                            it,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.Gray
                                        )
                                    }
                                }
                                if (item.local) {
                                    IconButton(onClick = { toDelete = device }) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = "删除设备",
                                            tint = Color.Gray
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                }
            }
        }
    }

    toDelete?.let { device ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("删除设备") },
            text = { Text("确定要从列表里删除「${device.name}」吗？设备本身的设置不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { store.remove(device) }
                    toDelete = null
                }) { Text("删除", color = DangerRed) }
            },
            dismissButton = {
                TextButton(onClick = { toDelete = null }) { Text("取消") }
            }
        )
    }
}
