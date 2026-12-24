package com.gymapp

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val Orange = Color(0xFFFF9F5A)
private val Pink = Color(0xFFFF6FA5)
private val Cyan = Color(0xFF5AD8F0)
private val Mint = Color(0xFF5AF0A8)

/** short is the tag shown under a calendar date. */
data class SplitDay(val name: String, val short: String, val color: Color)

/** The rotation, in order. Saved days refer to a position in this list, so only add at the end. */
val splitDays = listOf(
    SplitDay("Chest + Tricep", "CH·TR", Orange),
    SplitDay("Back + Bicep", "BK·BI", Cyan),
    SplitDay("Shoulder", "SHO", Violet),
    SplitDay("Leg", "LEG", Lime),
    SplitDay("Rest", "REST", Muted),
    SplitDay("Bicep + Tricep", "BI·TR", Pink),
    SplitDay("Chest + Back", "CH·BK", Orange),
    SplitDay("Shoulder", "SHO", Violet),
    SplitDay("Chest or Shoulder", "CH/SH", Orange),
    SplitDay("Back or Shoulder", "BK/SH", Cyan),
    SplitDay("Chest", "CHE", Orange),
    SplitDay("Back", "BACK", Cyan),
    SplitDay("Bicep", "BIC", Pink),
    SplitDay("Tricep + Shoulder", "TR·SH", Violet),
    SplitDay("Tricep", "TRI", Pink),
    SplitDay("Running", "RUN", Mint),
)

/** The day after the most recent one logged before date. */
fun suggestedSplit(data: AppData, date: LocalDate): Int {
    val key = date.toString()
    val last = data.split.keys.filter { it < key }.maxOrNull() ?: return 0
    return (data.split.getValue(last) + 1) % splitDays.size
}

private fun setSplit(date: LocalDate, index: Int?) = Store.update {
    val key = date.toString()
    it.copy(split = if (index == null) it.split - key else it.split + (key to index))
}

/** A run tracked with GPS ticks this by itself; the button covers runs done without the phone. */
@Composable
private fun MorningRun(data: AppData, date: LocalDate, today: LocalDate, whenText: String, onTrackRun: () -> Unit) {
    val key = date.toString()
    val runs = data.runs.filter { it.date == key }
    val byHand = key in data.ran
    val done = byHand || runs.isNotEmpty()
    fun toggle() = Store.update { it.copy(ran = if (byHand) it.ran - key else it.ran + key) }

    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Card)
            .border(1.dp, Mint.copy(alpha = if (done) 0.8f else 0.2f), RoundedCornerShape(24.dp))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("🏃", fontSize = 30.sp)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Label("$whenText · morning")
            Text(
                when {
                    runs.isNotEmpty() -> "Ran %.2f km ✓".format(runs.sumOf { it.meters.toDouble() } / 1000)
                    byHand -> "Run done ✓"
                    else -> "Morning run"
                },
                fontSize = 18.sp, fontWeight = FontWeight.Black,
            )
            if (!done && date == today) Text("Track with GPS ↗", Modifier.bounceClick(onTrackRun).padding(vertical = 4.dp), color = Mint, fontSize = 13.sp)
        }
        when {
            runs.isNotEmpty() -> {}
            byHand -> TextButton({ toggle() }) { Text("Undo") }
            else -> PillButton("I ran", filled = false) { toggle() }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitCard(data: AppData, date: LocalDate, today: LocalDate, modifier: Modifier = Modifier, onTrackRun: () -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val logged = data.split[date.toString()]?.takeIf { it in splitDays.indices }
    val index = logged ?: suggestedSplit(data, date)
    val day = splitDays[index]
    val whenText = if (date == today) "Today" else date.format(DateTimeFormatter.ofPattern("EEE, d MMM"))

    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    MorningRun(data, date, today, whenText, onTrackRun)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(day.color.copy(alpha = 0.32f), Card)))
            .border(1.dp, day.color.copy(alpha = if (logged == null) 0.25f else 0.8f), RoundedCornerShape(28.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Label("$whenText · evening workout · " + if (logged == null) "up next" else "done ✓")
        AnimatedContent(
            index,
            transitionSpec = {
                (slideInVertically(tween(260)) { it / 2 } + fadeIn(tween(260))) togetherWith
                    (slideOutVertically(tween(160)) { -it / 2 } + fadeOut(tween(120)))
            },
            label = "split",
        ) { i ->
            Column {
                Text(splitDays[i].name, fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Black)
                Text(
                    "Day ${i + 1} of ${splitDays.size}  ·  then ${splitDays[(i + 1) % splitDays.size].name}",
                    color = Muted, fontSize = 13.sp,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (logged == null) {
                PillButton(if (day.name == "Rest") "Take rest" else "Mark done", Modifier.weight(1f)) { setSplit(date, index) }
                PillButton("Change", filled = false) { picking = true }
            } else {
                PillButton("Change", Modifier.weight(1f), filled = false) { picking = true }
                TextButton({ setSplit(date, null) }) { Text("Undo") }
            }
        }
    }
    }

    if (picking) ModalBottomSheet(onDismissRequest = { picking = false }, containerColor = Card) {
        Text("What did you train? · $whenText", Modifier.padding(horizontal = 20.dp), fontSize = 18.sp, fontWeight = FontWeight.Bold)
        // A-Z. For a name used twice in the rotation, take the one coming up next.
        val from = suggestedSplit(data, date)
        val options = splitDays.indices.sortedBy { (it - from + splitDays.size) % splitDays.size }
            .distinctBy { splitDays[it].name }.sortedBy { splitDays[it].name.lowercase() }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(options.size) { position ->
                val i = options[position]
                val option = splitDays[i]
                Row(
                    Modifier.fillMaxWidth().bounceClick { setSplit(date, i); picking = false }
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (option.name == day.name) option.color.copy(alpha = 0.25f) else CardHigh)
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(30.dp).clip(CircleShape).background(option.color), contentAlignment = Alignment.Center) {
                        Text(option.name.take(1), color = Bg, fontWeight = FontWeight.Black, fontSize = 13.sp)
                    }
                    Text(option.name, Modifier.padding(start = 14.dp))
                }
            }
        }
    }
}
