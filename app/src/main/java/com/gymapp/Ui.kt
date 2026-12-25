package com.gymapp

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Bg = Color(0xFF08090B)
val Card = Color(0xFF15171B)
val CardHigh = Color(0xFF22252B)
val Lime = Color(0xFFC8F45A)
val Violet = Color(0xFF8B7CF6)
val Muted = Color(0xFF8B9099)
val Accent = Brush.linearGradient(listOf(Lime, Violet))

@Composable
fun GymTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Lime, onPrimary = Bg, background = Bg, onBackground = Color.White,
        surface = Card, onSurface = Color.White, surfaceContainerHigh = CardHigh,
    ),
    content = content,
)

/** Shrinks slightly while pressed. Drawn in graphicsLayer, so it does not relayout. */
@Composable
fun Modifier.bounceClick(onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(stiffness = 600f), label = "press")
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(source, indication = null, onClick = onClick)
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Card).padding(18.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    content = content,
)

@Composable
fun Label(text: String) = Text(text.uppercase(), color = Muted, fontSize = 11.sp, letterSpacing = 2.sp)

@Composable
fun Title(text: String) = Text(text, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Black)

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier) = Column(modifier) {
    Label(label)
    Text(value, fontSize = 30.sp, fontWeight = FontWeight.Black)
}

@Composable
fun PillButton(text: String, modifier: Modifier = Modifier, filled: Boolean = true, onClick: () -> Unit) = Box(
    modifier.bounceClick(onClick).clip(RoundedCornerShape(50))
        .background(if (filled) Accent else Brush.linearGradient(listOf(CardHigh, CardHigh)))
        .padding(horizontal = 22.dp, vertical = 15.dp),
    contentAlignment = Alignment.Center,
) { Text(text, color = if (filled) Bg else Color.White, fontWeight = FontWeight.Bold) }

/** A small rounded choice. */
@Composable
fun Pill(text: String, on: Boolean, modifier: Modifier = Modifier, color: Color = Lime, onClick: () -> Unit) = Text(
    text,
    modifier.bounceClick(onClick).clip(RoundedCornerShape(50)).background(if (on) color else CardHigh)
        .padding(horizontal = 16.dp, vertical = 11.dp),
    color = if (on) Bg else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold,
    textAlign = TextAlign.Center, maxLines = 1,
)

@Composable
fun Bar(progress: Float) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), tween(500), label = "bar")
    Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(CardHigh)) {
        Box(Modifier.fillMaxWidth(p).fillMaxHeight().background(Accent))
    }
}

/** A dialog with a few text fields. numeric[i] picks the number keyboard for field i. */
@Composable
fun FormDialog(
    title: String,
    fields: List<String>,
    initial: List<String> = fields.map { "" },
    numeric: List<Boolean> = fields.map { false },
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit,
) {
    var values by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                fields.forEachIndexed { i, label ->
                    OutlinedTextField(
                        value = values[i],
                        onValueChange = { v -> values = values.toMutableList().also { it[i] = v } },
                        label = { Text(label) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = if (numeric[i]) KeyboardType.Number else KeyboardType.Text),
                    )
                }
            }
        },
        confirmButton = { TextButton({ onSave(values.map { it.trim() }) }) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
