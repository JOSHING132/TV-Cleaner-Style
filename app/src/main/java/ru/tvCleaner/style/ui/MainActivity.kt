package ru.tvCleaner.style.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.tvCleaner.style.adb.AdbTvClient
import ru.tvCleaner.style.adb.DeviceNames
import ru.tvCleaner.style.backup.RestoreManager
import ru.tvCleaner.style.compat.CompatibilityEngine
import ru.tvCleaner.style.data.CatalogUpdater
import ru.tvCleaner.style.data.Registry
import ru.tvCleaner.style.model.CompatibilityResult
import ru.tvCleaner.style.model.CompatibilityStatus
import ru.tvCleaner.style.model.TvIdentity
import ru.tvCleaner.style.model.TvProfile
import ru.tvCleaner.style.model.TvTheme
import ru.tvCleaner.style.model.TvStyle

private enum class Screen { HOME, CONNECT, UNSUPPORTED, MENU, TV_STYLES, MODELS, PLAN, THEMES, DESIGN, RESTORE, SETTINGS, HELP }

private val AccentBlue = Color(0xFF4F8CFF)
private val AccentMint = Color(0xFF64E3C3)
private val AccentViolet = Color(0xFF9D7BFF)
private val TextMuted = Color(0xFF9FB0C9)
private val GlassBg = Color(0xB3121B2E)
private val GlassStroke = Color(0x26FFFFFF)

private val TvDark = darkColorScheme(
    primary = AccentBlue,
    secondary = AccentMint,
    background = Color(0xFF05070D),
    surface = Color(0xFF101827),
    onBackground = Color(0xFFF2F6FC),
    onSurface = Color(0xFFF2F6FC),
    onPrimary = Color.White,
    error = Color(0xFFFF8A8A)
)

private val TvShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private enum class Appearance { APPLE, ANIME, AURORA, MINIMAL }

private val AnimeDark = darkColorScheme(
    primary = Color(0xFFFF6EC7),
    secondary = Color(0xFF5EEAD4),
    background = Color(0xFF12060F),
    surface = Color(0xFF2A1530),
    onBackground = Color(0xFFFFF0FA),
    onSurface = Color(0xFFFFF0FA),
    onPrimary = Color.White,
    error = Color(0xFFFF8A8A)
)

private val AuroraDark = darkColorScheme(
    primary = Color(0xFF2DD4BF),
    secondary = Color(0xFF7DD3FC),
    background = Color(0xFF02141B),
    surface = Color(0xFF0B242B),
    onBackground = Color(0xFFEFFCFF),
    onSurface = Color(0xFFEFFCFF),
    onPrimary = Color(0xFF022C2B),
    error = Color(0xFFFF8A8A)
)

private val MinimalDark = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    secondary = Color(0xFFA3A3A3),
    background = Color(0xFF000000),
    surface = Color(0xFF0A0A0A),
    onBackground = Color(0xFFFFFFFF),
    onSurface = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF000000),
    error = Color(0xFFFF8A8A)
)

private data class LastTv(val host: String, val port: Int, val mode: String)

private fun loadLast(context: Context): LastTv? {
    val p = context.getSharedPreferences("tv_cleaner", Context.MODE_PRIVATE)
    val host = p.getString("last_host", null) ?: return null
    val port = p.getInt("last_port", 0)
    val mode = p.getString("last_mode", "plain") ?: "plain"
    if (host.isBlank() || port <= 0) return null
    return LastTv(host, port, mode)
}

private fun saveLast(context: Context, host: String, port: Int, mode: String) {
    context.getSharedPreferences("tv_cleaner", Context.MODE_PRIVATE).edit()
        .putString("last_host", host).putInt("last_port", port).putString("last_mode", mode).apply()
}

