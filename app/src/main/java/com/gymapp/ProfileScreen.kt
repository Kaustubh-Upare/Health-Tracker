package com.gymapp

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

@Composable
fun ProfileScreen(back: () -> Unit) {
    val context = LocalContext.current
    val p = Store.data.profile
    var editing by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf<String?>(null) }
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Store.export().toByteArray()) }
        }.onSuccess { toast("Exported") }.onFailure { toast("Export failed") }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
        }.onSuccess { importing = it }.onFailure { toast("Could not open the file") }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TextButton(back) { Text("← Back") }
        Title(p.name.ifEmpty { "Your profile" })
        Panel {
            Text("Height: ${p.heightCm.ifEmpty { "-" }} cm")
            Text("Weight: ${p.weightKg.ifEmpty { "-" }} kg")
            Text("Goal: ${p.goal.ifEmpty { "-" }}")
            PillButton("Edit profile", Modifier.fillMaxWidth()) { editing = true }
        }
        Panel {
            Label("Cloud backup")
            val email = Cloud.email
            when {
                !Cloud.configured -> Text("Not set up yet. See SETUP.md.", color = Muted)
                email == null -> PillButton("Continue with Google", Modifier.fillMaxWidth()) { Cloud.signIn(context) }
                else -> {
                    Text(email)
                    PillButton("Back up now", Modifier.fillMaxWidth()) { Cloud.sync(force = true) }
                    TextButton({ Cloud.signOut() }) { Text("Sign out") }
                }
            }
            if (Cloud.status.isNotEmpty()) Text(Cloud.status, color = Muted)
        }
        Panel {
            Label("Backup file")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("Export", Modifier.weight(1f), filled = false) { save.launch("gym-backup-${today()}.json") }
                PillButton("Import", Modifier.weight(1f), filled = false) { load.launch(arrayOf("*/*")) }
            }
        }
    }

    if (editing) FormDialog(
        "Profile",
        listOf("Name", "Height (cm)", "Weight (kg)", "Goal"),
        initial = listOf(p.name, p.heightCm, p.weightKg, p.goal),
        numeric = listOf(false, true, true, false),
        onDismiss = { editing = false },
    ) { (name, height, weight, goal) ->
        Store.update { it.copy(profile = Profile(name, height, weight, goal)) }
        editing = false
    }

    importing?.let { text ->
        AlertDialog(
            onDismissRequest = { importing = null },
            title = { Text("Replace data?") },
            text = { Text("The data on this phone will be replaced by this file.") },
            confirmButton = {
                TextButton({
                    toast(if (Store.import(text)) "Imported" else "That is not a Gym App backup")
                    importing = null
                }) { Text("Replace") }
            },
            dismissButton = { TextButton({ importing = null }) { Text("Cancel") } },
        )
    }
}
