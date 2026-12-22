package com.nexus.launcher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nexus.launcher.data.WidgetPlacement
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.min

/** Widgets that belong to the launcher itself (no AppWidget host involved). Stored with WidgetPlacement.kind. */
internal enum class BuiltinKind(val id: String, val title: String, val hint: String, val width: Float, val height: Float) {
    CLOCK_BIG("clock_big", "Крупные часы", "Время, дата и часовой пояс", 216f, 130f),
    CLOCK_DATE("clock_date", "Часы с датой", "Время слева, дата справа", 240f, 104f),
    CALENDAR("calendar", "Календарь", "День недели, число и месяц", 120f, 130f),
    STRIP("strip", "Лента", "Узкая полоса: время и дата", 336f, 52f),
    ;

    companion object {
        fun of(id: String): BuiltinKind? = entries.firstOrNull { it.id == id }
    }
}

/** Current time in the device's own time zone; follows time, date and time-zone changes and wakes up on resume. */
@Composable
internal fun rememberNow(): ZonedDateTime {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var now by remember { mutableStateOf(ZonedDateTime.now()) }
    DisposableEffect(context, lifecycleOwner) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                now = ZonedDateTime.now()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) now = ZonedDateTime.now()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        now = ZonedDateTime.now()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
    return now
}

/** The first hour of the 1st of January in the user's own time zone. */
internal fun isNewYearWindow(now: ZonedDateTime): Boolean = now.monthValue == 1 && now.dayOfMonth == 1 && now.hour == 0

internal fun zoneLabel(now: ZonedDateTime): String {
    val total = now.offset.totalSeconds
    val sign = if (total >= 0) "+" else "-"
    val seconds = abs(total)
    val utc = "UTC$sign${(seconds / 3600).toString().padStart(2, '0')}:${((seconds % 3600) / 60).toString().padStart(2, '0')}"
    val zone = TimeZone.getTimeZone(now.zone)
    val short = zone.getDisplayName(zone.inDaylightTime(java.util.Date.from(now.toInstant())), TimeZone.SHORT, Locale.getDefault())
    return if (short.isBlank() || short.startsWith("GMT")) utc else "$short · $utc"
}

@Composable
private fun NewYearPlaque(year: Int, fontSize: Float, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Brush.horizontalGradient(listOf(Color(0xFFFFE08A), Color(0xFFFFB347))))
            .padding(horizontal = (fontSize * 0.9f).dp, vertical = (fontSize * 0.3f).dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "С Новым $year годом!",
            color = Night,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

/** The widgets have no background of their own; a soft shadow keeps the text readable on any wallpaper. */
@Composable
internal fun BuiltinWidgetContent(kind: BuiltinKind, now: ZonedDateTime) {
    CompositionLocalProvider(
        LocalTextStyle provides LocalTextStyle.current.copy(shadow = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 2f), 8f)),
    ) {
        BuiltinWidgetBody(kind, now)
    }
}

