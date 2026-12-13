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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class AccountMode { LOGIN, REGISTER, VERIFY, FORGOT, RESET }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    account: AccountStore,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val token by account.token.collectAsState(initial = null)
    val savedEmail by account.email.collectAsState(initial = null)

    var mode by remember { mutableStateOf(AccountMode.LOGIN) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var password2 by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }
    var resendCountdown by remember { mutableIntStateOf(0) }

    LaunchedEffect(resendCountdown) {
        if (resendCountdown > 0) {
            delay(1000)
            resendCountdown -= 1
        }
    }

    fun showError(text: String) {
        message = text
        isError = true
    }

    fun showOk(text: String) {
        message = text
        isError = false
    }

    fun validEmail(): Boolean {
        val mail = email.trim()
        if (!mail.contains("@") || !mail.contains(".")) {
            showError("请输入正确的邮箱地址。")
            return false
        }
        return true
    }

    suspend fun finishLogin(mail: String, newToken: String, okText: String) {
        account.saveLogin(mail, newToken)
        showOk(okText)
        password = ""
        password2 = ""
        code = ""
        newPassword = ""
        mode = AccountMode.LOGIN
    }

    fun submitLogin() {
        if (!validEmail()) return
        if (password.isEmpty()) {
            showError("请输入密码。")
            return
        }
        busy = true
        message = null
        scope.launch {
            try {
                val newToken = CloudClient.login(email.trim(), password)
                finishLogin(email.trim(), newToken, "登录成功。")
            } catch (e: CloudClient.CloudException) {
                if (e.httpCode == 403) {
                    // 邮箱未验证 → 去输验证码，并可重发
                    mode = AccountMode.VERIFY
                    code = ""
                    showError(e.message ?: "邮箱还没验证，请输入验证码。")
                } else {
                    showError(e.message ?: "登录失败，请检查网络后重试。")
                }
            } catch (e: Exception) {
                showError(e.message ?: "登录失败，请检查网络后重试。")
            } finally {
                busy = false
            }
        }
    }

    fun submitRegister() {
        if (!validEmail()) return
        if (password.length < 6) {
            showError("密码至少 6 位。")
            return
        }
        if (password != password2) {
            showError("两次输入的密码不一致。")
            return
        }
        busy = true
        message = null
        scope.launch {
            try {
                val maybeToken = CloudClient.register(email.trim(), password)
                if (maybeToken != null) {
                    finishLogin(email.trim(), maybeToken, "注册成功，已登录。")
                } else {
                    mode = AccountMode.VERIFY
                    code = ""
                    resendCountdown = 60
                    showOk("验证码已发到 ${email.trim()}，10 分钟内有效，请查收邮箱（也看一下垃圾箱）。")
                }
            } catch (e: Exception) {
                showError(e.message ?: "注册失败，请检查网络后重试。")
            } finally {
                busy = false
            }
        }
    }

    fun submitVerify() {
        if (code.trim().length != 6 || !code.trim().all { it.isDigit() }) {
            showError("请输入邮箱收到的 6 位数字验证码。")
            return
        }
        busy = true
        message = null
        scope.launch {
            try {
                val newToken = CloudClient.verify(email.trim(), code.trim())
                finishLogin(email.trim(), newToken, "验证成功，已登录。")
            } catch (e: Exception) {
                showError(e.message ?: "验证码不对或已过期，请重新输入或重发。")
            } finally {
                busy = false
            }
        }
    }

    fun resendCode(forReset: Boolean) {
        if (resendCountdown > 0) return
        busy = true
        scope.launch {
            try {
                if (forReset) CloudClient.forgot(email.trim())
                else CloudClient.resend(email.trim())
                resendCountdown = 60
                showOk("验证码已重新发送，请查收邮箱。")
            } catch (e: Exception) {
                showError(e.message ?: "重发失败，请稍后再试。")
            } finally {
                busy = false
            }
        }
    }

    fun submitForgot() {
        if (!validEmail()) return
        busy = true
        message = null
        scope.launch {
            try {
                CloudClient.forgot(email.trim())
                mode = AccountMode.RESET
                code = ""
                newPassword = ""
                resendCountdown = 60
                showOk("如果这个邮箱注册过，重置验证码已发送，10 分钟内有效，请查收邮箱。")
            } catch (e: Exception) {
                showError(e.message ?: "发送失败，请检查网络后重试。")
            } finally {
                busy = false
            }
        }
    }

    fun submitReset() {
        if (code.trim().length != 6 || !code.trim().all { it.isDigit() }) {
            showError("请输入邮箱收到的 6 位数字验证码。")
            return
        }
        if (newPassword.length < 6) {
            showError("新密码至少 6 位。")
            return
        }
        busy = true
        message = null
        scope.launch {
            try {
                val newToken = CloudClient.reset(email.trim(), code.trim(), newPassword)
                finishLogin(email.trim(), newToken, "密码已重置，已登录。")
            } catch (e: Exception) {
                showError(e.message ?: "验证码不对或已过期，请重新输入或重发。")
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
                                showOk("已退出登录，本地模式照常使用。")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("退出登录", color = DangerRed)
                    }
                }
            } else {
                when (mode) {
                    AccountMode.LOGIN -> SectionCard(title = "登录") {
                        LabeledField("邮箱", email, { email = it }, hint = "name@example.com")
                        Spacer(Modifier.height(12.dp))
                        LabeledField("密码", password, { password = it }, isPassword = true)
                        Spacer(Modifier.height(16.dp))
                        PrimaryButton(
                            text = if (busy) "登录中…" else "登录",
                            enabled = !busy
                        ) { submitLogin() }
                        TextButton(
                            onClick = { mode = AccountMode.REGISTER; message = null },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("没有账号，去注册") }
                        TextButton(
                            onClick = { mode = AccountMode.FORGOT; message = null },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("忘记密码") }
                    }

                    AccountMode.REGISTER -> SectionCard(title = "注册账号") {
                        LabeledField("邮箱", email, { email = it }, hint = "name@example.com")
                        Spacer(Modifier.height(12.dp))
                        LabeledField("密码（至少 6 位）", password, { password = it },
                            isPassword = true)
                        Spacer(Modifier.height(12.dp))
                        LabeledField("再输一次密码", password2, { password2 = it },
                            isPassword = true)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "注册后邮箱会收到 6 位验证码，输入验证码完成注册。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray
                        )
                        Spacer(Modifier.height(16.dp))
                        PrimaryButton(
                            text = if (busy) "发送中…" else "注册并发送验证码",
                            enabled = !busy
                        ) { submitRegister() }
                        TextButton(
                            onClick = { mode = AccountMode.LOGIN; message = null },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("已有账号，去登录") }
                    }

                    AccountMode.VERIFY -> SectionCard(title = "邮箱验证") {
                        Text(
                            "验证码已发到 ${email.trim()}，10 分钟内有效。",
                            color = Color.Gray,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(12.dp))
                        LabeledField(
                            "6 位验证码", code,
                            { code = it.filter { ch -> ch.isDigit() }.take(6) },
                            hint = "如 123456", isNumber = true
                        )
                        Spacer(Modifier.height(16.dp))
                        PrimaryButton(
                            text = if (busy) "验证中…" else "验证并登录",
                            enabled = !busy
                        ) { submitVerify() }
                        ResendButton(resendCountdown, busy) { resendCode(false) }
                        TextButton(
                            onClick = { mode = AccountMode.LOGIN; message = null },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("返回登录") }
                    }

                    AccountMode.FORGOT -> SectionCard(title = "忘记密码") {
                        Text(
                            "输入注册邮箱，我们会发 6 位重置验证码到邮箱。",
                            color = Color.Gray,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(12.dp))
                        LabeledField("邮箱", email, { email = it }, hint = "name@example.com")
                        Spacer(Modifier.height(16.dp))
                        PrimaryButton(
                            text = if (busy) "发送中…" else "发送重置验证码",
                            enabled = !busy
                        ) { submitForgot() }
                        TextButton(
                            onClick = { mode = AccountMode.LOGIN; message = null },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("返回登录") }
                    }

                    AccountMode.RESET -> SectionCard(title = "重置密码") {
                        Text(
                            "重置验证码已发到 ${email.trim()}，10 分钟内有效。",
                            color = Color.Gray,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(12.dp))
                        LabeledField(
                            "6 位验证码", code,
                            { code = it.filter { ch -> ch.isDigit() }.take(6) },
                            hint = "如 123456", isNumber = true
                        )
                        Spacer(Modifier.height(12.dp))
                        LabeledField("新密码（至少 6 位）", newPassword, { newPassword = it },
                            isPassword = true)
                        Spacer(Modifier.height(16.dp))
                        PrimaryButton(
                            text = if (busy) "重置中…" else "重置密码并登录",
                            enabled = !busy
                        ) { submitReset() }
                        ResendButton(resendCountdown, busy) { resendCode(true) }
                        TextButton(
                            onClick = { mode = AccountMode.LOGIN; message = null },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("返回登录") }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp),
        colors = ButtonDefaults.buttonColors(containerColor = WarmPrimary)
    ) {
        Text(text, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ResendButton(countdown: Int, busy: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = countdown <= 0 && !busy,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(if (countdown > 0) "重新发送验证码（${countdown} 秒后）" else "重新发送验证码")
    }
}
