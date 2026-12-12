package ru.tvCleaner.style.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.tvCleaner.style.adb.AdbTvClient
import ru.tvCleaner.style.backup.RestoreManager
import ru.tvCleaner.style.compat.CompatibilityEngine
import ru.tvCleaner.style.data.Registry
import ru.tvCleaner.style.model.CompatibilityResult
import ru.tvCleaner.style.model.CompatibilityStatus
import ru.tvCleaner.style.model.TvIdentity
import ru.tvCleaner.style.model.TvProfile
import ru.tvCleaner.style.model.TvTheme

private enum class Screen { HOME, CONNECT, UNSUPPORTED, MENU, PLAN, THEMES, DESIGN, RESTORE, SETTINGS }

private val TvDark = darkColorScheme(
    primary = Color(0xFF82B1FF),
    background = Color(0xFF101418),
    surface = Color(0xFF1A2027),
    onBackground = Color(0xFFE8EEF4),
    onSurface = Color(0xFFE8EEF4)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = TvDark) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppRoot()
                }
            }
        }
    }
}

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val client = remember { AdbTvClient(context.applicationContext) }
    val restoreManager = remember { RestoreManager(context.applicationContext) }

    var screen by remember { mutableStateOf(Screen.HOME) }
    var profiles by remember { mutableStateOf<List<TvProfile>>(emptyList()) }
    var themes by remember { mutableStateOf<List<TvTheme>>(emptyList()) }
    var identity by remember { mutableStateOf<TvIdentity?>(null) }
    var compat by remember { mutableStateOf<CompatibilityResult?>(null) }
    var connected by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var upstreamCommit by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            profiles = Registry.loadProfiles(context)
            themes = Registry.loadThemes(context)
            upstreamCommit = Registry.sourceCommit(context)
        }
    }

    fun toast(text: String) =
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun checkCompatibility(id: TvIdentity): CompatibilityResult =
        CompatibilityEngine.evaluate(id, profiles)

    fun connectTo(host: String, port: Int, onDone: (String?) -> Unit) {
        busy = true
        scope.launch {
            try {
                client.connect(host, port)
                val id = client.readIdentity()
                identity = id
                connected = true
                val result = withContext(Dispatchers.Default) { checkCompatibility(id) }
                compat = result
                busy = false
                if (result.isSupported) {
                    screen = Screen.MENU
                    onDone(null)
                } else {
                    screen = Screen.UNSUPPORTED
                    onDone(null)
                }
            } catch (e: Exception) {
                busy = false
                connected = false
                onDone("Не удалось подключиться: ${e.message ?: e.javaClass.simpleName}. " +
                    "Проверьте, что на ТВ включена отладка по сети и вы разрешили подключение с этого телефона.")
            }
        }
    }

    fun recheck() {
        val id = identity
        if (id == null) { screen = Screen.CONNECT; return }
        busy = true
        scope.launch {
            try {
                val fresh = client.readIdentity()
                identity = fresh
                val result = withContext(Dispatchers.Default) { checkCompatibility(fresh) }
                compat = result
                screen = if (result.isSupported) Screen.MENU else Screen.UNSUPPORTED
            } catch (e: Exception) {
                toast("Ошибка повторной проверки: ${e.message}")
            } finally { busy = false }
        }
    }

    fun disconnect() {
        scope.launch(Dispatchers.IO) { runCatching { client.close() } }
        connected = false
        identity = null
        compat = null
        screen = Screen.HOME
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text(
            "TV Cleaner & Style",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        if (connected && identity != null) {
            Text(
                "ТВ: ${identity!!.model} · Android ${identity!!.release ?: "?"}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(12.dp))

        when (screen) {
            Screen.HOME -> HomeScreen(
                supported = compat?.isSupported == true,
                onConnect = { screen = Screen.CONNECT },
                onMenu = { screen = Screen.MENU },
                onSettings = { screen = Screen.SETTINGS }
            )
            Screen.CONNECT -> ConnectScreen(
                busy = busy,
                connected = connected,
                onConnect = { host, port, done -> connectTo(host, port, done) },
                onBack = { screen = Screen.HOME },
                onMenu = { screen = Screen.MENU }
            )
            Screen.UNSUPPORTED -> UnsupportedScreen(
                result = compat,
                busy = busy,
                onRetry = { recheck() },
                onDisconnect = { disconnect() },
                onBackHome = { screen = Screen.HOME }
            )
            Screen.MENU -> MenuScreen(
                identity = identity,
                result = compat,
                onPlan = { screen = Screen.PLAN },
                onThemes = { screen = Screen.THEMES },
                onDesign = { screen = Screen.DESIGN },
                onRestore = { screen = Screen.RESTORE },
                onDisconnect = { disconnect() },
                onBack = { screen = Screen.HOME }
            )
            Screen.PLAN -> PlanScreen(
                client = client,
                restoreManager = restoreManager,
                profile = compat?.profile,
                identity = identity,
                profiles = profiles,
                onBack = { screen = Screen.MENU }
            )
            Screen.THEMES -> ThemesScreen(
                client = client,
                context = context,
                themes = themes,
                supported = compat?.isSupported == true,
                connected = connected,
                identity = identity,
                profiles = profiles,
                onBack = { screen = Screen.MENU }
            )
            Screen.DESIGN -> DesignScreen(
                client = client,
                context = context,
                connected = connected,
                supported = compat?.isSupported == true,
                onBack = { screen = Screen.MENU }
            )
            Screen.RESTORE -> RestoreScreen(
                client = client,
                restoreManager = restoreManager,
                connected = connected,
                onBack = { screen = Screen.MENU }
            )
            Screen.SETTINGS -> SettingsScreen(
                client = client,
                context = context,
                profilesCount = profiles.size,
                fullCount = profiles.count { it.compatibilityStatus == "FULL_SUPPORTED" },
                reviewCount = profiles.count { it.compatibilityStatus == "REVIEW_REQUIRED" },
                themesCount = themes.size,
                upstreamCommit = upstreamCommit,
                onBack = { screen = Screen.HOME },
                onWipe = { disconnect() }
            )
        }
    }
}

@Composable
private fun HomeScreen(
    supported: Boolean,
    onConnect: () -> Unit,
    onMenu: () -> Unit,
    onSettings: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Очистка и оформление Android TV / Google TV по локальной сети", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Приложение находит ваш телевизор по Wi-Fi, проверяет точную модель и прошивку по встроенной базе, " +
                        "и только при полном совпадении предлагает безопасную обратимую очистку и смену домашнего экрана. " +
                        "Без аккаунтов, рекламы и облака: всё работает офлайн в вашей сети."
                )
            }
        }
        Button(onClick = onConnect, modifier = Modifier.fillMaxWidth()) {
            Text("Подключить телевизор")
        }
        if (supported) {
            OutlinedButton(onClick = onMenu, modifier = Modifier.fillMaxWidth()) {
                Text("Открыть меню поддерживаемого ТВ")
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Как подготовить ТВ", fontWeight = FontWeight.SemiBold)
                Text("1. Подключите телефон и ТВ к одной Wi-Fi-сети.")
                Text("2. На ТВ включите режим разработчика и «Отладка по сети» (Network debugging).")
                Text("3. Нажмите «Подключить телевизор» и разрешите подключение с телефона на экране ТВ.")
                Text("Если точного профиля для вашей прошивки нет, приложение честно заблокирует изменения — это защита вашего ТВ, а не ошибка.")
            }
        }
        OutlinedButton(onClick = onSettings, modifier = Modifier.fillMaxWidth()) {
            Text("Настройки и информация")
        }
    }
}

