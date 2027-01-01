package com.movtery.zalithlauncher.ui.screens.content

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.horizon.android.LauncherActivity

@Composable
fun RustEditionScreen() {
    val context = LocalContext.current

    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Minecraft Rust Edition", style = MaterialTheme.typography.headlineMedium)
        Text("Run Horizon natively in Rust. Your existing Minecraft Java installations remain unchanged.")
        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Horizon engine", style = MaterialTheme.typography.titleMedium)
                Text("Import your own prepared Horizon game-resource ZIP in the next screen. The APK does not include Minecraft game assets.")
                Button(onClick = {
                    context.startActivity(Intent(context, LauncherActivity::class.java))
                }) {
                    Text("Open rust")
                }
            }
        }
        Text(
            "Android support is experimental and depends on the device's graphics capabilities.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
