package com.gymapp

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val cellHeight = 54.dp

/** Swipeable month view. Each day shows its score as a ring; streak days are joined by a band. */
@Composable
fun CalendarCard(data: AppData, history: History, selected: LocalDate, onSelect: (LocalDate) -> Unit) {
    val current = YearMonth.from(history.today)
    // At least a year back, further if the history is longer.
    val first = minOf(YearMonth.from(history.start), current.minusMonths(11))
    val count = ChronoUnit.MONTHS.between(first, current).toInt() + 1
    val pager = rememberPagerState(initialPage = count - 1) { count }
    val scope = rememberCoroutineScope()
    val shown = first.plusMonths(pager.currentPage.toLong())

    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                shown.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Black,
            )
            Arrow("‹", pager.currentPage > 0) { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }
            Spacer(Modifier.width(8.dp))
            Arrow("›", pager.currentPage < count - 1) { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }
        }
        Row {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, Modifier.weight(1f), color = Muted, fontSize = 12.sp, textAlign = TextAlign.Center)
            }
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().height(cellHeight * 6), verticalAlignment = Alignment.Top) { page ->
            val month = first.plusMonths(page.toLong())
            val offset = month.atDay(1).dayOfWeek.value - 1
            Column {
                for (week in 0 until 6) Row {
                    for (column in 0 until 7) {
                        val number = week * 7 + column - offset + 1
                        Box(Modifier.weight(1f).height(cellHeight)) {
                            if (number in 1..month.lengthOfMonth()) {
                                val date = month.atDay(number)
                                DayCell(data, history, date, date == selected, column) { onSelect(date) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Arrow(text: String, enabled: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(36.dp).bounceClick { if (enabled) onClick() }.clip(CircleShape).background(CardHigh),
    contentAlignment = Alignment.Center,
) { Text(text, fontSize = 20.sp, color = if (enabled) Lime else Muted) }

@Composable
private fun DayCell(data: AppData, history: History, date: LocalDate, selected: Boolean, column: Int, onClick: () -> Unit) {
    val future = date > history.today
    val active = history.isActive(date)
    val score = if (active) history.day(date).score(data) else 0f
    val joinsLeft = active && column > 0 && date.dayOfMonth > 1 && history.isActive(date.minusDays(1))
    val joinsRight = active && column < 6 && date.dayOfMonth < date.lengthOfMonth() && history.isActive(date.plusDays(1))
    val fill by animateColorAsState(if (selected) Lime else androidx.compose.ui.graphics.Color.Transparent, tween(220), label = "fill")
    val pop by animateFloatAsState(if (selected) 1.08f else 1f, spring(dampingRatio = 0.45f, stiffness = 500f), label = "pop")

    val stats = history.day(date)
    val trained = stats.workouts

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.fillMaxWidth().height(40.dp), contentAlignment = Alignment.Center) {
        Row(Modifier.fillMaxWidth().height(30.dp)) {
            Box(Modifier.weight(1f).fillMaxHeight().background(if (joinsLeft) Lime.copy(alpha = 0.14f) else androidx.compose.ui.graphics.Color.Transparent))
            Box(Modifier.weight(1f).fillMaxHeight().background(if (joinsRight) Lime.copy(alpha = 0.14f) else androidx.compose.ui.graphics.Color.Transparent))
        }
        Box(
            Modifier.size(36.dp)
                .graphicsLayer { scaleX = pop; scaleY = pop }
                .then(if (future) Modifier else Modifier.bounceClick(onClick))
                .clip(CircleShape).background(fill),
            contentAlignment = Alignment.Center,
        ) {
            if (active && !selected) Canvas(Modifier.fillMaxSize().padding(2.dp)) {
                val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(CardHigh, size.minDimension / 2, style = stroke)
                // A small arc stays visible even when only a workout or run was logged.
                drawArc(Accent, -90f, 360f * score.coerceAtLeast(0.08f), false, style = stroke)
            }
            Text(
                "${date.dayOfMonth}",
                fontSize = 14.sp,
                fontWeight = if (date == history.today || selected) FontWeight.Black else FontWeight.Normal,
                color = when {
                    selected -> Bg
                    future -> Muted.copy(alpha = 0.3f)
                    date == history.today -> Lime
                    date < history.start -> Muted
                    else -> androidx.compose.ui.graphics.Color.White
                },
            )
        }
    }
    if (trained.isNotEmpty() || stats.morningRun) Text(
        // A dot marks a morning run next to the workout tag.
        (if (stats.morningRun) "●" else "") + workoutTag(trained),
        color = if (trained.isEmpty()) Lime else workoutColor(trained), fontSize = 9.sp, lineHeight = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1,
    )
    }
}
