package com.gymapp

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private fun number(text: String) = text.replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() && it >= 0 }

/** A number with - and + that can also be typed. */
@Composable
fun Stepper(value: Float, step: Float, unit: String, modifier: Modifier = Modifier, max: Float = 5000f, onChange: (Float) -> Unit) {
    var text by remember { mutableStateOf(show(value)) }
    LaunchedEffect(value) { if ((number(text) ?: 0f) != value) text = show(value) }
    @Composable
    fun Knob(sign: String, by: Float) = Box(
        Modifier.bounceClick { onChange((value + by).coerceIn(0f, max)) }.size(44.dp).clip(CircleShape).background(Card),
        contentAlignment = Alignment.Center,
    ) { Text(sign, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Lime) }
    Row(
        modifier.clip(RoundedCornerShape(50)).background(CardHigh).padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Knob("−", -step)
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicTextField(
                text,
                { new ->
                    if (new.isEmpty() || (number(new) ?: -1f) in 0f..max) {
                        text = new
                        onChange(number(new) ?: 0f)
                    }
                },
                Modifier.fillMaxWidth(),
                singleLine = true,
                textStyle = TextStyle(Color.White, 22.sp, FontWeight.Black, textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                cursorBrush = SolidColor(Lime),
            )
            Text(unit, color = Muted, fontSize = 11.sp, maxLines = 1)
        }
        Knob("+", step)
    }
}

@Composable
private fun Choices(options: List<String>, chosen: String, color: Color = Lime, choose: (String) -> Unit) =
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        options.forEach { Pill(it, it == chosen, color = color) { choose(it) } }
    }