@Composable
private fun ConnectScreen(
    busy: Boolean,
    connected: Boolean,
    onConnect: (String, Int, (String?) -> Unit) -> Unit,
    onBack: () -> Unit,
    onMenu: () -> Unit
) {
    val context = LocalContext.current
    var ip by remember { mutableStateOf("") }
    var portText by remember { mutableStateOf("5555") }
    var error by remember { mutableStateOf<String?>(null) }
    val found = remember { mutableStateListOf<Pair<String, Int>>() }

    DisposableEffect(Unit) {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val lock = wifi.createMulticastLock("ru.tvCleaner.style.nsd").apply {
            setReferenceCounted(false); acquire()
        }
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()
        fun startDiscovery(serviceType: String) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onStartDiscoveryFailed(serviceType: String?, e: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String?, e: Int) {}
                override fun onDiscoveryStarted(serviceType: String?) {}
                override fun onDiscoveryStopped(serviceType: String?) {}
                override fun onServiceFound(info: NsdServiceInfo) {
                    try {
                        nsd.resolveService(info, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo?, e: Int) {}
                            override fun onServiceResolved(info: NsdServiceInfo) {
                                val host = info.host?.hostAddress ?: return
                                val p = info.port
                                if (found.none { it.first == host && it.second == p }) {
                                    found.add(host to p)
                                }
                            }
                        })
                    } catch (_: Exception) {}
                }
                override fun onServiceLost(info: NsdServiceInfo?) {}
            }
            listeners.add(listener)
            try { nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener) } catch (_: Exception) {}
        }
        startDiscovery("_adb-tls-connect._tcp")
        startDiscovery("_adb._tcp")
        onDispose {
            listeners.forEach { try { nsd.stopServiceDiscovery(it) } catch (_: Exception) {} }
            try { lock.release() } catch (_: Exception) {}
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Подключение к ТВ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Найденные по сети телевизоры (автопоиск работает, пока экран открыт):")
        if (found.isEmpty()) {
            Text("Пока ничего не найдено. Можно ввести адрес вручную ниже — например, IP телевизора из его настроек сети.")
        }
        found.forEach { (host, p) ->
            OutlinedButton(onClick = { ip = host; portText = p.toString() }, modifier = Modifier.fillMaxWidth()) {
                Text("$host:$p — использовать")
            }
        }
        OutlinedTextField(
            value = ip, onValueChange = { ip = it },
            label = { Text("IP-адрес ТВ") }, modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        OutlinedTextField(
            value = portText, onValueChange = { portText = it.filter { c -> c.isDigit() } },
            label = { Text("Порт ADB") }, modifier = Modifier.fillMaxWidth(), singleLine = true
        )
        Button(
            onClick = {
                error = null
                val p = portText.toIntOrNull()
                if (ip.isBlank() || p == null) {
                    error = "Укажите IP-адрес и порт."
                } else {
                    onConnect(ip.trim(), p) { err -> error = err }
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (busy) "Подключаюсь…" else "Подключиться и проверить совместимость")
        }
        if (error != null) {
            Card(Modifier.fillMaxWidth()) { Text(error!!, Modifier.padding(12.dp)) }
        }
        if (connected) {
            OutlinedButton(onClick = onMenu, modifier = Modifier.fillMaxWidth()) {
                Text("ТВ уже подключён — открыть меню")
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Сопряжение по коду (Wireless debugging pairing)", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Честно: в этой версии сопряжение по 6-значному коду не реализовано — библиотека dadb 2.0.0 его не поддерживает, " +
                        "и мы не будем показывать фальшивую кнопку. Используйте обычную сетевую отладку: включите её на ТВ " +
                        "и разрешите подключение с телефона."
                )
            }
        }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Назад") }
    }
}

