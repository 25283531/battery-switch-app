package com.batteryswitch.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.batteryswitch.app.data.AccountStore
import com.batteryswitch.app.net.CloudClient
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    account: AccountStore,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val token by account.token.collectAsState(initial = null)
    val savedEmail by account.email.collectAsState(initial = null)

    var isRegister by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var password2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    fun submit() {
        val mail = email.trim()
        if (!mail.contains("@") || !mail.contains(".")) {
            message = "请输入正确的邮箱地址。"
            isError = true
            return
        }
        if (password.length < 6) {
            message = "密码至少 6 位。"
            isError = true
            return
        }
        if (isRegister && password != password2) {
            message = "两次输入的密码不一致。"
            isError = true
            return
        }
        busy = true
        message = null
        scope.launch {
            try {
                val newToken = if (isRegister) {
                    CloudClient.register(mail, password)
                } else {
                    CloudClient.login(mail, password)
                }
                account.saveLogin(mail, newToken)
                message = if (isRegister) "注册成功，已登录。" else "登录成功。"
                isError = false
                password = ""
                password2 = ""
            } catch (e: Exception) {
                message = e.message ?: "操作失败，请检查网络后重试。"
                isError = true
            } finally {
                busy = false
            }
        }
    }

    Scaffold(
        containerColor = WarmBackground,
        topBar = {
            TopAppBar(
                title = { Text("云端账号", fontWeight = FontWeight.Bold) },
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
            Text(
                "登录云端账号后，手机不在家里（不在同一 WiFi）也能远程看状态、改设置。" +
                    "不登录也完全能用：蓝牙配网和局域网查看都不受影响。",
                color = Color.Gray,
                style = MaterialTheme.typography.bodyMedium
            )

            message?.let {
                Text(it, color = if (isError) DangerRed else WarmPrimary)
            }

            if (!token.isNullOrBlank()) {
                SectionCard(title = "已登录") {
                    Text("账号：${savedEmail ?: ""}")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "把设备绑定到账号后，在设备列表里就能远程查看。",
                        color = Color.Gray,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                account.logout()
                                message = "已退出登录，本地模式照常使用。"
                                isError = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("退出登录", color = DangerRed)
                    }
                }
            } else {
                SectionCard(title = if (isRegister) "注册账号" else "登录") {
                    LabeledField("邮箱", email, { email = it }, hint = "name@example.com")
                    Spacer(Modifier.height(12.dp))
                    LabeledField("密码", password, { password = it }, isPassword = true)
                    if (isRegister) {
                        Spacer(Modifier.height(12.dp))
                        LabeledField("再输一次密码", password2, { password2 = it },
                            isPassword = true)
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { submit() },
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = WarmPrimary)
                    ) {
                        Text(
                            when {
                                busy -> "处理中…"
                                isRegister -> "注册并登录"
                                else -> "登录"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                    TextButton(
                        onClick = {
                            isRegister = !isRegister
                            message = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (isRegister) "已有账号，去登录" else "没有账号，去注册")
                    }
                }
            }
        }
    }
}
