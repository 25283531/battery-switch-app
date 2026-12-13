package com.batteryswitch.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.batteryswitch.app.model.HistoryDay
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

private data class Bucket(
    val label: String,
    val solarWh: Double,
    val loadWh: Double,
    val adapterWh: Double
)

/** 云端历史电量图表：按日/周/月聚合，太阳能发电 vs 用电柱状图 + 适配器占比 */
@Composable
fun HistoryChart(history: List<HistoryDay>) {
    var granularity by remember { mutableStateOf("day") }
    val buckets = remember(history, granularity) { aggregate(history, granularity) }

    Column {
        Row {
            listOf("day" to "按日", "week" to "按周", "month" to "按月").forEach { (key, label) ->
                FilterChip(
                    selected = granularity == key,
                    onClick = { granularity = key },
                    label = { Text(label) },
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        if (buckets.isEmpty()) {
            Text("云端还没有历史数据，设备上报几天后这里会有图表。", color = Color.Gray)
            return@Column
        }

        Row {
            Text("■ 太阳能发电", color = WarmPrimary, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.size(12.dp))
            Text("■ 用电", color = WarmAccent, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(6.dp))

        val shown = buckets.takeLast(14)
        val maxWh = shown.maxOf { maxOf(it.solarWh, it.loadWh) }.coerceAtLeast(1.0)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
        ) {
            val chartH = size.height - 8f
            val groupW = size.width / shown.size
            val barW = groupW * 0.32f
            // 基线
            drawLine(
                color = Color(0xFFD8CFC0),
                start = Offset(0f, chartH),
                end = Offset(size.width, chartH),
                strokeWidth = 2f
            )
            shown.forEachIndexed { i, bucket ->
                val x0 = i * groupW + groupW * 0.14f
                val solarH = (bucket.solarWh / maxWh * chartH).toFloat()
                val loadH = (bucket.loadWh / maxWh * chartH).toFloat()
                drawRect(
                    color = WarmPrimary,
                    topLeft = Offset(x0, chartH - solarH),
                    size = Size(barW, solarH)
                )
                drawRect(
                    color = WarmAccent,
                    topLeft = Offset(x0 + barW + 3f, chartH - loadH),
                    size = Size(barW, loadH)
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                shown.first().label,
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray,
                modifier = Modifier.weight(1f)
            )
            Text(
                shown.last().label,
                style = MaterialTheme.typography.bodySmall,
                color = Color.Gray
            )
        }

        Spacer(Modifier.height(10.dp))
        val totalSolar = buckets.sumOf { it.solarWh }
        val totalLoad = buckets.sumOf { it.loadWh }
        val totalAdapter = buckets.sumOf { it.adapterWh }
        val adapterShare = if (totalSolar + totalAdapter > 0) {
            totalAdapter / (totalSolar + totalAdapter) * 100.0
        } else null
        Text(
            "近 ${history.size} 天合计：发电 ${fmtWh(totalSolar)} · 用电 ${fmtWh(totalLoad)} · " +
                "适配器供电 ${fmtWh(totalAdapter)}（占比 ${fmtPercent(adapterShare)}）",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun aggregate(history: List<HistoryDay>, granularity: String): List<Bucket> {
    val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    val grouped = sortedMapOf<String, Bucket>()
    for (day in history) {
        val date = try {
            LocalDate.parse(day.date.take(10), fmt)
        } catch (e: Exception) {
            continue
        }
        val (key, label) = when (granularity) {
            "week" -> {
                val week = date.get(WeekFields.ISO.weekOfWeekBasedYear())
                val year = date.get(WeekFields.ISO.weekBasedYear())
                "$year-W%02d".format(Locale.US, week) to "${date.monthValue}月第${week}周"
            }
            "month" -> "%04d-%02d".format(Locale.US, date.year, date.monthValue) to
                "${date.year}年${date.monthValue}月"
            else -> day.date.take(10) to "${date.monthValue}/${date.dayOfMonth}"
        }
        val old = grouped[key]
        grouped[key] = if (old == null) {
            Bucket(label, day.solarWh, day.loadWh, day.adapterWh)
        } else {
            Bucket(
                old.label,
                old.solarWh + day.solarWh,
                old.loadWh + day.loadWh,
                old.adapterWh + day.adapterWh
            )
        }
    }
    return grouped.values.toList()
}
