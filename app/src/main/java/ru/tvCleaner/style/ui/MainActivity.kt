package ru.tvCleaner.style.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import ru.tvCleaner.style.data.ReviewReport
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.tvCleaner.style.adb.AdbTvClient
import ru.tvCleaner.style.adb.DeviceNames
import ru.tvCleaner.style.backup.RestoreManager
import ru.tvCleaner.style.compat.CompatibilityEngine
import ru.tvCleaner.style.data.CatalogUpdater
import ru.tvCleaner.style.data.Registry
import ru.tvCleaner.style.data.HomeApproval
import ru.tvCleaner.style.theme.ThemeApplier
import ru.tvCleaner.style.data.CatalogRecognition
import ru.tvCleaner.style.data.KnownTv
import ru.tvCleaner.style.model.OwnerProfile
import ru.tvCleaner.style.data.TvVault
import ru.tvCleaner.style.model.CompatibilityResult
import ru.tvCleaner.style.model.CompatibilityStatus
import ru.tvCleaner.style.model.DeviceClassifier
import ru.tvCleaner.style.model.TvIdentity
import ru.tvCleaner.style.model.TvProfile
import ru.tvCleaner.style.model.TvTheme
import ru.tvCleaner.style.model.TvStyle
import ru.tvCleaner.style.ui.design.AppScreen
import ru.tvCleaner.style.ui.design.AppTopBar
import ru.tvCleaner.style.ui.design.AppTile
import ru.tvCleaner.style.ui.design.Appearance
import ru.tvCleaner.style.ui.design.AppearanceStore
import ru.tvCleaner.style.ui.design.ConnectionState
import ru.tvCleaner.style.ui.design.DeviceRow
import ru.tvCleaner.style.ui.design.DeviceState
import ru.tvCleaner.style.ui.design.LocalDesign
import ru.tvCleaner.style.ui.design.SectionCard
import ru.tvCleaner.style.ui.design.SegmentedPill
import ru.tvCleaner.style.ui.design.Spacing
import ru.tvCleaner.style.ui.design.TileGlyph
import ru.tvCleaner.style.ui.design.TileGrid
import ru.tvCleaner.style.ui.design.TileLayout
import ru.tvCleaner.style.ui.design.TileSpan
import ru.tvCleaner.style.ui.design.TvDesign
import ru.tvCleaner.style.ui.design.InfoRow
import ru.tvCleaner.style.ui.design.PrimaryButton
import ru.tvCleaner.style.ui.design.SecondaryButton
import ru.tvCleaner.style.ui.design.StatusBanner
import ru.tvCleaner.style.ui.design.Tone
import ru.tvCleaner.style.ui.design.segmentsOf

private enum class Screen { HOME, CONNECT, SAMSUNG, UNSUPPORTED, TV_STYLES, MODELS, PLAN, THEMES, DESIGN, RESTORE, SETTINGS, HELP }

private val AccentMint = Color(0xFF64E3C3)
private val TextMuted = Color(0xFF9FB0C9)
private val GlassBg = Color(0xB3121B2E)
private val GlassStroke = Color(0x26FFFFFF)

