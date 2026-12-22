package dev.school.warpproxy

import android.app.Activity
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.amnezia.awg.config.Config

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { App() } } }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { SecureStore(ctx) }
    val status by ProxyState.status.collectAsState()
    val log by ProxyState.log.collectAsState()
    var configImported by remember { mutableStateOf(store.hasConfig()) }
    var importing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var startAfterPermission by remember { mutableStateOf(false) }

    val vpnPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && startAfterPermission) {
            startAfterPermission = false
            ContextCompat.startForegroundService(
                ctx,
                Intent(ctx, ProxyService::class.java).setAction(ProxyService.ACTION_START),
            )
        } else {
            startAfterPermission = false
            error = "Для запуска AWG требуется разрешение Android VPN."
        }
    }

    val requestVpnPermission = {
        val prepareIntent = VpnService.prepare(ctx)
        if (prepareIntent == null) {
            ContextCompat.startForegroundService(
                ctx,
                Intent(ctx, ProxyService::class.java).setAction(ProxyService.ACTION_START),
            )
        } else {
            startAfterPermission = true
            vpnPermission.launch(prepareIntent)
        }
    }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        requestVpnPermission()
    }

    val startVpn = {
        if (
            Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            requestVpnPermission()
        }
    }

    val configPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                importing = true
                error = null
                try {
                    val config = withContext(Dispatchers.IO) {
                        val bytes = ctx.contentResolver.openInputStream(uri)
                            ?.use { it.readBytes() }
                            ?: throw IllegalStateException("Не удалось открыть выбранный файл.")
                        require(bytes.isNotEmpty() && bytes.size <= MAX_CONFIG_BYTES) {
                            "Размер AWG-конфига должен быть от 1 байта до 1 МБ."
                        }
                        Config.parse(bytes.inputStream())
                        bytes
                    }
                    withContext(Dispatchers.IO) { store.saveConfig(config) }
                    configImported = true
                } catch (e: Exception) {
                    error = e.message ?: "Не удалось импортировать AWG-конфиг."
                } finally {
                    importing = false
                }
            }
        }
    }

    val running = status is Status.Running || status is Status.Starting
    val statusText = when (val current = status) {
        Status.Stopped -> "Остановлено"
        Status.Starting -> "Запуск AWG…"
        Status.Running -> "AWG 3.1 активен"
        is Status.Error -> "Ошибка: ${current.message}"
    }

    Column(
        Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("AWG 3.1 VPN", style = MaterialTheme.typography.headlineSmall)
        Text(statusText, style = MaterialTheme.typography.titleMedium)
        Text(
            if (configImported) "Конфигурация AWG загружена и зашифрована."
            else "Импортируйте конфигурацию AmneziaWG (.conf).",
        )

        OutlinedButton(
            modifier = Modifier.fillMaxWidth(),
            enabled = !importing && !running,
            onClick = { configPicker.launch(arrayOf("*/*")) },
        ) {
            Text(if (importing) "Импорт…" else "Импортировать AWG-конфиг")
        }

        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = running || configImported,
            onClick = {
                error = null
                if (running) {
                    ctx.startService(
                        Intent(ctx, ProxyService::class.java).setAction(ProxyService.ACTION_STOP),
                    )
                } else {
                    startVpn()
                }
            },
        ) {
            Text(if (running) "Остановить VPN" else "Подключить")
        }

        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (log.isNotEmpty()) {
            Text("Состояние", style = MaterialTheme.typography.titleSmall)
            Text(log.takeLast(10).joinToString("\n"), style = MaterialTheme.typography.bodySmall)
        }
    }
}

private const val MAX_CONFIG_BYTES = 1024 * 1024