/** The live result: big calories and the three nutrients. */
@Composable
private fun Result(n: Nutrition) {
    val kcal by animateFloatAsState(n.kcal, tween(300), label = "result")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1.3f)) {
            Text("${kcal.roundToInt()}", fontSize = 40.sp, fontWeight = FontWeight.Black, color = Lime)
            Text("kcal", color = Muted, fontSize = 12.sp)
        }
        listOf(Triple("Protein", n.protein, Lime), Triple("Carbs", n.carbs, Violet), Triple("Fat", n.fat, Orange)).forEach { (name, grams, color) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${show(grams)} g", fontWeight = FontWeight.Black, color = color, maxLines = 1)
                Text(name, color = Muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun PageTop(title: String, slot: String, setSlot: (String) -> Unit, back: () -> Unit) {
    TextButton(back) { Text("← Diet") }
    Title(title)
    Choices(slots, slot, Violet, setSlot)
}

private const val RECENT = "Recent"
private const val MAHARASHTRA = "Maharashtra"
private val groups = listOf(
    RECENT, MAHARASHTRA, "Mine", "Bread", "Rice", "Dal & usal", "Sabji", "Chicken & meat", "Fish", "Egg", "Snack", "Sweet",
    "Drink", "Milk", "Fruit", "Protein", "Nuts & oil", "Chutney", "Vegetable", "Raw", "Textbook dish",
)

@Composable
fun AddFood(all: List<Food>, date: String, slot: String, setSlot: (String) -> Unit, newRecipe: () -> Unit, back: () -> Unit) {
    val d = Store.data
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf(if (d.meals.any { it.detail.isNotEmpty() }) RECENT else MAHARASHTRA) }
    var open by remember { mutableStateOf<Food?>(null) }
    var packet by remember { mutableStateOf(false) }
    val state = rememberLazyListState()
    val shown = remember(all, query, group, if (group == RECENT) d.meals else null) {
        when {
            query.isNotBlank() -> Foods.search(all, query)
            group == RECENT -> all.asReversed().associateBy { it.name }.let { byName ->
                d.meals.asReversed().asSequence().map { it.name }.distinct().mapNotNull { byName[it] }.take(40).toList()
            }
            group == MAHARASHTRA -> all.filter { it.maharashtrian }
            else -> all.filter { it.group == group }
        }
    }
    LaunchedEffect(query, group) { state.scrollToItem(0) }

    fun add(food: Food, portion: Portion, count: Float, oilChange: Float) {
        val oilNote = if (oilChange < 0) " · less oil" else if (oilChange > 0) " · more oil" else ""
        logMeals(
            listOf(meal(food.name, amount(count, portion.unit) + oilNote, food.nutrition(count * portion.grams, oilChange))),
            date, slot,
        )
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(back) { Text("← Diet") }
                Spacer(Modifier.weight(1f))
                TextButton({ packet = true }) { Text("+ Packet food") }
            }
            Choices(slots, slot, Violet, setSlot)
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(),
                placeholder = { Text("Pitla, bhakri, chicken…", color = Muted) },
                trailingIcon = {
                    if (query.isNotEmpty()) Icon(Icons.Rounded.Close, "Clear", Modifier.bounceClick { query = "" }.padding(8.dp), tint = Muted)
                },
                singleLine = true, shape = RoundedCornerShape(50),
            )
            if (query.isBlank()) Choices(groups, group) { group = it }
        }
        LazyColumn(
            Modifier.weight(1f), state,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(shown, key = { it.source + it.name }) { food ->
                val unit = food.units(d.katori).first().let { if (it.unit == "gram") Portion("100 g", 100f) else it }
                val n = food.nutrition(unit.grams)
                Row(
                    Modifier.fillMaxWidth().bounceClick { open = food }.clip(RoundedCornerShape(22.dp)).background(Card).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(emoji(food.group), fontSize = 24.sp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(food.name, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${if (unit.unit == "100 g") "100 g" else "1 ${unit.unit}"} · ${show(n.protein)} g protein",
                            color = Muted, fontSize = 12.sp,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${n.kcal.roundToInt()}", color = Lime, fontWeight = FontWeight.Black, fontSize = 18.sp)
                        Text("kcal", color = Muted, fontSize = 10.sp)
                    }
                }
            }
            if (shown.isEmpty()) item {
                Panel {
                    Text(
                        when {
                            query.isNotBlank() -> "\"$query\" is not in the list."
                            group == RECENT -> "Food you log will wait here."
                            group == "Mine" -> "Your own recipes and packet foods will be here."
                            else -> "Loading…"
                        },
                    )
                    if (query.isNotBlank() || group == "Mine") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pill("+ My recipe", true, onClick = newRecipe)
                        Pill("+ Packet food", false) { packet = true }
                    }
                }
            }
        }
        val here = d.meals.filter { it.date == date && it.slot == slot }
        if (here.isNotEmpty()) PillButton(
            "$slot: ${here.size} items · ${here.sumOf { it.kcal }} kcal  ✓", Modifier.fillMaxWidth().padding(horizontal = 16.dp), onClick = back,
        )
    }

    open?.let { food ->
        FoodSheet(food, slot, { open = null }) { portion, count, oilChange ->
            add(food, portion, count, oilChange)
            open = null
        }
    }
    if (packet) PacketDialog { packet = false; if (it != null) { query = ""; group = "Mine" } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FoodSheet(food: Food, slot: String, close: () -> Unit, add: (Portion, Float, Float) -> Unit) {
    val katori = Store.data.katori
    val units = food.units(katori)
    var unit by remember { mutableStateOf(units.first().unit) }
    val portion = units.first { it.unit == unit }
    var count by remember { mutableFloatStateOf(if (unit == "gram") 100f else 1f) }
    var oilChange by remember { mutableFloatStateOf(0f) }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Card) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).imePadding().padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(emoji(food.group), fontSize = 40.sp)
                Text(food.name, Modifier.padding(start = 14.dp), fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Black)
            }
            Result(food.nutrition(count * portion.grams, oilChange))
            if (units.size > 1) Choices(units.map { it.unit }, unit) {
                if (it != unit) {
                    unit = it
                    count = if (it == "gram") 100f else 1f
                }
            }
            Stepper(
                count, if (unit == "gram") 10f else 0.5f,
                if (unit == "gram") "gram" else "$unit · ${show(count * portion.grams)} g", Modifier.fillMaxWidth(),
            ) { count = it }
            if (unit == "katori") Row(verticalAlignment = Alignment.CenterVertically) {
                Text("How much your katori holds. Weigh it once.", Modifier.weight(1f), color = Muted, fontSize = 12.sp)
                Stepper(katori.toFloat(), 10f, "g in a katori", Modifier.width(190.dp), max = 600f) { g ->
                    if (g >= 1) Store.update { it.copy(katori = g.roundToInt()) } // an empty box keeps the old size
                }
            }
            if (food.oil > 0) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                listOf("Less oil" to -0.5f, "Normal" to 0f, "More oil" to 0.5f).forEach { (name, change) ->
                    Pill(name, oilChange == change, Modifier.weight(1f), Orange) { oilChange = change }
                }
            }
            PillButton("Add to $slot", Modifier.fillMaxWidth()) { if (count > 0) add(portion, count, oilChange) }
            if (food.recipe.isNotEmpty()) Column {
                Label(if (food.source == Food.HOME) "Counted for 1 ${food.portions.first().unit}" else "Whole pot")
                Text(food.recipe, fontSize = 13.sp)
            }
            Text(sourceNote(food), color = Muted, fontSize = 11.sp)
            if (food.source == Food.POT || food.source == Food.PACKET) TextButton({
                Store.update { a -> a.copy(myFoods = a.myFoods - food) }
                close()
            }) { Text("Delete from my foods") }
        }
    }
}

