package com.gymapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun DietScreen() {
    var adding by remember { mutableStateOf(false) }
    val d = Store.data
    val day = today()
    val meals = d.meals.filter { it.date == day }
    val kcal = meals.sumOf { it.kcal }
    val protein = meals.sumOf { it.protein }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Label("Diet"); Title("Today's food") }
        item {
            Panel {
                Stat("Calories", "$kcal / ${d.goals.kcal}")
                Bar(kcal / d.goals.kcal.toFloat())
                Stat("Protein (g)", "$protein / ${d.goals.protein}")
                Bar(protein / d.goals.protein.toFloat())
            }
        }
        item { PillButton("+ Add meal", Modifier.fillMaxWidth()) { adding = true } }
        items(meals, key = { it.id }) { meal ->
            Panel(Modifier.animateItem()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(meal.name, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text("${meal.kcal} kcal  ·  ${meal.protein} g protein", color = Muted)
                    }
                    Icon(
                        Icons.Rounded.Close, "Delete meal",
                        Modifier.bounceClick { Store.update { a -> a.copy(meals = a.meals - meal) } }.padding(6.dp),
                        tint = Muted,
                    )
                }
            }
        }
    }

    if (adding) FormDialog(
        "Add meal",
        listOf("Food", "Calories", "Protein (g)"),
        numeric = listOf(false, true, true),
        onDismiss = { adding = false },
    ) { (name, k, p) ->
        if (name.isNotEmpty()) {
            val meal = Meal(System.currentTimeMillis(), day, name, k.toIntOrNull() ?: 0, p.toIntOrNull() ?: 0)
            Store.update { it.copy(meals = it.meals + meal) }
            adding = false
        }
    }
}
