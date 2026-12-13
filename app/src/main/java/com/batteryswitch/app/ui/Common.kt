package com.batteryswitch.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import java.util.Locale

val WarmBackground = Color(0xFFFFF8F0)
val WarmPrimary = Color(0xFF2E7D32)
val WarmAccent = Color(0xFFE65100)
val DangerRed = Color(0xFFC62828)

@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
fun LabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String = "",
    isPassword: Boolean = false,
    isNumber: Boolean = false,
    isDecimal: Boolean = false,
    error: String? = null,
    enabled: Boolean = true
) {
    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            placeholder = if (hint.isNotEmpty()) ({ Text(hint) }) else null,
            singleLine = true,
            enabled = enabled,
            isError = error != null,
            visualTransformation = if (isPassword) PasswordVisualTransformation()
            else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = when {
                    isDecimal -> KeyboardType.Decimal
                    isNumber -> KeyboardType.Number
                    isPassword -> KeyboardType.Password
                    else -> KeyboardType.Text
                }
            ),
            modifier = Modifier.fillMaxWidth()
        )
        if (error != null) {
            Text(
                text = error,
                color = DangerRed,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

fun fmtV(v: Double?): String = if (v == null) "--" else String.format(Locale.US, "%.2f V", v)

fun fmtA(a: Double?): String = if (a == null) "--" else String.format(Locale.US, "%.2f A", a)

fun fmtWh(wh: Double?): String = when {
    wh == null -> "--"
    wh >= 1000 -> String.format(Locale.US, "%.2f kWh", wh / 1000.0)
    else -> String.format(Locale.US, "%.0f Wh", wh)
}

fun fmtPercent(p: Double?): String =
    if (p == null) "--" else String.format(Locale.US, "%.0f%%", p)

/** 模式字符串转中文 */
fun modeText(mode: String): String = when (mode.lowercase()) {
    "charging" -> "太阳能充电中"
    "discharging" -> "电池供电中"
    "adapter" -> "适配器供电中"
    "idle" -> "待机"
    "fault" -> "故障"
    "" -> "未知"
    else -> mode
}

/** last_seen 可能是 ISO 时间或时间戳，尽量格式化成本地时间 */
fun formatLastSeen(raw: String): String {
    if (raw.isBlank()) return ""
    return try {
        val millis = raw.toLongOrNull()?.let { if (it < 10_000_000_000L) it * 1000 else it }
            ?: java.time.Instant.parse(raw).toEpochMilli()
        val dt = java.time.Instant.ofEpochMilli(millis)
            .atZone(java.time.ZoneId.systemDefault())
        dt.format(java.time.format.DateTimeFormatter.ofPattern("MM-dd HH:mm"))
    } catch (e: Exception) {
        raw
    }
}