private fun keep(food: Food) = Store.update { a -> a.copy(myFoods = listOf(food) + a.myFoods.filter { it.name != food.name }) }

@Composable
private fun PacketDialog(done: (Food?) -> Unit) = FormDialog(
    "Packet food, per 100 g",
    listOf("Name", "Calories (kcal)", "Protein (g)", "Carbs (g)", "Fat (g)", "One serving (g), if you know"),
    numeric = listOf(false, true, true, true, true, true),
    onDismiss = { done(null) },
) { v ->
    val kcal = number(v[1])
    if (v[0].isNotEmpty() && kcal != null) {
        val serving = number(v[5])?.takeIf { it > 0 }
        val food = Food(
            v[0], group = "Mine", source = Food.PACKET,
            per100 = Nutrition(kcal, number(v[2]) ?: 0f, number(v[3]) ?: 0f, number(v[4]) ?: 0f),
            portions = listOfNotNull(serving?.let { Portion("serving", it) }),
        )
        keep(food)
        done(food)
    }
}

private class Flour(val label: String, val food: String, val name: String, val color: Color, val bhakri: Boolean)

private val flours = listOf(
    Flour("Wheat", "Wheat flour (atta)", "Wheat roti", Color(0xFFE2B878), false),
    Flour("Jowar", "Jowar flour", "Jowar bhakri", Color(0xFFE6D8BE), true),
    Flour("Bajra", "Bajra flour", "Bajra bhakri", Color(0xFFA79A82), true),
    Flour("Rice", "Rice, uncooked", "Rice bhakri", Color(0xFFF1ECE0), true),
    Flour("Nachni", "Ragi flour", "Nachni bhakri", Color(0xFF9A6A52), true),
)
private val thicknesses = listOf("Thin" to 0.75f, "Medium" to 1f, "Thick" to 1.35f)

