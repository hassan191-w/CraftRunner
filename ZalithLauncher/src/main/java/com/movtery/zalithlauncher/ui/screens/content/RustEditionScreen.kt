package com.movtery.zalithlauncher.ui.screens.content

import android.content.Intent
import android.os.Build
import android.content.pm.PackageManager
import android.widget.Toast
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
import com.lukagejak.horizon.HorizonActivity

@Composable
fun RustEditionScreen() {
    val context = LocalContext.current

    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Minecraft Rust Edition", style = MaterialTheme.typography.headlineMedium)
        Text("Run Horizon 26.4.1 natively in Rust. It uses its own game-data preparation and does not replace your existing Java launcher.")
        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Horizon engine", style = MaterialTheme.typography.titleMedium)
                Text("Horizon requires Android 10 or newer and a Vulkan-capable GPU. You must own Minecraft: Java Edition; the game prepares its required files from your own account or installation.")
                Button(onClick = {
                    when {
                        Build.VERSION.SDK_INT < 29 -> {
                            Toast.makeText(context, "Horizon 26.4.1 requires Android 10 or newer.", Toast.LENGTH_LONG).show()
                        }
                        Build.SUPPORTED_ABIS.none { it == "arm64-v8a" } -> {
                            Toast.makeText(context, "This Horizon build requires a 64-bit ARM device.", Toast.LENGTH_LONG).show()
                        }
                        !context.packageManager.hasSystemFeature(
                            PackageManager.FEATURE_VULKAN_HARDWARE_VERSION,
                            0x401000
                        ) -> {
                            Toast.makeText(context, "Horizon requires Vulkan 1.1 support on this device.", Toast.LENGTH_LONG).show()
                        }
                        else -> context.startActivity(Intent(context, HorizonActivity::class.java))
                    }
                }) {
                    Text("Open Horizon 26.4.1")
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
