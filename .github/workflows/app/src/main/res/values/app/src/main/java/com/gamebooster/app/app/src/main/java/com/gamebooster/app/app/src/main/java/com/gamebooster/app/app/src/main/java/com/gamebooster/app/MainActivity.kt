package com.gamebooster.app

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) { BoosterScreen() }
            }
        }
    }
}

@Composable
fun BoosterScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var info by remember { mutableStateOf(DeviceReader.read(ctx)) }
    var dndGranted by remember { mutableStateOf(Booster.hasDndAccess(ctx)) }
    var overlayGranted by remember { mutableStateOf(Booster.hasOverlay(ctx)) }
    var active by remember { mutableStateOf(Booster.isGameModeActive(ctx)) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val apps = remember { Booster.launchableApps(ctx) }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                dndGranted = Booster.hasDndAccess(ctx)
                overlayGranted = Booster.hasOverlay(ctx)
                active = Booster.isGameModeActive(ctx)
                info = DeviceReader.read(ctx)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    fun startGameMode(keepPackage: String?, launchPackage: String?) {
        if (busy) return
        scope.launch {
            busy = true
            val lines = mutableListOf<String>()

            lines += if (Booster.enableSilence(ctx)) "✔ Notificaciones silenciadas"
            else "✖ Falta el permiso de No molestar"

            if (Booster.hasOverlay(ctx)) {
                ContextCompat.startForegroundService(ctx, Intent(ctx, FpsOverlayService::class.java))
                lines += "✔ Contador de FPS activo"
            } else {
                lines += "✖ Falta el permiso de superposición"
            }

            val freed = Booster.freeMemory(ctx, keepPackage)
            lines += "✔ RAM liberada: $freed MB"

            Booster.setGameMode(ctx, true)
            active = true
            info = DeviceReader.read(ctx)
            message = lines.joinToString("\n")
            busy = false

            launchPackage?.let { pkg ->
                ctx.packageManager.getLaunchIntentForPackage(pkg)?.let { ctx.startActivity(it) }
            }
        }
    }

    fun stopGameMode() {
        Booster.restoreSilence(ctx)
        ctx.stopService(Intent(ctx, FpsOverlayService::class.java))
        Booster.setGameMode(ctx, false)
        active = false
        message = "Modo juego desactivado. Notificaciones restauradas."
    }

    fun optimizeNow() {
        if (busy) return
        scope.launch {
            busy = true
            val freed = Booster.freeMemory(ctx)
            val cache = Booster.cleanOwnCache(ctx)
            info = DeviceReader.read(ctx)
            message = "RAM liberada: $freed MB\nCaché propia limpiada: $cache MB"
            busy = false
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Game Booster", style = MaterialTheme.typography.headlineMedium)
        }

        item {
            SectionCard("Mi equipo") {
                InfoRow("Modelo", info.model)
                InfoRow("Sistema", info.android)
                InfoRow("Procesador", info.chip)
                InfoRow("Núcleos / ABI", "${info.cores} / ${info.abi}")
                InfoRow("RAM", "${info.ramFreeMb} MB libres de ${info.ramTotalMb} MB")
                InfoRow(
                    "Almacenamiento",
                    "%.1f GB libres de %.1f GB".format(info.storageFreeGb, info.storageTotalGb)
                )
                InfoRow(
                    "Batería",
                    "${info.batteryPct}%" + if (info.charging) " (cargando)" else ""
                )
                InfoRow("Temp. batería", "%.1f °C".format(info.batteryTempC))
                InfoRow("Pantalla", "%.0f Hz".format(info.refreshRateHz))
            }
        }

        item {
            SectionCard("Permisos") {
                PermissionRow("No molestar (silenciar)", dndGranted) {
                    ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                }
                PermissionRow("Mostrar sobre otras apps (FPS)", overlayGranted) {
                    ctx.startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${ctx.packageName}")
                        )
                    )
                }
            }
        }

        item {
            SectionCard("Modo juego") {
                Text(
                    "Silencia notificaciones, muestra los FPS y libera RAM.",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (active) {
                    Button(onClick = { stopGameMode() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Desactivar modo juego")
                    }
                } else {
                    Button(
                        onClick = { startGameMode(null, null) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (busy) "Optimizando…" else "Activar modo juego") }
                }
                OutlinedButton(
                    onClick = { optimizeNow() },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Optimizar ahora (liberar RAM)") }
                if (message.isNotEmpty()) Text(message)
            }
        }

        item {
            Text("Jugar con boost", style = MaterialTheme.typography.titleMedium)
        }

        items(apps, key = { it.pkg }) { app ->
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        app.label + if (app.isGame) "  🎮" else "",
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = { startGameMode(app.pkg, app.pkg) },
                        enabled = !busy
                    ) { Text("Jugar") }
                }
            }
        }
    }
}

@Composable
private fun SectionC