@Composable
fun RotiPage(all: List<Food>, date: String, slot: String, setSlot: (String) -> Unit, back: () -> Unit) {
    var flourAt by rememberSaveable { mutableIntStateOf(0) }
    var count by rememberSaveable { mutableFloatStateOf(2f) }
    var inches by rememberSaveable { mutableFloatStateOf(7f) }
    var thickness by rememberSaveable { mutableStateOf("Medium") }
    var ghee by rememberSaveable { mutableFloatStateOf(0f) }
    val flour = flours[flourAt]
    val thick = thicknesses.first { it.first == thickness }.second
    val grams = rotiFlour(inches, thick, Store.data.rotiFlour)
    val food = remember(all, flourAt) { all.firstOrNull { it.name == flour.food } }
    val total = food?.let { (it.nutrition(grams) + oil(ghee * 5)) * count }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PageTop("Roti & bhakri", slot, setSlot, back)
        Choices(flours.map { it.label }, flour.label) { name ->
            val next = flours.indexOfFirst { it.label == name }
            // A bhakri is usually bigger and thicker than a poli.
            if (flours[next].bhakri != flour.bhakri) {
                inches = if (flours[next].bhakri) 8f else 7f
                thickness = if (flours[next].bhakri) "Thick" else "Medium"
            }
            flourAt = next
        }
        Panel {
            RotiPicture(inches, thick, ghee, flour.color)
            Text(
                "${show(inches)} inch (${(inches * 2.54f).roundToInt()} cm) across · ${grams.roundToInt()} g flour",
                Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
            )
            Slider(inches, { inches = (it * 2).roundToInt() / 2f }, valueRange = 4f..11f, steps = 13)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                thicknesses.forEach { (name, _) -> Pill(name, name == thickness, Modifier.weight(1f)) { thickness = name } }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Stepper(count, 1f, "how many", Modifier.weight(1f), max = 50f) { count = it }
            Stepper(ghee, 0.5f, "tsp ghee on each", Modifier.weight(1f), max = 20f) { ghee = it }
        }
        Panel {
            if (total != null) Result(total)
            PillButton("Add to $slot", Modifier.fillMaxWidth()) {
                if (total != null && count > 0) {
                    val fat = if (ghee > 0) " · ${show(ghee)} tsp ghee each" else ""
                    logMeals(listOf(meal(flour.name, "${show(count)} · ${show(inches)} inch · ${thickness.lowercase()}$fat", total)), date, slot)
                    back()
                }
            }
        }
        Panel {
            Label("Make it match your home")
            Text(
                "Weigh the flour for 10 medium 7-inch rotis once and divide by 10. Every roti is then counted from your number.",
                color = Muted, fontSize = 13.sp,
            )
            Stepper(Store.data.rotiFlour.toFloat(), 1f, "g flour in a medium 7-inch roti", Modifier.fillMaxWidth(), max = 200f) { g ->
                if (g >= 1) Store.update { it.copy(rotiFlour = g.roundToInt()) }
            }
        }
    }
}

/** Grows, thickens and shines with the choices. */
@Composable
private fun RotiPicture(inches: Float, thickness: Float, ghee: Float, color: Color) {
    val size by animateFloatAsState(inches / 11f, spring(0.6f, 300f), label = "size")
    val edge by animateFloatAsState(thickness, spring(0.6f, 300f), label = "edge")
    val shine by animateFloatAsState((ghee / 2).coerceAtMost(1f), tween(400), label = "shine")
    val tone by animateColorAsState(color, tween(400), label = "tone")
    Canvas(Modifier.fillMaxWidth().height(230.dp)) {
        val r = this.size.minDimension / 2 * 0.92f * size
        val drop = 11.dp.toPx() * edge * edge
        val middle = Offset(center.x, center.y - drop / 2)
        drawCircle(Color.Black.copy(alpha = 0.35f), r * 1.03f, middle.copy(y = middle.y + drop * 1.7f))
        drawCircle(lerp(tone, Color.Black, 0.45f), r, middle.copy(y = middle.y + drop))
        drawCircle(
            Brush.radialGradient(listOf(lerp(tone, Color.White, 0.25f), tone, lerp(tone, Color.Black, 0.18f)), middle, r), r, middle,
        )
        // Brown spots, spread like sunflower seeds so they never clump.
        for (i in 1..26) {
            val angle = i * 2.39996f
            val far = r * 0.88f * kotlin.math.sqrt(i / 26f)
            drawCircle(
                Color(0xFF5A3315).copy(alpha = 0.16f + 0.05f * (i * 7 % 6)), r * (0.03f + 0.012f * (i * 5 % 5)),
                Offset(middle.x + far * cos(angle), middle.y + far * sin(angle)),
            )
        }
        if (shine > 0) {
            val light = Offset(middle.x - r * 0.3f, middle.y - r * 0.35f)
            drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF3B0).copy(alpha = 0.75f * shine), Color.Transparent), light, r * 0.6f), r * 0.6f, light)
        }
    }
}