private val TvShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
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
            val context = LocalContext.current
            var appearance by remember { mutableStateOf(AppearanceStore.load(context)) }
            TvDesign(appearance) {
                val d = LocalDesign.current
                MaterialTheme(
                    colorScheme = darkColorScheme(
                        primary = d.colors.accent,
                        secondary = d.colors.success,
                        background = d.colors.backdrop.last(),
                        surface = d.colors.surface1,
                        surfaceVariant = d.colors.surface2,
                        surfaceContainerLow = d.colors.surface1,
                        surfaceContainer = d.colors.surface2,
                        surfaceContainerHigh = d.colors.surface3,
                        onBackground = d.colors.onSurface,
                        onSurface = d.colors.onSurface,
                        onSurfaceVariant = d.colors.onSurfaceMuted,
                        onPrimary = d.colors.onAccent,
                        error = d.colors.danger
                    ),
                    typography = androidx.compose.material3.Typography(
                        headlineSmall = d.type.title,
                        titleLarge = d.type.title,
                        titleMedium = d.type.titleSmall,
                        titleSmall = d.type.titleSmall,
                        bodyLarge = d.type.body,
                        bodyMedium = d.type.body,
                        bodySmall = d.type.bodySmall,
                        labelLarge = d.type.label,
                        labelMedium = d.type.label,
                        labelSmall = d.type.label
                    ),
                    shapes = TvShapes
                ) {
                    androidx.compose.runtime.CompositionLocalProvider(
                        androidx.compose.material3.LocalContentColor provides d.colors.onSurface
                    ) {
                        AppRoot(
                            appearance = appearance,
                            onAppearance = { mode ->
                                appearance = mode
                                AppearanceStore.save(context, mode)
                            }
                        )
                    }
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
    var vaultCount by remember { mutableStateOf(0) }
    var vaultState by remember { mutableStateOf("") }
    var ownerReports by remember { mutableStateOf<List<OwnerProfile>>(emptyList()) }

    fun toast(text: String) =
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    /** Права на изменения определяются точной записью прошивки. */
    fun evaluateCompat(id: TvIdentity): CompatibilityResult =
        CompatibilityEngine.evaluate(id, profiles)

    /** Точное совпадение — на главную; частичное и отказ — на экран совместимости. */
    fun routeFor(result: CompatibilityResult) {
        screen = when (tierKind(result)) {
            TierKind.EXACT -> Screen.HOME
            TierKind.PARTIAL, TierKind.REFUSED -> Screen.UNSUPPORTED
        }
    }

    suspend fun readConnectedTv(): TvIdentity {
        val id = client.readIdentity()
        val deviceClass = DeviceClassifier.classify(id)
        if (!DeviceClassifier.isTv(deviceClass)) {
            withContext(Dispatchers.IO) { client.close() }
            error(requireNotNull(DeviceClassifier.refusalRu(deviceClass)))
        }
        return id
    }

    /** Снимок ТВ в файл: только чтение с ТВ, подключение не блокирует и не ломает. */
    fun captureVault(id: TvIdentity, host: String, port: Int) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                TvVault.capture(context.applicationContext, client, id, host, port)
            }
            if (result.isFailure) {
                vaultState = "Не удалось сохранить данные ТВ: " +
                    "${result.exceptionOrNull()?.message ?: "ошибка"}."
            } else {
                vaultCount = withContext(Dispatchers.IO) {
                    TvVault.snapshots(context.applicationContext).size
                }
            }
        }
    }

    suspend fun restoreApprovedHome(id: TvIdentity, result: CompatibilityResult) {
        if (result.status != CompatibilityStatus.DB_CONFIRMED &&
            result.status != CompatibilityStatus.FULL_SUPPORTED
        ) return
        try {
            if (!HomeApproval.isApproved(context, client, id)) return
            val applier = ThemeApplier(context.applicationContext, client)
            if (applier.isLauncherHome()) return
            if (!HomeApproval.isApproved(context, client, id)) return
            val restored = applier.restoreInstalledHome { }
            restored.exceptionOrNull()?.let {
                if (it is kotlinx.coroutines.CancellationException) throw it
                toast("Домашний экран не удалось вернуть: ${it.message}")
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            toast("Проверка домашнего экрана не удалась: ${e.message}")
        }
    }

    fun connectJob(host: String, port: Int, timeoutMs: Int = 8000, done: (String?) -> Unit) {
        if (busy) return
        autoStatus = null
        busy = true
        scope.launch {
            try {
                client.connect(host, port, timeoutMs)
                val id = readConnectedTv()
                identity = id
                DeviceNames.remember(context, host, "${id.manufacturer} ${id.model}")
                captureVault(id, host.trim(), port)
                connected = true
                val result = withContext(Dispatchers.Default) { evaluateCompat(id) }
                compat = result
                restoreApprovedHome(id, result)
                val mode = "plain"
                saveLast(context, host.trim(), port, mode)
                lastTv = LastTv(host.trim(), port, mode)
                busy = false
                routeFor(result)
                done(null)
            } catch (e: Exception) {
                busy = false
                connected = false
                identity = null
                compat = null
                done("Не удалось подключиться: ${e.message ?: e.javaClass.simpleName}. " +
                    "Проверьте: телефон и ТВ в одной Wi-Fi-сети, на ТВ включена отладка по сети, " +
                    "а при обычном подключении вы разрешили доступ с этого телефона на экране ТВ.")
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
            compat = withContext(Dispatchers.Default) { evaluateCompat(id) }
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
        ownerReports = withContext(Dispatchers.IO) { Registry.loadOwnerProfiles(context) }
        vaultCount = withContext(Dispatchers.IO) {
            TvVault.snapshots(context.applicationContext).size
        }

        val last = loadLast(context)
        if (last?.mode == "plain" && !connected) {
            autoStatus = "Автоподключение к ${last.host}…"
            busy = true
            try {
                client.connect(last.host, last.port, 6000)
                val id = readConnectedTv()
                identity = id
                DeviceNames.remember(context, last.host, "${id.manufacturer} ${id.model}")
                captureVault(id, last.host, last.port)
                connected = true
                val result = withContext(Dispatchers.Default) { evaluateCompat(id) }
                compat = result
                restoreApprovedHome(id, result)
                routeFor(result)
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
                val result = withContext(Dispatchers.Default) { evaluateCompat(fresh) }
                compat = result
                routeFor(result)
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

    val id = identity
    val connState = when {
        connected && compat?.isSupported == false -> ConnectionState.BLOCKED
        connected -> ConnectionState.CONNECTED
        busy -> ConnectionState.CONNECTING
        else -> ConnectionState.OFFLINE
    }
    val topTitle = when (screen) {
        Screen.HOME -> "Главная"
        Screen.SAMSUNG -> "Обслуживание Samsung"
        Screen.CONNECT -> "Настроить телевизор"
        Screen.UNSUPPORTED -> "Совместимость"
        Screen.TV_STYLES -> "Стили для ТВ"
        Screen.MODELS -> "База моделей ТВ"
        Screen.PLAN -> "План очистки"
        Screen.THEMES -> "Готовые темы"
        Screen.DESIGN -> "Мой дизайн"
        Screen.RESTORE -> "Точки восстановления"
        Screen.SETTINGS -> "Настройки"
        Screen.HELP -> "Инструкция по отладке"
    }
    val topSubtitle = if (screen != Screen.SAMSUNG && connected && id != null)
        "${id.manufacturer} ${id.model} · Android ${id.release ?: "?"}" else null

    AppScreen(
        topBar = {
            AppTopBar(
                title = topTitle,
                state = connState,
                subtitle = topSubtitle,
                onBack = if (screen == Screen.HOME) null else ({ screen = Screen.HOME })
            )
        }
    ) {
        Box(Modifier.fillMaxSize()) {
            when (screen) {
                    Screen.HOME -> HomeScreen(
                        connected = connected,
                        busy = busy,
                        autoStatus = autoStatus,
                        identity = identity,
                        result = compat,
                        lastHost = lastTv?.host,
                        confirmedCount = profiles.count {
                            it.compatibilityStatus == "FULL_SUPPORTED" ||
                                it.compatibilityStatus == "DB_CONFIRMED"
                        },
                        styleCount = tvStyles.size,
                        onConnect = { screen = Screen.CONNECT },
                        onSamsung = { screen = Screen.SAMSUNG },
                        onStyles = { screen = Screen.TV_STYLES },
                        onModels = { screen = Screen.MODELS },
                        onPlan = { screen = Screen.PLAN },
                        onThemes = { screen = Screen.THEMES },
                        onDesign = { screen = Screen.DESIGN },
                        onRestore = { screen = Screen.RESTORE },
                        onSettings = { screen = Screen.SETTINGS },
                        onHelp = { screen = Screen.HELP }
                    )
                    Screen.SAMSUNG -> SamsungMaintenanceScreen()
                    Screen.CONNECT -> ConnectScreen(
                        busy = busy,
                        connected = connected,
                        onConnectPlain = { h, p, done -> connectJob(h, p, done = done) },
                        onBack = { screen = Screen.HOME },
                        onMenu = { screen = Screen.HOME },
                        onHelp = { screen = Screen.HELP }
                    )
                    Screen.HELP -> HelpScreen(
                        onBack = { screen = Screen.HOME },
                        onConnect = { screen = Screen.CONNECT }
                    )
                    Screen.UNSUPPORTED -> UnsupportedScreen(
                        result = compat,
                        client = client,
                        recognized = identity?.let { CatalogRecognition.recognize(it, ownerReports) },
                        busy = busy,
                        onRetry = { recheck() },
                        onDisconnect = { disconnect() },
                        onBackHome = { screen = Screen.HOME }
                    )
                    Screen.PLAN -> PlanScreen(
                        client = client,
                        restoreManager = restoreManager,
                        result = compat,
                        identity = identity,
                        profiles = profiles,
                        onBack = { screen = Screen.HOME }
                    )
                    Screen.THEMES -> ThemesScreen(
                        client = client,
                        context = context,
                        themes = themes,
                        supported = tierKind(compat) == TierKind.EXACT,
                        connected = connected,
                        identity = identity,
                        evaluate = ::evaluateCompat,
                        onBack = { screen = Screen.HOME }
                    )
                    Screen.TV_STYLES -> TvStylesScreen(
                        client = client,
                        context = context,
                        styles = tvStyles,
                        supported = tierKind(compat) == TierKind.EXACT,
                        connected = connected,
                        identity = identity,
                        evaluate = ::evaluateCompat,
                        onDesign = { screen = Screen.DESIGN },
                        onBack = { screen = Screen.HOME }
                    )
                    Screen.MODELS -> ModelsScreen(
                        profiles = profiles,
                        identity = identity,
                        onBack = { screen = Screen.HOME }
                    )
                    Screen.DESIGN -> DesignScreen(
                        client = client,
                        context = context,
                        connected = connected,
                        identity = identity,
                        supported = tierKind(compat) == TierKind.EXACT,
                        styles = tvStyles,
                        evaluate = ::evaluateCompat
                    )
                    Screen.RESTORE -> RestoreScreen(
                        client = client,
                        restoreManager = restoreManager,
                        connected = connected && tierKind(compat) == TierKind.EXACT,
                        evaluate = ::evaluateCompat,
                        onBack = { screen = Screen.HOME }
                    )
                    Screen.SETTINGS -> SettingsScreen(
                        client = client,
                        context = context,
                        appearance = appearance,
                        onAppearance = onAppearance,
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
                        vaultReportPath = TvVault.reportPath(context.applicationContext),
                        vaultSnapshotCount = vaultCount,
                        vaultState = vaultState,
                        onExportVault = {
                            scope.launch {
                                try {
                                    val report = withContext(Dispatchers.IO) {
                                        TvVault.exportAll(context.applicationContext).first
                                    }
                                    vaultCount = withContext(Dispatchers.IO) {
                                        TvVault.snapshots(context.applicationContext).size
                                    }
                                    vaultState = "Сохранено: ${report.absolutePath}"
                                } catch (e: Exception) {
                                    vaultState = "Не удалось сохранить данные ТВ: " +
                                        (e.message ?: e.javaClass.simpleName) + "."
                                }
                            }
                        },
                        onBack = { screen = Screen.HOME },
                        onWipe = {
                            HomeApproval.clear(context)
                            clearLast(context)
                            lastTv = null
                            disconnect()
                        }
                    )
            }
        }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeScreen(
    connected: Boolean,
    busy: Boolean,
    autoStatus: String?,
    identity: TvIdentity?,
    result: CompatibilityResult?,
    lastHost: String?,
    confirmedCount: Int,
    styleCount: Int,
    onConnect: () -> Unit,
    onSamsung: () -> Unit,
    onStyles: () -> Unit,
    onModels: () -> Unit,
    onPlan: () -> Unit,
    onThemes: () -> Unit,
    onDesign: () -> Unit,
    onRestore: () -> Unit,
    onSettings: () -> Unit,
    onHelp: () -> Unit
) {
    val d = LocalDesign.current
    val heroTitle: String
    val heroSubtitle: String
    val heroBadge: String?
    when {
        busy -> {
            heroTitle = "Подключаюсь…"
            heroSubtitle = autoStatus ?: "Ищу телевизор в Wi-Fi-сети"
            heroBadge = null
        }
        connected && identity != null -> {
            heroTitle = "${identity.manufacturer} ${identity.model}"
            heroSubtitle = "Android ${identity.release ?: "?"} · ${tierTitle(result)}"
            heroBadge = "подключено"
        }
        connected -> {
            heroTitle = "Телевизор подключён"
            heroSubtitle = tierTitle(result)
            heroBadge = "подключено"
        }
        lastHost != null -> {
            heroTitle = "Настроить телевизор"
            heroSubtitle = autoStatus ?: "В прошлый раз это был $lastHost"
            heroBadge = null
        }
        else -> {
            heroTitle = "Настроить телевизор"
            heroSubtitle = "Найдём ТВ по Wi-Fi и проверим модель"
            heroBadge = null
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Spacing.blockGap)
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val cols = TileLayout.columnCount(maxWidth.value)
            TileGrid(columns = cols) {
                AppTile(
                    glyph = TileGlyph.Plug,
                    title = heroTitle,
                    subtitle = heroSubtitle,
                    span = TileSpan.HERO,
                    badge = heroBadge,
                    modifier = Modifier.weight(cols.toFloat()),
                    onClick = onConnect
                )
                AppTile(
                    glyph = TileGlyph.Broom,
                    title = "Samsung Smart TV",
                    subtitle = "Обслуживание Series H и HU",
                    modifier = Modifier.weight(1f),
                    onClick = onSamsung
                )
                AppTile(
                    glyph = TileGlyph.Palette,
                    title = "Стили для ТВ",
                    subtitle = "Оформление домашнего экрана",
                    badge = styleCount.toString(),
                    modifier = Modifier.weight(1f),
                    onClick = onStyles
                )
                AppTile(
                    glyph = TileGlyph.Database,
                    title = "База моделей ТВ",
                    subtitle = "Что отключается у каждой модели",
                    badge = confirmedCount.toString(),
                    modifier = Modifier.weight(1f),
                    onClick = onModels
                )
                AppTile(
                    glyph = TileGlyph.Broom,
                    title = "План очистки",
                    subtitle = "Отключить лишнее без риска",
                    modifier = Modifier.weight(1f),
                    onClick = onPlan
                )
                AppTile(
                    glyph = TileGlyph.Sparkle,
                    title = "Готовые темы",
                    subtitle = "Темы CleanYourTV, работают офлайн",
                    modifier = Modifier.weight(1f),
                    onClick = onThemes
                )
                AppTile(
                    glyph = TileGlyph.Brush,
                    title = "Мой дизайн",
                    subtitle = "Собрать домашний экран самому",
                    modifier = Modifier.weight(1f),
                    onClick = onDesign
                )
                AppTile(
                    glyph = TileGlyph.Restore,
                    title = "Точки восстановления",
                    subtitle = "Вернуть всё как было",
                    modifier = Modifier.weight(1f),
                    onClick = onRestore
                )
                AppTile(
                    glyph = TileGlyph.Gear,
                    title = "Настройки",
                    subtitle = "Версии, база, оформление",
                    modifier = Modifier.weight(1f),
                    onClick = onSettings
                )
                AppTile(
                    glyph = TileGlyph.Book,
                    title = "Инструкция по отладке",
                    subtitle = "Включить отладку по Wi-Fi",
                    modifier = Modifier.weight(1f),
                    onClick = onHelp
                )
            }
        }
        SectionCard(title = "Важно знать") {
            Text(
                "1. Телефон и ТВ — в одной Wi-Fi-сети.",
                style = d.type.bodySmall,
                color = d.colors.onSurfaceMuted
            )
            Text(
                "2. На ТВ нужна беспроводная отладка — откройте «Инструкцию по отладке».",
                style = d.type.bodySmall,
                color = d.colors.onSurfaceMuted
            )
            Text(
                "3. Если точного профиля прошивки нет, изменения честно заблокируются — " +
                    "это защита вашего телевизора.",
                style = d.type.bodySmall,
                color = d.colors.onSurfaceMuted
            )
        }
    }
}

@Composable
private fun HelpScreen(onBack: () -> Unit, onConnect: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
                Text("Шаг 3. Отладка по сети", fontWeight = FontWeight.Bold)
                Text(
                    "Если на ТВ есть «Отладка по сети» (Network debugging), включите её и подтвердите запрос на ТВ. " +
                        "Эта бета использует обычный сетевой ADB только в доверенной локальной сети. " +
                        "Телевизоры, для которых доступна только отладка с кодом сопряжения, в этой версии не подключаются.",
                    color = TextMuted,
                    style = MaterialTheme.typography.bodyMedium
                )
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
    onBack: () -> Unit,
    onMenu: () -> Unit,
    onHelp: () -> Unit
) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(0) }
    var ip by remember { mutableStateOf("") }
    var manualPortText by remember { mutableStateOf("5555") }
    var error by remember { mutableStateOf<String?>(null) }
    val found = remember { mutableStateListOf<FoundService>() }

    DisposableEffect(Unit) {
        val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val lock = runCatching {
            wifi.createMulticastLock("ru.tvCleaner.style.nsd").apply { setReferenceCounted(false); acquire() }
        }.getOrNull()
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        var active = true
        val generations = mutableMapOf<Pair<String, String>, Int>()
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()
        fun startDiscovery(serviceType: String, kind: String) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onStartDiscoveryFailed(serviceType: String?, e: Int) {}
                override fun onStopDiscoveryFailed(serviceType: String?, e: Int) {}
                override fun onDiscoveryStarted(serviceType: String?) {}
                override fun onDiscoveryStopped(serviceType: String?) {}
                override fun onServiceFound(info: NsdServiceInfo) {
                    val serial = info.serviceName ?: return
                    val key = kind to serial
                    main.post {
                        if (!active) return@post
                        val generation = generations.getOrDefault(key, 0) + 1
                        generations[key] = generation
                        runCatching {
                            nsd.resolveService(info, object : NsdManager.ResolveListener {
                                override fun onResolveFailed(info: NsdServiceInfo?, e: Int) {}
                                override fun onServiceResolved(info: NsdServiceInfo) {
                                    val host = info.host?.hostAddress ?: return
                                    val port = info.port
                                    main.post resolved@{
                                        if (!active || generations[key] != generation) return@resolved
                                        val label = DeviceNames.pickLabel(
                                            txt = runCatching { txtAttrs(info) }.getOrDefault(emptyMap()),
                                            serialName = serial,
                                            cached = DeviceNames.lookup(context, host),
                                            kindLabel = "Сетевая отладка",
                                            host = host
                                        )
                                        val service = FoundService(serial, host, port, kind, label)
                                        val index = found.indexOfFirst { it.name == serial && it.kind == kind }
                                        if (index < 0) found.add(service) else found[index] = service
                                    }
                                }
                            })
                        }
                    }
                }
                override fun onServiceLost(info: NsdServiceInfo?) {
                    val serial = info?.serviceName ?: return
                    val key = kind to serial
                    main.post {
                        if (!active) return@post
                        generations[key] = generations.getOrDefault(key, 0) + 1
                        found.removeAll { it.name == serial && it.kind == kind }
                    }
                }
            }
            listeners.add(listener)
            try { nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener) } catch (_: Exception) {}
        }
        startDiscovery("_adb._tcp", "plain")
        onDispose {
            active = false
            listeners.forEach { try { nsd.stopServiceDiscovery(it) } catch (_: Exception) {} }
            runCatching { lock?.release() }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard(title = "Настроить телевизор") {
            Text("1. Подключите телефон и ТВ к одной сети Wi-Fi.")
            Text("2. На ТВ откройте настройки разработчика и включите «Отладка по сети».")
            Text("3. Выберите телевизор ниже и подтвердите подключение на его экране.")
            SecondaryButton("Где включить отладку", onClick = onHelp)
        }

        SegmentedPill(
            entries = segmentsOf("Автопоиск", "Вручную"),
            selectedIndex = tab,
            onSelect = { tab = it }
        )

        when (tab) {
            0 -> {
                if (found.isEmpty()) {
                    GlassCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Идёт поиск по Wi-Fi…", fontWeight = FontWeight.SemiBold)
                            Text("Убедитесь, что на ТВ включена отладка по сети и оба устройства в одной сети. Если ТВ не находится, откройте инструкцию ниже или введите адрес вручную.", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                found.forEach { svc ->
                    DeviceRow(
                        name = svc.label,
                        kind = "Сетевая отладка",
                        hostPort = "${svc.host}:${svc.port}",
                        state = DeviceState.ONLINE,
                        actionLabel = "Подключить",
                        onAction = {
                            error = null
                            onConnectPlain(svc.host, svc.port) { err -> error = err }
                        }
                    )
                }
            }
            else -> {
                GlassCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Ручное подключение", fontWeight = FontWeight.SemiBold)
                        Text("Введите адрес телевизора. Для обычной сетевой отладки обычно используется порт 5555.", color = TextMuted, style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(value = ip, onValueChange = { ip = it }, label = { Text("IP-адрес ТВ") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                        OutlinedTextField(value = manualPortText, onValueChange = { manualPortText = it.filter { c -> c.isDigit() } }, label = { Text("Порт") }, modifier = Modifier.fillMaxWidth(), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))

                    }
                }
                PrimaryBtn(if (busy) "Подключаюсь…" else "Подключиться и проверить совместимость", enabled = !busy) {
                    error = null
                    val p = manualPortText.toIntOrNull()
                    if (ip.isBlank() || p == null || p !in 1..65535) {
                        error = "Укажите IP-адрес и порт от 1 до 65535."
                    } else {
                        onConnectPlain(ip.trim(), p) { err -> error = err }
                    }
                }
            }
        }

        val errorText = error
        if (errorText != null) {
            GlassCard {
                Column(Modifier.padding(14.dp)) {
                    Text(errorText, color = Color(0xFFFFC9C9), style = MaterialTheme.typography.bodyMedium)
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
    client: AdbTvClient,
    recognized: KnownTv?,
    busy: Boolean,
    onRetry: () -> Unit,
    onDisconnect: () -> Unit,
    onBackHome: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exporting by remember { mutableStateOf(false) }
    var exportStatus by remember { mutableStateOf("") }
    var savedReport by remember { mutableStateOf<Uri?>(null) }
    val saveReport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            exporting = true
            scope.launch {
                try {
                    val expected = requireNotNull(result?.identity)
                    val files = ReviewReport.collect(client, expected)
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri, "wt")
                            ?: error("Не удалось открыть файл.")
                        ReviewReport.write(output, files)
                    }
                    savedReport = uri
                    exportStatus = "Архив сохранён. Отправьте его владельцу проекта выбранным способом."
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    exportStatus = e.message ?: "Не удалось сохранить отчёт."
                } finally {
                    exporting = false
                }
            }
        }
    }
    val d = LocalDesign.current
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Spacing.blockGap)
    ) {
        when (tierKind(result)) {
            TierKind.EXACT -> {
                StatusBanner(
                    tone = Tone.SUCCESS,
                    title = "Полный доступ",
                    message = "Модель и прошивка совпадают с базой CleanYourTV."
                )
            }
            TierKind.PARTIAL -> {
                StatusBanner(
                    tone = Tone.WARNING,
                    title = tierTitle(result),
                    message = tierSummary(result)
                )

            }
            TierKind.REFUSED -> {
                StatusBanner(
                    tone = Tone.BLOCKED,
                    title = tierTitle(result),
                    message = tierSummary(result)
                )
                val next = tierNextStep(result)
                if (next.isNotBlank()) {
                    SectionCard(title = "Что изменит ситуацию") {
                        Text(next, style = d.type.body, color = d.colors.onSurfaceMuted)
                    }
                }
            }
        }
        result?.identity?.let { id ->
            SectionCard(title = "Телевизор") {
                if (recognized != null) InfoRow("Из отчёта", recognized.name)
                InfoRow("Производитель", id.manufacturer)
                InfoRow("Модель", id.model)
                InfoRow("Прошивка", id.displayId, mono = true)
                InfoRow("Android", id.release ?: "не определена")
            }
        }
        PrimaryButton(
            text = if (busy) "Проверяю…" else "Повторить проверку",
            onClick = onRetry,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        )
        SecondaryButton(
            text = "Отключиться",
            onClick = onDisconnect,
            modifier = Modifier.fillMaxWidth()
        )
        SecondaryButton(
            text = "Копировать техническую информацию",
            onClick = {
                val info = buildString {
                    append(result?.identity?.techInfo() ?: "Нет данных")
                    recognized?.let {
                        appendLine()
                        appendLine("catalogName=${it.name}")
                        appendLine("catalogSource=${it.source}")
                        it.adbGuide?.let { guide -> appendLine("adbGuide=$guide") }
                    }
                }
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("TV info", info))
                Toast.makeText(context, "Техническая информация скопирована", Toast.LENGTH_SHORT).show()
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (result?.identity != null && result.status != CompatibilityStatus.NOT_A_TV) {
            SectionCard(title = "Отправить на рассмотрение") {
                Text("Сохраните ZIP с характеристиками, приложениями и процессами. Архив можно передать владельцу проекта лично.")
                PrimaryButton(
                    text = if (exporting) "Собираю отчёт…" else "Сохранить отчёт для рассмотрения",
                    enabled = !busy && !exporting,
                    onClick = { val brand = result.identity.manufacturer.lowercase()
                            .replace("сбер", "sber").replace("сяоми", "xiaomi")
                            .replace(Regex("[^a-z0-9]+"), "-").trim('-').take(40)
                        saveReport.launch("tv-review-${brand.ifBlank { "other" }}.zip") }
                )
                savedReport?.let { uri ->
                    SecondaryButton("Поделиться ZIP", onClick = {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "application/zip"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            clipData = ClipData.newUri(context.contentResolver, "TV review", uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(send, "Отправить отчёт"))
                    })
                }
                if (exportStatus.isNotBlank()) Text(exportStatus)
            }
        }
        SecondaryButton(
            text = "На главный экран",
            onClick = onBackHome,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