@Composable
private fun UnsupportedScreen(
    result: CompatibilityResult?,
    busy: Boolean,
    onRetry: () -> Unit,
    onDisconnect: () -> Unit,
    onBackHome: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Это ТВ не поддерживается", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(result?.messageRu ?: "Нет точного профиля для этого ТВ.")
                Spacer(Modifier.height(8.dp))
                Text("Статус проверки: ${result?.status?.name ?: "—"}")
                result?.identity?.let { id ->
                    Spacer(Modifier.height(8.dp))
                    Text("${id.manufacturer} ${id.model} · сборка ${id.displayId}")
                }
            }
        }
        Text(
            "Мы не нашли точного совпадения модели и прошивки в нашей базе. Чтобы случайно не сломать ваш телевизор, " +
                "все изменения заблокированы. Вы всё ещё можете посмотреть наш каталог тем на домашнем экране, " +
                "но мы рекомендуем не продолжать."
        )
        Button(onClick = onRetry, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "Проверяю…" else "Повторить проверку")
        }
        OutlinedButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) {
            Text("Отключиться")
        }
        OutlinedButton(
            onClick = {
                val info = result?.identity?.techInfo() ?: "Нет данных"
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("TV info", info))
                Toast.makeText(context, "Техническая информация скопирована", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Копировать техническую информацию") }
        OutlinedButton(onClick = onBackHome, modifier = Modifier.fillMaxWidth()) { Text("На главный экран") }
    }
}

@Composable
private fun MenuScreen(
    identity: TvIdentity?,
    result: CompatibilityResult?,
    onPlan: () -> Unit,
    onThemes: () -> Unit,
    onDesign: () -> Unit,
    onRestore: () -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Поддерживаемое ТВ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Модель: ${identity?.model ?: "—"}")
                Text("Производитель: ${identity?.manufacturer ?: "—"}")
                Text("Прошивка: ${identity?.displayId ?: "—"} (Android ${identity?.release ?: "?"})")
                Text("Профиль: ${result?.profile?.tvText ?: "—"}")
                Text("Статус: FULL_SUPPORTED")
            }
        }
        Button(onClick = onPlan, modifier = Modifier.fillMaxWidth()) { Text("План очистки") }
        Button(onClick = onThemes, modifier = Modifier.fillMaxWidth()) { Text("Готовые темы (35)") }
        Button(onClick = onDesign, modifier = Modifier.fillMaxWidth()) { Text("Мой дизайн домашнего экрана") }
        OutlinedButton(onClick = onRestore, modifier = Modifier.fillMaxWidth()) { Text("Точки восстановления") }
        OutlinedButton(onClick = onDisconnect, modifier = Modifier.fillMaxWidth()) { Text("Отключиться от ТВ") }
        OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("На главный экран") }
    }
}