@Composable
fun ChickenPage(all: List<Food>, date: String, slot: String, setSlot: (String) -> Unit, back: () -> Unit) {
    var cut by rememberSaveable { mutableStateOf("Breast") }
    var state by rememberSaveable { mutableStateOf("Raw") }
    var grams by rememberSaveable { mutableFloatStateOf(150f) }
    var bones by rememberSaveable { mutableFloatStateOf(0f) }
    var spoons by rememberSaveable { mutableFloatStateOf(1f) }
    // Only what the tables have: roasted is there for breast alone.
    val states = remember(all, cut) {
        listOf("Raw", "Boiled", "Roasted").filter { s -> all.any { it.name == "Chicken ${cut.lowercase()}, ${s.lowercase()}" } }
    }
    val food = remember(all, cut, state) { all.firstOrNull { it.name == "Chicken ${cut.lowercase()}, ${state.lowercase()}" } }
    val eaten = (grams - bones).coerceAtLeast(0f)
    val total = food?.let { it.nutrition(eaten) + oil(spoons * 5) }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PageTop("Chicken", slot, setSlot, back)
        Panel {
            Label("Which part")
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                listOf("Breast", "Thigh", "Leg").forEach { name ->
                    Pill(name, cut == name, Modifier.weight(1f)) {
                        cut = name
                        if (name != "Breast" && state == "Roasted") state = "Boiled"
                    }
                }
            }
            Label("How it was when you weighed it")
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                states.forEach { name -> Pill(name, state == name, Modifier.weight(1f), Violet) { state = name } }
            }
            Text(
                if (state == "Raw") "Weighed before cooking. This is the best way."
                else "Cooked chicken has lost water, so the same grams hold more protein than raw.",
                color = Muted, fontSize = 12.sp,
            )
        }
        Stepper(grams, 10f, "grams of chicken, no skin", Modifier.fillMaxWidth()) { grams = it }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Stepper(bones, 10f, "g bones left", Modifier.weight(1f)) { bones = it }
            Stepper(spoons, 0.5f, "tsp oil you ate", Modifier.weight(1f), max = 40f) { spoons = it }
        }
        Panel {
            if (total != null) Result(total)
            PillButton("Add to $slot", Modifier.fillMaxWidth()) {
                if (food != null && total != null && eaten > 0) {
                    val fat = if (spoons > 0) " · ${show(spoons)} tsp oil" else ""
                    logMeals(listOf(meal(food.name, "${show(eaten)} g$fat", total)), date, slot)
                    back()
                }
            }
            Text("US food tables (USDA). Chicken with more fat on it has more calories.", color = Muted, fontSize = 11.sp)
        }
        Text("For rassa, sukka, biryani or saoji, use Search.", color = Muted, fontSize = 13.sp)
    }
}