private fun clearLast(context: Context) {
    context.getSharedPreferences("tv_cleaner", Context.MODE_PRIVATE).edit().clear().apply()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var appearance by remember {
                mutableStateOf(runCatching {
                    Appearance.valueOf(
                        getSharedPreferences("tv_cleaner", MODE_PRIVATE).getString("appearance", "APPLE") ?: "APPLE"
                    )
                }.getOrDefault(Appearance.APPLE))
            }
            MaterialTheme(
                colorScheme = when (appearance) {
                    Appearance.APPLE -> TvDark
                    Appearance.ANIME -> AnimeDark
                    Appearance.AURORA -> AuroraDark
                    Appearance.MINIMAL -> MinimalDark
                },
                shapes = TvShapes
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AppRoot(
                        appearance = appearance,
                        onAppearance = { mode ->
                            appearance = mode
                            getSharedPreferences("tv_cleaner", MODE_PRIVATE).edit()
                                .putString("appearance", mode.name).apply()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppRoot(appearance: Appearance, onAppearance: (Appearance) -> Unit) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val client = remember { AdbTvClient(context.applicationContext) }
    val restoreManager = remember { RestoreManager(context.applicationContext) }

    var screen by remember { mutableStateOf(Screen.HOME) }
    var profiles by remember { mutableStateOf<List<TvProfile>>(emptyList()) }
    var themes by remember { mutableStateOf<List<TvTheme>>(emptyList()) }
    var tvStyles by remember { mutableStateOf<List<TvStyle>>(emptyList()) }
    var identity by remember { mutableStateOf<TvIdentity?>(null) }
    var compat by remember { mutableStateOf<CompatibilityResult?>(null) }
    var connected by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var upstreamCommit by remember { mutableStateOf("") }
    var catalogMeta by remember { mutableStateOf(CatalogUpdater.currentMeta(context.applicationContext)) }
    var catalogSourceLabel by remember { mutableStateOf(Registry.catalogSource(context.applicationContext)) }
    var updateState by remember { mutableStateOf("") }
    var updating by remember { mutableStateOf(false) }
    var autoStatus by remember { mutableStateOf<String?>(null) }
    var lastTv by remember { mutableStateOf(loadLast(context)) }

    fun toast(text: String) =
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun connectJob(host: String, port: Int, tls: Boolean, timeoutMs: Int = 8000, done: (String?) -> Unit) {
        busy = true
        scope.launch {
            try {
                if (tls) client.connectTls(host, port) else client.connect(host, port, timeoutMs)
                val id = client.readIdentity()
                identity = id
                DeviceNames.remember(context, host, "${id.manufacturer} ${id.model}")
                connected = true
                val result = withContext(Dispatchers.Default) { CompatibilityEngine.evaluate(id, profiles) }
                compat = result
                val mode = if (tls) "tls" else "plain"
                saveLast(context, host.trim(), port, mode)
                lastTv = LastTv(host.trim(), port, mode)
                busy = false
                screen = if (result.isSupported) Screen.MENU else Screen.UNSUPPORTED
                done(null)
            } catch (e: Exception) {
                busy = false
                connected = false
                identity = null
                compat = null
                done("Не удалось подключиться: ${e.message ?: e.javaClass.simpleName}. " +
                    "Проверьте: телефон и ТВ в одной Wi-Fi-сети, на ТВ включена беспроводная отладка, " +
                    "а при обычном подключении вы разрешили доступ с этого телефона на экране ТВ.")
            }
        }
    }

    fun pairJob(host: String, pairPort: Int, code: String, connectPort: Int?, done: (String?) -> Unit) {
        busy = true
        scope.launch {
            try {
                val guid = withContext(Dispatchers.IO) { client.pair(host.trim(), pairPort, code.trim()) }
                context.getSharedPreferences("tv_cleaner", Context.MODE_PRIVATE).edit()
                    .putString("device_guid", guid).apply()
                busy = false
                if (connectPort != null) {
                    connectJob(host.trim(), connectPort, tls = true, done = done)
                } else {
                    done("Связывание по коду выполнено: ТВ запомнил этот телефон. " +
                        "Теперь укажите порт подключения с экрана ТВ (вторая строка на экране беспроводной отладки) " +
                        "и нажмите «Подключиться беспроводно» во вкладке «Вручную» или в автопоиске.")
                }
            } catch (e: Exception) {
                busy = false
                connected = false
                done("Связывание не удалось: ${e.message ?: e.javaClass.simpleName}. " +
                    "Код живёт недолго — откройте новое окно сопряжения на ТВ и попробуйте ещё раз. " +
                    "Проверьте IP, порт сопряжения и что телефон и ТВ в одной Wi-Fi-сети.")
            }
        }
    }

    /** Подхватывает новую базу: мета, профили и пересчёт совместимости подключённого ТВ. */
    suspend fun applyCatalogUpdate(meta: CatalogUpdater.CatalogMeta) {
        catalogMeta = meta
        catalogSourceLabel = Registry.catalogSource(context)
        val refreshed = withContext(Dispatchers.IO) { Registry.loadProfiles(context) }
        profiles = refreshed
        val id = identity
        if (id != null) {
            compat = withContext(Dispatchers.Default) { CompatibilityEngine.evaluate(id, refreshed) }
        }
    }

    LaunchedEffect(Unit) {
        val loadedProfiles = withContext(Dispatchers.IO) {
            val p = Registry.loadProfiles(context)
            val t = Registry.loadThemes(context)
            val c = Registry.sourceCommit(context)
            Triple(p, t, c)
        }
        profiles = loadedProfiles.first
        themes = loadedProfiles.second
        upstreamCommit = loadedProfiles.third
        tvStyles = withContext(Dispatchers.IO) { Registry.loadTvStyles(context) }

        val last = loadLast(context)
        if (last != null && !connected) {
            autoStatus = "Автоподключение к ${last.host}…"
            busy = true
            try {
                if (last.mode == "tls") client.connectTls(last.host, last.port)
                else client.connect(last.host, last.port, 6000)
                val id = client.readIdentity()
                identity = id
                DeviceNames.remember(context, last.host, "${id.manufacturer} ${id.model}")
                connected = true
                val result = withContext(Dispatchers.Default) {
                    CompatibilityEngine.evaluate(id, loadedLoadedProfiles(loadedProfiles.first))
                }
                compat = result
                screen = if (result.isSupported) Screen.MENU else Screen.UNSUPPORTED
                autoStatus = null
            } catch (e: Exception) {
                connected = false
                identity = null
                compat = null
                autoStatus = "Не удалось автоматически подключиться к последнему ТВ (${last.host}). " +
                    "Нажмите «Подключить телевизор» — возможно, ТВ выключен или изменил адрес."
            } finally { busy = false }
        }

        // Тихая проверка каталога: ошибки не показываем — их видно только по кнопке в настройках.
        val update = CatalogUpdater.checkForUpdates(context, force = false)
        if (update is CatalogUpdater.UpdateResult.UPDATED) applyCatalogUpdate(update.meta)
    }

    fun recheck() {
        val id = identity
        if (id == null) { screen = Screen.CONNECT; return }
        busy = true
        scope.launch {
            try {
                val fresh = client.readIdentity()
                identity = fresh
                val result = withContext(Dispatchers.Default) { CompatibilityEngine.evaluate(fresh, profiles) }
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
        autoStatus = null
        screen = Screen.HOME
    }

    Box(
        modifier = Modifier.fillMaxSize()
            .background(Brush.verticalGradient(when (appearance) {
                Appearance.APPLE -> listOf(Color(0xFF070C16), Color(0xFF0A1220), Color(0xFF04060B))
                Appearance.ANIME -> listOf(Color(0xFF1B0A24), Color(0xFF2A1238), Color(0xFF0B0512))
                Appearance.AURORA -> listOf(Color(0xFF02141B), Color(0xFF062530), Color(0xFF020A10))
                Appearance.MINIMAL -> listOf(Color(0xFF000000), Color(0xFF050505), Color(0xFF000000))
            }))
    ) {
        Box(
            modifier = Modifier.size(300.dp).align(Alignment.TopEnd)
                .background(Brush.radialGradient(listOf((when (appearance) { Appearance.ANIME -> Color(0x2EFF6EC7); Appearance.MINIMAL -> Color(0x14FFFFFF); else -> Color(0x2E4F8CFF) }), Color.Transparent)), CircleShape)
        )
        Box(
            modifier = Modifier.size(340.dp).align(Alignment.BottomStart)
                .background(Brush.radialGradient(listOf((when (appearance) { Appearance.ANIME -> Color(0x1FFF6EC7); Appearance.MINIMAL -> Color(0x0AFFFFFF); Appearance.AURORA -> Color(0x1F2DD4BF); else -> Color(0x1F64E3C3) }), Color.Transparent)), CircleShape)
        )
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(16.dp))
                        .background(Brush.linearGradient(listOf(AccentBlue, AccentViolet))),
                    contentAlignment = Alignment.Center
                ) {
                    Text("TV", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                }
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("TV Cleaner & Style", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("чистка • темы • дизайн", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
                StatusPill(connected = connected, busy = busy, autoStatus = autoStatus)
            }
            if (connected && identity != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "${identity!!.manufacturer} ${identity!!.model} · Android ${identity!!.release ?: "?"}",
                    style = MaterialTheme.typography.bodyMedium, color = AccentMint
                )
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxSize()) {
                when (screen) {
                    Screen.HOME -> HomeScreen(
                        supported = compat?.isSupported == true,
                        connected = connected,
                        autoStatus = autoStatus,
                        lastHost = lastTv?.host,
                        busy = busy,
                        onConnect = { screen = Screen.CONNECT },
                        onMenu = { screen = Screen.MENU },
                        onHelp = { screen = Screen.HELP },
                        onSettings = { screen = Screen.SETTINGS },
                        appearance = appearance,
                        onAppearance = onAppearance
                    )
                    Screen.CONNECT -> ConnectScreen(
                        busy = busy,
                        connected = connected,
                        onConnectPlain = { h, p, done -> connectJob(h, p, tls = false, done = done) },
                        onConnectTls = { h, p, done -> connectJob(h, p, tls = true, done = done) },
                        onPair = { h, pp, code, cp, done -> pairJob(h, pp, code, cp, done) },
                        onBack = { screen = Screen.HOME },
                        onMenu = { screen = Screen.MENU },
                        onHelp = { screen = Screen.HELP }
                    )
                    Screen.HELP -> HelpScreen(
                        onBack = { screen = if (connected) Screen.MENU else Screen.HOME },
                        onConnect = { screen = Screen.CONNECT }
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
                        onStyles = { screen = Screen.TV_STYLES },
                        onModels = { screen = Screen.MODELS },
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
                    Screen.TV_STYLES -> TvStylesScreen(
                        client = client,
                        context = context,
                        styles = tvStyles,
                        supported = compat?.isSupported == true,
                        connected = connected,
                        identity = identity,
                        profiles = profiles,
                        onBack = { screen = Screen.MENU }
                    )
                    Screen.MODELS -> ModelsScreen(
                        profiles = profiles,
                        identity = identity,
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
                        dbConfirmedCount = profiles.count { it.compatibilityStatus == "DB_CONFIRMED" },
                        reviewCount = profiles.count { it.compatibilityStatus == "REVIEW_REQUIRED" },
                        themesCount = themes.size,
                        upstreamCommit = upstreamCommit,
                        catalogVersion = catalogMeta.catalogVersion,
                        catalogCommit = catalogMeta.sourceCommit,
                        catalogSource = catalogSourceLabel,
                        catalogCount = catalogMeta.profilesCount,
                        updateState = updateState,
                        updating = updating,
                        onCheckUpdates = {
                            if (!updating) {
                                updating = true
                                updateState = ""
                                scope.launch {
                                    try {
                                        val result = CatalogUpdater.checkForUpdates(context, force = true)
                                        if (result is CatalogUpdater.UpdateResult.UPDATED) {
                                            applyCatalogUpdate(result.meta)
                                        }
                                        updateState = result.messageRu
                                    } catch (e: Exception) {
                                        updateState = "Не удалось проверить обновления: " +
                                            (e.message ?: e.javaClass.simpleName) + "."
                                    } finally {
                                        updating = false
                                    }
                                }
                            }
                        },
                        onBack = { screen = Screen.HOME },
                        onWipe = { clearLast(context); lastTv = null; disconnect() }
                    )
                }
            }
        }
    }
}

private fun loadedLoadedProfiles(p: List<TvProfile>): List<TvProfile> = p
@Composable
private fun StatusPill(connected: Boolean, busy: Boolean, autoStatus: String?) {
    val (text, color) = when {
        connected -> "● Подключено" to MaterialTheme.colorScheme.secondary
        busy || autoStatus != null -> "● Подключение…" to MaterialTheme.colorScheme.primary
        else -> "○ Не подключено" to TextMuted
    }
    Box(
        modifier = Modifier.clip(CircleShape).background(GlassBg).padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(text, color = color, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun GlassCard(
    modifier: Modifier = Modifier.fillMaxWidth(),
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = GlassBg),
        border = BorderStroke(1.dp, GlassStroke)
    ) { content() }
}

@Composable
private fun PrimaryBtn(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary),
        modifier = Modifier.fillMaxWidth().height(54.dp)
    ) { Text(text, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun SoftBtn(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, GlassStroke),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFE8EEF9)),
        modifier = Modifier.fillMaxWidth().height(50.dp)
    ) { Text(text) }
}

@Composable
private fun Pill(text: String) {
    Box(
        modifier = Modifier.clip(CircleShape).background(Color(0x1AFFFFFF)).padding(horizontal = 10.dp, vertical = 5.dp)
    ) { Text(text, style = MaterialTheme.typography.labelSmall, color = Color(0xFFD7E3F4)) }
}

@Composable
private fun ActionRow(title: String, subtitle: String, onClick: () -> Unit) {
    GlassCard {
        Row(
            modifier = Modifier.fillMaxWidth().clickable { onClick() }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
            Text("›", fontSize = 26.sp, color = TextMuted)
        }
    }
}

@Composable
private fun HomeScreen(
    supported: Boolean,
    connected: Boolean,
    autoStatus: String?,
    lastHost: String?,
    busy: Boolean,
    onConnect: () -> Unit,
    onMenu: () -> Unit,
    onHelp: () -> Unit,
    onSettings: () -> Unit,
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        GlassCard {
            Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Ваш телевизор —\n снова лёгкий и аккуратный", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Находим ТВ по Wi-Fi, проверяем точную модель и прошивку по встроенной базе и только при полном совпадении предлагаем безопасную обратимую очистку и смену домашнего экрана.",
                    color = TextMuted, style = MaterialTheme.typography.bodyMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill("Без рекламы"); Pill("Офлайн"); Pill("По Wi-Fi")
                }
            }
        }
        PrimaryBtn(if (busy) "Подключаюсь…" else "Подключить телевизор", enabled = !busy, onClick = onConnect)
        if (autoStatus != null) {
            Text(autoStatus, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        }
        if (supported && connected) {
            SoftBtn("Открыть меню ТВ") { onMenu() }
        }
        if (lastHost != null && !connected && autoStatus == null) {
            Text("Последний ТВ: $lastHost. При запуске приложение само попробует подключиться к нему.", color = TextMuted, style = MaterialTheme.typography.bodySmall)
        }
        ActionRow("Как включить отладку по Wi-Fi", "Пошаговая инструкция для Android TV и Google TV") { onHelp() }
        ActionRow("Настройки и информация", "Версии, база профилей, ключи и лицензии") { onSettings() }
        GlassCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Оформление", fontWeight = FontWeight.SemiBold)
                Text("Выберите стиль интерфейса — он сохранится и применится сразу.", color = TextMuted, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(Appearance.APPLE to "Apple", Appearance.ANIME to "Аниме", Appearance.AURORA to "Аврора", Appearance.MINIMAL to "Минимализм").forEach { (mode, label) ->
                        val sel = appearance == mode
                        Box(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                                .background(if (sel) MaterialTheme.colorScheme.primary else GlassBg)
                                .clickable { onAppearance(mode) }
                                .padding(vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, color = if (sel) MaterialTheme.colorScheme.onPrimary else TextMuted, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
        GlassCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Важно знать", fontWeight = FontWeight.SemiBold)
                Text("1. Телефон и ТВ — в одной Wi-Fi-сети.", color = TextMuted, style = MaterialTheme.typography.bodySmall)
                Text("2. Нужна беспроводная отладка на ТВ (инструкция выше).", color = TextMuted, style = MaterialTheme.typography.bodySmall)
                Text("3. Если точного профиля прошивки нет, изменения честно заблокируются — это защита вашего ТВ.", color = TextMuted, style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun HelpScreen(onBack: () -> Unit, onConnect: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Как включить беспроводную отладку", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Сделайте это один раз на телевизоре. Дальше приложение будет находить и подключать его само.", color = TextMuted)

        GlassCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Шаг 1. Одна Wi-Fi-сеть", fontWeight = FontWeight.Bold)
                Text("Телефон и ТВ должны быть подключены к одному роутеру по Wi-Fi. Гостевой режим сети может блокировать обнаружение — используйте основную сеть.", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        GlassCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Шаг 2. Меню разработчика", fontWeight = FontWeight.Bold)
                Text("Откройте «Настройки» ТВ → «Устройство» или «Система» → «Сведения об устройстве» (About).", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
                Text("Найдите строку «Версия сборки» / «Build number» и нажмите на неё 7 раз подряд. Появится сообщение «Вы стали разработчиком».", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
                Text("На Google TV путь обычно такой: Настройки → Устройство (Device Preferences) → Сведения (About) → Версия сборки ×7.", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        GlassCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Шаг 3. Беспроводная отладка", fontWeight = FontWeight.Bold)
                Text("Вернитесь в «Настройки» → «Система» → «Параметры разработчика» (Developer options) и включите «Беспроводная отладка» (Wireless debugging).", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
                Text("Если пункта нет, включите «Отладка по сети» (Network debugging) — тогда подключение будет по обычному порту 5555 вручную.", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        GlassCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Шаг 4. Связывание по коду", fontWeight = FontWeight.Bold)
                Text("В разделе беспроводной отладки нажмите «Сопряжение устройства с кодом сопряжения» (Pair device with pairing code).", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
                Text("ТВ покажет IP-адрес с портом сопряжения и 6-значный код. Код одноразовый и быстро истекает — вводите сразу.", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
                Text("В приложении: «Подключить» → вкладка «По коду» → введите IP, порт сопряжения и код → «Связать и подключить».", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        GlassCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Шаг 5. Подтверждение", fontWeight = FontWeight.Bold)
                Text("Если ТВ попросит подтвердить доступ с этого телефона — разрешите. После связывания приложение само подключится, проверит модель и прошивку и покажет результат.", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        GlassCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Если что-то не работает", fontWeight = FontWeight.Bold)
                Text("Обновите экран сопряжения на ТВ (код мог истечь), проверьте одну Wi-Fi-сеть и отключённый VPN на телефоне. Порт подключения в беспроводной отладке — вторая строка на том же экране ТВ.", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        PrimaryBtn("Перейти к подключению") { onConnect() }
        SoftBtn("Назад") { onBack() }
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * @param name сырое имя ADB-сервиса (обычно серийник) — только для отладки.
 * @param label человеческая подпись для списка автопоиска.
 */
private data class FoundService(
    val name: String,
    val host: String,
    val port: Int,
    val kind: String,
    val label: String
)

private fun kindLabel(kind: String): String = when (kind) {
    "tls" -> "Беспроводной доступ"
    "pair" -> "Сопряжение по коду"
    else -> "Сетевая отладка"
}

/** TXT-поля mDNS-сервиса: на API 34+ готовые атрибуты, ниже — разбор сырой записи. */
private fun txtAttrs(info: NsdServiceInfo): Map<String, String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        info.attributes.mapNotNull { (key, value) ->
            val text = String(value, Charsets.UTF_8).trim()
            if (text.isEmpty() || key.isBlank()) null else key to text
        }.toMap()
    } else {
        DeviceNames.parseTxt(legacyTxt(info) ?: ByteArray(0))
    }

/**
 * Сырая TXT-запись на API < 34. Геттер `getTxt()` удалён из SDK 35, поэтому читаем его
 * рефлексией; на API 34+ эта ветка не выполняется.
 */
private fun legacyTxt(info: NsdServiceInfo): ByteArray? =
    try {
        NsdServiceInfo::class.java.getMethod("getTxt").invoke(info) as? ByteArray
    } catch (_: Exception) {
        null
    }

@Composable
private fun ConnectScreen(
    busy: Boolean,
    connected: Boolean,
    onConnectPlain: (String, Int, (String?) -> Unit) -> Unit,
    onConnectTls: (String, Int, (String?) -> Unit) -> Unit,
    onPair: (String, Int, String, Int?, (String?) -> Unit) -> Unit,
    onBack: () -> Unit,
    onMenu: () -> Unit,
    onHelp: () -> Unit
) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    var ip by remember { mutableStateOf("") }
    var pairPortText by remember { mutableStateOf("") }
    var connectPortText by remember { mutableStateOf("") }
    var manualPortText by remember { mutableStateOf("5555") }
    var manualTls by remember { mutableStateOf(false) }
    var codeText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val found = remember { mutableStateListOf<FoundService>() }

    DisposableEffect(Unit) {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val lock = wifi.createMulticastLock("ru.tvCleaner.style.nsd").apply { setReferenceCounted(false); acquire() }
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()
        fun startDiscovery(serviceType: String, kind: String) {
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
                                val serial = info.serviceName ?: kind
                                val txt = try { txtAttrs(info) } catch (_: Exception) { emptyMap() }
                                val fromTxt = DeviceNames.friendlyFromTxt(txt)
                                val fallback = DeviceNames.fallbackLabel(kindLabel(kind), host)
                                val label = DeviceNames.pickLabel(
                                    txt = txt,
                                    serialName = serial,
                                    cached = DeviceNames.lookup(context, host),
                                    kindLabel = kindLabel(kind),
                                    host = host
                                )
                                val idx = found.indexOfFirst { it.host == host && it.port == p && it.kind == kind }
                                if (idx < 0) {
                                    found.add(FoundService(serial, host, p, kind, label))
                                } else {
                                    // Поздний resolve может принести TXT с моделью — заменяем подпись,
                                    // а не игнорируем запись (дубликаты по host:port:kind не плодим).
                                    val old = found[idx]
                                    val better = (fromTxt != null && fromTxt != old.label) ||
                                        (old.label == fallback && label != fallback)
                                    if (better) found[idx] = old.copy(label = label)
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
        startDiscovery("_adb-tls-connect._tcp", "tls")
        startDiscovery("_adb-tls-pairing._tcp", "pair")
        startDiscovery("_adb._tcp", "plain")
        onDispose {
            listeners.forEach { try { nsd.stopServiceDiscovery(it) } catch (_: Exception) {} }
            try { lock.release() } catch (_: Exception) {}
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Подключение к ТВ", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Телефон сам ищет телевизор по Wi-Fi. Обычно достаточно вкладки «Автопоиск».", color = TextMuted)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("Автопоиск", "По коду", "Вручную").forEachIndexed { idx, label ->
                val selected = tab == idx
                Box(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                        .background(if (selected) MaterialTheme.colorScheme.primary else GlassBg)
                        .clickable { tab = idx }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, color = if (selected) MaterialTheme.colorScheme.onPrimary else TextMuted, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        when (tab) {
            0 -> {
                if (found.isEmpty()) {
                    GlassCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Идёт поиск по Wi-Fi…", fontWeight = FontWeight.SemiBold)
                            Text("Убедитесь, что на ТВ включена беспроводная отладка и оба устройства в одной сети. Если ТВ не находится, откройте инструкцию ниже или введите адрес вручную.", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                found.forEach { svc ->
                    GlassCard {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(AccentMint))
                            Spacer(Modifier.size(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(svc.label, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    if (svc.name == svc.label) "${kindLabel(svc.kind)} · ${svc.host}:${svc.port}"
                                    else "${kindLabel(svc.kind)} · ${svc.host}:${svc.port} · ${svc.name}",
                                    color = TextMuted,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            when (svc.kind) {
                                "tls" -> OutlinedButton(
                                    onClick = { error = null; onConnectTls(svc.host, svc.port) { err -> error = err } },
                                    enabled = !busy, shape = RoundedCornerShape(12.dp)
                                ) { Text("Подключить") }
                                "plain" -> OutlinedButton(
                                    onClick = { error = null; onConnectPlain(svc.host, svc.port) { err -> error = err } },
                                    enabled = !busy, shape = RoundedCornerShape(12.dp)
                                ) { Text("Подключить") }
                                else -> OutlinedButton(
                                    onClick = { ip = svc.host; pairPortText = svc.port.toString(); tab = 1 },
                                    enabled = !busy, shape = RoundedCornerShape(12.dp)
                                ) { Text("Ввести код") }
                            }
                        }
                    }
                }
            }
            1 -> {
                GlassCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Сопряжение по 6-значному коду", fontWeight = FontWeight.SemiBold)
                        Text("На ТВ: беспроводная отладка → «Сопряжение устройства с кодом». Введите данные с экрана ТВ. Код одноразовый и действует недолго.", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(value = ip, onValueChange = { ip = it }, label = { Text("IP-адрес ТВ") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(value = pairPortText, onValueChange = { pairPortText = it.filter { c -> c.isDigit() } }, label = { Text("Порт сопряжения") }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        OutlinedTextField(value = connectPortText, onValueChange = { connectPortText = it.filter { c -> c.isDigit() } }, label = { Text("Порт подключения (если ТВ показывает; иначе найдём сами)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        OutlinedTextField(
                            value = codeText,
                            onValueChange = { codeText = it.filter { c -> c.isDigit() }.take(6) },
                            label = { Text("6-значный код с ТВ") },
                            modifier = Modifier.fillMaxWidth(), singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            textStyle = MaterialTheme.typography.headlineSmall
                        )
                    }
                }
                PrimaryBtn(if (busy) "Связываю…" else "Связать по коду и подключить", enabled = !busy) {
                    error = null
                    val pp = pairPortText.toIntOrNull()
                    val hint = connectPortText.toIntOrNull()
                        ?: found.firstOrNull { it.kind == "tls" && it.host == ip.trim() }?.port
                    when {
                        ip.isBlank() || pp == null -> error = "Укажите IP-адрес и порт сопряжения с экрана ТВ."
                        codeText.length != 6 -> error = "Нужен ровно 6-значный код с экрана ТВ."
                        else -> onPair(ip.trim(), pp, codeText, hint) { err -> error = err }
                    }
                }
            }
            else -> {
                GlassCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Ручное подключение", fontWeight = FontWeight.SemiBold)
                        Text("Беспроводной режим — для уже связанного ТВ (порт подключения с экрана беспроводной отладки). Обычный — для «Отладки по сети» на порту 5555.", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(value = ip, onValueChange = { ip = it }, label = { Text("IP-адрес ТВ") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(value = manualPortText, onValueChange = { manualPortText = it.filter { c -> c.isDigit() } }, label = { Text("Порт") }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            listOf(false to "Обычный 5555", true to "Беспроводной TLS").forEach { (tlsMode, label) ->
                                val selected = manualTls == tlsMode
                                Box(
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                                        .background(if (selected) MaterialTheme.colorScheme.primary else GlassBg)
                                        .clickable { manualTls = tlsMode; if (tlsMode && manualPortText == "5555") manualPortText = "" }
                                        .padding(vertical = 11.dp),
                                    contentAlignment = Alignment.Center
                                ) { Text(label, color = if (selected) MaterialTheme.colorScheme.onPrimary else TextMuted, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge) }
                            }
                        }
                    }
                }
                PrimaryBtn(if (busy) "Подключаюсь…" else "Подключиться и проверить совместимость", enabled = !busy) {
                    error = null
                    val p = manualPortText.toIntOrNull()
                    if (ip.isBlank() || p == null) {
                        error = "Укажите IP-адрес и порт."
                    } else if (manualTls) {
                        onConnectTls(ip.trim(), p) { err -> error = err }
                    } else {
                        onConnectPlain(ip.trim(), p) { err -> error = err }
                    }
                }
            }
        }

        if (error != null) {
            GlassCard {
                Column(Modifier.padding(14.dp)) {
                    Text(error!!, color = Color(0xFFFFC9C9), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (connected) {
            SoftBtn("ТВ уже подключён — открыть меню") { onMenu() }
        }
        ActionRow("Не работает? Инструкция по отладке", "Включить меню разработчика и беспроводную отладку") { onHelp() }
        SoftBtn("Назад") { onBack() }
        Spacer(Modifier.height(8.dp))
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
        GlassCard {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(result?.messageRu ?: "Нет точного профиля для этого ТВ.")
                Text("Статус проверки: ${result?.status?.name ?: "—"}", color = TextMuted, style = MaterialTheme.typography.bodySmall)
                result?.identity?.let { id ->
                    Text("${id.manufacturer} ${id.model} · сборка ${id.displayId}", color = TextMuted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text(
            "Мы не нашли точного совпадения модели и прошивки в нашей базе. Чтобы случайно не сломать ваш телевизор, все изменения заблокированы.",
            color = TextMuted
        )
        PrimaryBtn(if (busy) "Проверяю…" else "Повторить проверку", enabled = !busy, onClick = onRetry)
        SoftBtn("Отключиться") { onDisconnect() }
        SoftBtn("Копировать техническую информацию") {
            val info = result?.identity?.techInfo() ?: "Нет данных"
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("TV info", info))
            Toast.makeText(context, "Техническая информация скопирована", Toast.LENGTH_SHORT).show()
        }
        SoftBtn("На главный экран") { onBackHome() }
    }
}

@Composable
private fun MenuScreen(
    identity: TvIdentity?,
    result: CompatibilityResult?,
    onStyles: () -> Unit,
    onModels: () -> Unit,
    onPlan: () -> Unit,
    onThemes: () -> Unit,
    onDesign: () -> Unit,
    onRestore: () -> Unit,
    onDisconnect: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Поддерживаемое ТВ", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        GlassCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${identity?.manufacturer ?: "—"} ${identity?.model ?: "—"}", fontWeight = FontWeight.SemiBold)
                Text("Прошивка: ${identity?.displayId ?: "—"} (Android ${identity?.release ?: "?"})", color = TextMuted, style = MaterialTheme.typography.bodySmall)
                Text("Профиль: ${result?.profile?.tvText ?: "—"}", color = TextMuted, style = MaterialTheme.typography.bodySmall)
                val statusText = when (result?.status) {
                    CompatibilityStatus.DB_CONFIRMED -> "Статус: подтверждено базой CleanYourTV"
                    CompatibilityStatus.FULL_SUPPORTED -> "Статус: FULL_SUPPORTED"
                    else -> "Статус: ${result?.status?.name ?: "—"}"
                }
                Text(statusText, color = AccentMint, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
            }
        }
        ActionRow("Стили для ТВ", "6 готовых оформлений — обои и лаунчер внутри, ставятся одной кнопкой") { onStyles() }
        ActionRow("База моделей ТВ", "Список моделей CleanYourTV: что отключается и как настроить") { onModels() }
        ActionRow("План очистки", "Безопасное отключение лишних приложений с точкой восстановления") { onPlan() }
        ActionRow("Готовые темы", "35 встроенных тем CleanYourTV, работают офлайн") { onThemes() }
        ActionRow("Мой дизайн", "Конструктор плиток домашнего экрана 5×2") { onDesign() }
        ActionRow("Точки восстановления", "Вернуть пакеты и домашний экран как было") { onRestore() }
        Spacer(Modifier.height(4.dp))
        SoftBtn("Отключиться от ТВ") { onDisconnect() }
        SoftBtn("На главный экран") { onBack() }
        Spacer(Modifier.height(8.dp))
    }
}