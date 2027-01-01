package com.movtery.zalithlauncher.ui.screens.content

import android.content.Intent
import android.os.Build
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lukagejak.horizon.HorizonActivity
import com.lukagejak.horizon.Horizon263Activity
import com.movtery.zalithlauncher.game.account.AccountsManager
import com.movtery.zalithlauncher.game.account.isMicrosoftAccount
import com.movtery.zalithlauncher.game.download.rust.RustGameDownloader
import kotlinx.coroutines.launch

@Composable
fun RustEditionScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentAccount by AccountsManager.currentAccountFlow.collectAsStateWithLifecycle()
    var selectedVersion by remember { mutableStateOf("26.4.1") }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var progressText by remember { mutableStateOf("") }
    var downloadedVersion by remember { mutableStateOf("") }
    val alreadyDownloaded = remember(selectedVersion, downloadedVersion) {
        downloadedVersion == selectedVersion || RustGameDownloader.isDownloaded(context, selectedVersion)
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Minecraft Rust Edition", style = MaterialTheme.typography.headlineMedium)
        Text("Choose an official Rust version. Each version keeps its own game files and Horizon data.")

        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Minecraft version", style = MaterialTheme.typography.titleMedium)
                listOf("26.4.1", "26.3").forEach { version ->
                    Row {
                        RadioButton(
                            selected = selectedVersion == version,
                            onClick = { if (!downloading) selectedVersion = version }
                        )
                        Text(version, modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }
        }

        Card {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Official game files", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (alreadyDownloaded) "Minecraft $selectedVersion is downloaded and verified."
                    else "Downloads the client, server, libraries and assets from official Mojang metadata. SHA-1 checks are applied and partial downloads can resume."
                )
                if (downloading) {
                    LinearProgressIndicator(progress = { progress })
                    Text(progressText, style = MaterialTheme.typography.bodySmall)
                } else if (!alreadyDownloaded) {
                    Text(
                        "A Microsoft account that owns Minecraft: Java Edition is required for a new download. An offline account can use files already downloaded.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Button(
                    enabled = !downloading && !alreadyDownloaded,
                    onClick = {
                        if (currentAccount?.isMicrosoftAccount() != true) {
                            Toast.makeText(
                                context,
                                "Sign in with the Microsoft account that owns Minecraft: Java Edition to download these files.",
                                Toast.LENGTH_LONG
                            ).show()
                            return@Button
                        }
                        scope.launch {
                            downloading = true
                            progress = 0f
                            progressText = "Starting download…"
                            try {
                                RustGameDownloader.download(context, selectedVersion) { value, message ->
                                    progress = value
                                    progressText = message
                                }
                                downloadedVersion = selectedVersion
                                progressText = "Download and verification complete."
                            } catch (e: Exception) {
                                Toast.makeText(
                                    context,
                                    e.message ?: "Rust edition download failed.",
                                    Toast.LENGTH_LONG
                                ).show()
                                progressText = e.message ?: "Download failed."
                            } finally {
                                downloading = false
                            }
                        }
                    }
                ) {
                    Text(if (alreadyDownloaded) "Downloaded" else "Download $selectedVersion")
                }

                Button(
                    enabled = !downloading && alreadyDownloaded,
                    onClick = {
                        when {
                            Build.VERSION.SDK_INT < 29 -> {
                                Toast.makeText(context, "Horizon requires Android 10 or newer.", Toast.LENGTH_LONG).show()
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
                            else -> {
                                val activity = if (selectedVersion == "26.3") {
                                    Horizon263Activity::class.java
                                } else {
                                    HorizonActivity::class.java
                                }
                                context.startActivity(Intent(context, activity))
                            }
                        }
                    }
                ) {
                    Text("Open Horizon $selectedVersion")
                }
            }
        }

        Text(
            "After opening Horizon, choose Install to prepare the verified files, then Play. The native game runs offline single-player in this build.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