/** Your own pot: what went in, divided by the katoris it made. */
@Composable
fun RecipePage(all: List<Food>, back: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var katoris by rememberSaveable { mutableFloatStateOf(4f) }
    // One "name<tab>grams" per line, so it survives leaving the tab.
    var lines by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    // Reversed, so your own food wins when a name is used twice.
    val byName = remember(all) { all.asReversed().associateBy { it.name } }
    val parts = remember(lines, byName) {
        lines.lines().mapNotNull { l ->
            val (food, grams) = l.split('\t').takeIf { it.size == 2 } ?: return@mapNotNull null
            byName[food]?.let { it to (number(grams) ?: 0f) }
        }
    }
    // Cooked dishes and your own pots are not ingredients.
    val ingredients = remember(all) { all.filter { it.source != Food.HOME && it.source != Food.BOOK && it.source != Food.POT } }
    val found = remember(query, ingredients) { if (query.isBlank()) emptyList() else Foods.search(ingredients, query).take(6) }
    fun save(list: List<Pair<Food, Float>>) { lines = list.joinToString("\n") { "${it.first.name}\t${it.second}" } }

    val total = parts.fold(Nutrition()) { sum, (food, grams) -> sum + food.nutrition(grams) }
    val weight = parts.sumOf { it.second.toDouble() }.toFloat()
    val ready = weight > 0 && katoris > 0

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TextButton(back) { Text("← Diet") }
        Title("My recipe")
        Text("Enter the whole pot once. This is the closest you can get for home food.", color = Muted, fontSize = 13.sp)
        OutlinedTextField(
            name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name, like Aai's bhendi") },
            singleLine = true, shape = RoundedCornerShape(20.dp),
        )
        Panel(Modifier.animateContentSize()) {
            Label("What goes in")
            parts.forEachIndexed { i, (food, grams) ->
                key(food.name) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(food.name, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Text("${food.nutrition(grams).kcal.roundToInt()} kcal", color = Muted, fontSize = 12.sp)
                        }
                        Stepper(grams, if (food.group == "Nuts & oil") 5f else 10f, "gram", Modifier.width(168.dp)) { g ->
                            save(parts.toMutableList().also { it[i] = food to g })
                        }
                        Icon(
                            Icons.Rounded.Close, "Remove ${food.name}",
                            Modifier.bounceClick { save(parts.filterIndexed { at, _ -> at != i }) }.padding(start = 8.dp).size(24.dp), tint = Muted,
                        )
                    }
                }
            }
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Add: onion, oil, toor dal…", color = Muted) },
                singleLine = true, shape = RoundedCornerShape(50),
            )
            found.forEach { food ->
                Text(
                    "+  ${food.name}",
                    Modifier.fillMaxWidth().bounceClick {
                        if (parts.none { it.first.name == food.name }) save(parts + (food to if (food.group == "Nuts & oil") 10f else 100f))
                        query = ""
                    }.padding(vertical = 8.dp),
                    color = Lime, fontWeight = FontWeight.Bold,
                )
            }
            if (query.isNotBlank() && found.isEmpty()) Text("Not found. Try another name.", color = Muted)
            Text("1 teaspoon of oil is about 5 g. Skip water, salt and spices.", color = Muted, fontSize = 12.sp)
        }
        Stepper(katoris, 1f, "katoris the pot made", Modifier.fillMaxWidth(), max = 100f) { katoris = it }
        Panel {
            Label("In one katori")
            Result(if (ready) total * (1 / katoris) else Nutrition())
            PillButton("Save my recipe", Modifier.fillMaxWidth(), filled = ready && name.isNotBlank()) {
                if (ready && name.isNotBlank()) {
                    val fat = parts.filter { it.first.name == "Cooking oil, any" || it.first.name == "Ghee" }.sumOf { it.second.toDouble() }.toFloat()
                    keep(
                        Food(
                            name.trim(), group = "Mine", source = Food.POT, per100 = total * (100 / weight),
                            portions = listOf(Portion("katori of this pot", weight / katoris)),
                            recipe = parts.joinToString(", ") { "${it.first.name} ${show(it.second)} g" }, oil = fat / weight * 100,
                        ),
                    )
                    name = ""; lines = ""; query = ""
                    back()
                }
            }
            Text("You will find it under Search → Mine.", color = Muted, fontSize = 12.sp)
        }
    }
}