@Composable
private fun BuiltinWidgetBody(kind: BuiltinKind, now: ZonedDateTime) {
    val context = LocalContext.current
    val is24 = DateFormat.is24HourFormat(context)
    val locale = Locale.getDefault()
    val time = now.format(DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm", locale))
    val period = if (is24) "" else now.format(DateTimeFormatter.ofPattern("a", locale))
    val weekday = now.dayOfWeek.getDisplayName(TextStyle.FULL, locale).replaceFirstChar { it.uppercase() }
    val month = now.format(DateTimeFormatter.ofPattern("MMMM", locale))
    val monthName = now.month.getDisplayName(TextStyle.FULL_STANDALONE, locale).replaceFirstChar { it.uppercase() }
    val day = now.dayOfMonth
    val zone = zoneLabel(now)
    val newYear = isNewYearWindow(now)
    val yearNumber = if (now.monthValue == 1) now.year else now.year + 1

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val u = min(maxWidth.value / kind.width, maxHeight.value / kind.height).coerceIn(0.3f, 6f)
        when (kind) {
            BuiltinKind.CLOCK_BIG -> Column(
                Modifier.fillMaxSize().padding((8 * u).dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(time, color = GlassText, fontSize = (62 * u).sp, fontWeight = FontWeight.Light, maxLines = 1)
                    if (period.isNotEmpty()) {
                        Text(" $period", color = MutedText, fontSize = (16 * u).sp, modifier = Modifier.padding(bottom = (12 * u).dp))
                    }
                }
                if (newYear) {
                    NewYearPlaque(yearNumber, 13 * u)
                } else {
                    Text(
                        "$weekday, $day $month",
                        color = GlassText.copy(alpha = 0.92f),
                        fontSize = (15 * u).sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(zone, color = MutedText, fontSize = (10 * u).sp, maxLines = 1, modifier = Modifier.padding(top = (2 * u).dp))
            }

            BuiltinKind.CLOCK_DATE -> Row(
                Modifier.fillMaxSize().padding(horizontal = (14 * u).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(time, color = GlassText, fontSize = (42 * u).sp, fontWeight = FontWeight.Light, maxLines = 1)
                    if (period.isNotEmpty()) {
                        Text(" $period", color = MutedText, fontSize = (12 * u).sp, modifier = Modifier.padding(bottom = (8 * u).dp))
                    }
                }
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(weekday, color = GlassText, fontSize = (15 * u).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("$day $month", color = GlassText.copy(alpha = 0.9f), fontSize = (13 * u).sp, maxLines = 1)
                    if (newYear) {
                        NewYearPlaque(yearNumber, 9 * u, Modifier.padding(top = (4 * u).dp))
                    } else {
                        Text(zone, color = MutedText, fontSize = (9 * u).sp, maxLines = 1)
                    }
                }
            }

            BuiltinKind.CALENDAR -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height((8 * u).dp))
                if (newYear) {
                    NewYearPlaque(yearNumber, 10 * u)
                } else {
                    Text(weekday.uppercase(), color = Cyan, fontSize = (13 * u).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Spacer(Modifier.weight(1f))
                Text(day.toString(), color = GlassText, fontSize = (54 * u).sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(
                    if (newYear) yearNumber.toString() else monthName,
                    color = GlassText.copy(alpha = 0.9f),
                    fontSize = (15 * u).sp,
                    maxLines = 1,
                )
                Spacer(Modifier.weight(1f))
            }

            BuiltinKind.STRIP -> Row(
                Modifier.fillMaxSize().padding(horizontal = (16 * u).dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(time, color = GlassText, fontSize = (30 * u).sp, fontWeight = FontWeight.Light, maxLines = 1)
                if (period.isNotEmpty()) Text(" $period", color = MutedText, fontSize = (11 * u).sp)
                Spacer(Modifier.width((14 * u).dp))
                Box(Modifier.width(1.dp).height((24 * u).dp).background(Color.White.copy(alpha = 0.25f)))
                Spacer(Modifier.width((14 * u).dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
                    if (newYear) {
                        NewYearPlaque(yearNumber, 11 * u)
                    } else {
                        Text("$weekday, $day $month", color = GlassText, fontSize = (13 * u).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(zone, color = MutedText, fontSize = (9 * u).sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** A built-in widget on the infinite canvas (same move / resize / remove controls as any other widget). */
@Composable
internal fun BuiltinWidgetItem(
    placement: WidgetPlacement,
    kind: BuiltinKind,
    camera: CameraController,
    viewport: IntSize,
    selected: Boolean,
    now: ZonedDateTime,
    onMove: (Float, Float) -> Unit,
    onResize: (Float, Float) -> Unit,
    onGestureEnd: () -> Unit,
    onRemove: () -> Unit,
    onDone: () -> Unit,
) {
    val density = LocalDensity.current.density
    val corner = RoundedCornerShape((20 * LocalGlass.current.cornerScale).dp)
    Box(
        Modifier
            .size(placement.widthDp.dp, placement.heightDp.dp)
            .graphicsLayer {
                val z = camera.zoom
                scaleX = z
                scaleY = z
                transformOrigin = TransformOrigin.Center
                translationX = viewport.width / 2f + camera.x + placement.x * density * z -
                    placement.widthDp * density / 2f
                translationY = viewport.height / 2f + camera.y + placement.y * density * z -
                    placement.heightDp * density / 2f
            }
    ) {
        Box(Modifier.fillMaxSize().clip(corner)) {
            BuiltinWidgetContent(kind, now)
        }
        if (selected) {
            WidgetEditOverlay(
                zoom = camera.zoom,
                onMove = onMove,
                onResize = onResize,
                onGestureEnd = onGestureEnd,
                onRemove = onRemove,
                onDone = onDone,
            )
        }
    }
}

/** Card in the widget picker with a small live preview. */
@Composable
internal fun BuiltinCard(kind: BuiltinKind, now: ZonedDateTime, onClick: () -> Unit) {
    Column(
        Modifier.width(150.dp).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.07f))
            .clickable(onClick = onClick).padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            val scale = min(130f / kind.width, 78f / kind.height)
            Box(Modifier.size((kind.width * scale).dp, (kind.height * scale).dp).clip(RoundedCornerShape(10.dp))) {
                Box(
                    Modifier
                        .requiredSize(kind.width.dp, kind.height.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = TransformOrigin(0f, 0f)
                        },
                ) {
                    BuiltinWidgetContent(kind, now)
                }
            }
        }
        Text(kind.title, color = GlassText, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
        Text(kind.hint, color = MutedText, fontSize = 9.sp, maxLines = 2, textAlign = TextAlign.Center)
    }
}
