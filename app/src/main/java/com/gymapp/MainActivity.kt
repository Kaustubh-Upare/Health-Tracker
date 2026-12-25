package com.gymapp

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Rounded.Home),
    Gym("Train", Icons.Rounded.FitnessCenter),
    Run("Run", Icons.AutoMirrored.Rounded.DirectionsRun),
    Diet("Diet", Icons.Rounded.Restaurant),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(applicationContext)
        Cloud.init(applicationContext)
        OfflineMap.init(application)
        setContent { GymTheme { App() } }
    }

    override fun onStart() {
        super.onStart()
        Cloud.sync()
    }

    override fun onStop() {
        super.onStop()
        Cloud.sync()
    }
}

/** Opens the saved YT Music link in Brave, or in any other handler if Brave is missing. */
fun openMusic(context: Context) {
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(Store.data.music))
    runCatching { context.startActivity(Intent(view).setPackage("com.brave.browser")) }
        .recoverCatching { context.startActivity(view) }
        .onFailure { Toast.makeText(context, "Could not open the music link", Toast.LENGTH_SHORT).show() }
}

@Composable
private fun ConflictDialog() {
    if (Cloud.conflict == null) return
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Which data should we keep?") },
        text = { Text("There is a cloud backup, and this phone also has data.") },
        confirmButton = { TextButton({ Cloud.resolve(useCloud = true) }) { Text("Use cloud copy") } },
        dismissButton = { TextButton({ Cloud.resolve(useCloud = false) }) { Text("Keep this phone") } },
    )
}

@Composable
fun App() {
    ConflictDialog()
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    val holder = rememberSaveableStateHolder()
    var profile by rememberSaveable { mutableStateOf(false) }
    var training by rememberSaveable { mutableStateOf(false) }
    BackHandler(tab != Tab.Home) { tab = Tab.Home }
    BackHandler(profile) { profile = false }
    Surface(Modifier.fillMaxSize(), color = Bg) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Crossfade(tab, Modifier.weight(1f), animationSpec = tween(180), label = "tab") { t ->
                holder.SaveableStateProvider(t.name) {
                    when (t) {
                        Tab.Home -> if (profile) ProfileScreen { profile = false } else HomeScreen({ tab = it }) { profile = true }
                        Tab.Gym -> GymScreen(training) { training = it }
                        Tab.Run -> RunScreen()
                        Tab.Diet -> DietScreen()
                    }
                }
            }
            // The live workout needs the whole screen.
            if (!(training && tab == Tab.Gym)) Row(
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()
                    .clip(RoundedCornerShape(50)).background(Card).padding(6.dp),
                horizontalArrangement = Arrangement.SpaceAround,
            ) {
                Tab.entries.forEach { t ->
                    val on = t == tab
                    Column(
                        Modifier.weight(1f).bounceClick { tab = t; profile = false }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(t.icon, t.label, tint = if (on) Lime else Muted)
                        Text(t.label, fontSize = 11.sp, color = if (on) Lime else Muted)
                        Box(Modifier.padding(top = 3.dp).size(4.dp).clip(CircleShape).background(if (on) Lime else Card))
                    }
                }
            }
        }
    }
}
