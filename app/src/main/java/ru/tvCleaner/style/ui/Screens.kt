package ru.tvCleaner.style.ui

import android.content.ComponentName
import android.content.Context
import android.graphics.BitmapFactory
import android.util.AtomicFile
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import ru.tvCleaner.style.adb.AdbTvClient
import ru.tvCleaner.style.backup.RestoreManager
import ru.tvCleaner.style.backup.RestorePoint
import ru.tvCleaner.style.data.HomeApproval
import ru.tvCleaner.style.engine.CleanupEngine
import ru.tvCleaner.style.engine.CleanupReport
import ru.tvCleaner.style.model.CompatibilityResult
import ru.tvCleaner.style.model.DeviceClassifier
import ru.tvCleaner.style.adb.UsageHint
import ru.tvCleaner.style.adb.parseUsageHints
import ru.tvCleaner.style.data.Registry
import ru.tvCleaner.style.model.TvIdentity
import ru.tvCleaner.style.model.TvProfile
import ru.tvCleaner.style.model.TvStyle
import ru.tvCleaner.style.model.TvTheme
import ru.tvCleaner.style.theme.ThemeApplier
import ru.tvCleaner.style.ui.design.Appearance
import ru.tvCleaner.style.ui.design.ConfirmSheet
import ru.tvCleaner.style.ui.design.InfoRow
import ru.tvCleaner.style.ui.design.ListRow
import ru.tvCleaner.style.ui.design.LocalDesign
import ru.tvCleaner.style.ui.design.PackageItemUi
import ru.tvCleaner.style.ui.design.PackageList
import ru.tvCleaner.style.ui.design.PrimaryButton
import ru.tvCleaner.style.ui.design.SecondaryButton
import ru.tvCleaner.style.ui.design.SectionCard
import ru.tvCleaner.style.ui.design.SegmentedPill
import ru.tvCleaner.style.ui.design.Spacing
import ru.tvCleaner.style.ui.design.StatTile
import ru.tvCleaner.style.ui.design.StatusBanner
import ru.tvCleaner.style.ui.design.Tone
import ru.tvCleaner.style.ui.design.labelRu
import ru.tvCleaner.style.ui.design.segmentsOf
import java.io.File

private fun parseColor(hex: String): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (e: Exception) {
    Color(0xFF37474F)
}

@Composable
private fun LogCard(lines: List<String>) {
    if (lines.isEmpty()) return
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            lines.takeLast(30).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun BackButton(onBack: () -> Unit) {
    OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("Назад в меню") }
}

@Composable
@Suppress("UNUSED_PARAMETER")
fun PlanScreen(
    client: AdbTvClient,
    restoreManager: RestoreManager,
    result: CompatibilityResult?,
    identity: TvIdentity?,
    profiles: List<TvProfile>,
    onBack: () -> Unit
) {
    val candidates = remember(result) { result?.let { CleanupEngine.allowedScope(it) }.orEmpty() }
    if (identity == null || result == null || candidates.isEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.blockGap)) {
            StatusBanner(tone = Tone.BLOCKED, title = tierTitle(result), message = tierSummary(result))
            SecondaryButton(text = "Назад", onClick = onBack, modifier = Modifier.fillMaxWidth())
        }
        return
    }

    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val engine = remember(client, restoreManager) { CleanupEngine(client.context, client, restoreManager) }
    val fingerprint = identity.fingerprintRaw
    var states by remember(result, fingerprint) { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    var protection by remember(result, fingerprint) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var usage by remember(result, fingerprint) { mutableStateOf<Map<String, UsageHint>>(emptyMap()) }
    var selected by remember(result, fingerprint) { mutableStateOf<Set<String>>(emptySet()) }
    var confirmation by remember(result, fingerprint) { mutableStateOf<Set<String>>(emptySet()) }
    var busy by remember { mutableStateOf(false) }
    var loaded by remember(result, fingerprint) { mutableStateOf(false) }
    var report by remember { mutableStateOf<CleanupReport?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf("") }
    var refresh by remember { mutableStateOf(0) }

    LaunchedEffect(engine, result, fingerprint, refresh) {
        selected = emptySet()
        confirmation = emptySet()
        errorText = null
        loaded = false
        try {
            withContext(Dispatchers.IO) {
                val live = client.readIdentity()
                check(CleanupEngine.sameFirmware(fingerprint, live.fingerprintRaw)) {
                    "Прошивка изменилась. Переподключитесь и откройте план снова."
                }
                val installed = client.listPackageStates().associate { it.packageName to it.disabled }
                val present = candidates.intersect(installed.keys)
                val never = Registry.loadUniversalSafe(client.context).neverList
                val blocked = CleanupEngine.selectionBlockers(result, present, never)
                    .associate { it.packageName to it.reason }
                val toCheck = present.filter { installed[it] == false && it !in blocked }.toSet()
                val roles = if (toCheck.isEmpty()) emptyMap() else engine.protectedRoles(toCheck)
                states = installed
                protection = blocked + roles
                loaded = true
                val optional = toCheck - roles.keys
                usage = if (optional.isEmpty()) emptyMap() else try {
                    val (output, code) = client.shell("dumpsys usagestats")
                    if (code == 0) parseUsageHints(output, optional) else emptyMap()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyMap()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            errorText = e.message ?: "Не удалось проверить приложения телевизора."
        }
    }

    val rows = candidates.filter { it in states }.map { pkg ->
        val reason = protection[pkg]
        val alreadyDisabled = states[pkg] == true
        PackageItemUi(
            packageName = pkg,
            title = pkg,
            section = when {
                reason != null -> "Защищено"
                alreadyDisabled -> "Отключено"
                else -> "Доступно для отключения"
            },
            checked = pkg in selected,
            blocked = !loaded || reason != null,
            blockedReason = reason,
            disabled = alreadyDisabled,
            subtitle = if (reason == null && !alreadyDisabled)
                usage[pkg]?.summary() ?: "История использования неизвестна" else null
        )
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
        if (!loaded && errorText == null) Text("Проверяю приложения и системные функции телевизора…")
        if (rows.isEmpty() && loaded) Text("На телевизоре нет пакетов из проверенного списка.")
        PackageList(
            items = rows,
            onToggle = { pkg ->
                if (!busy && loaded && states[pkg] == false && pkg !in protection) {
                    selected = if (pkg in selected) selected - pkg else selected + pkg
                }
            },
            modifier = Modifier.weight(1f),
            footer = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.s)) {
                    if (busy && progress.isNotBlank()) {
                        StatusBanner(tone = Tone.ACCENT, title = "Выполняю", message = progress)
                    }
                    errorText?.let {
                        StatusBanner(tone = Tone.DANGER, title = "Не удалось проверить план", message = it)
                    }
                    report?.let { ReportCard(it) }
                    PrimaryButton(
                        text = "Проверить выбранные приложения (${selected.size})",
                        onClick = { confirmation = selected.toSet() },
                        enabled = loaded && !busy && selected.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    SecondaryButton(text = "Назад", onClick = { if (!busy) onBack() },
                        modifier = Modifier.fillMaxWidth())
                }
            }
        )
    }

    ConfirmSheet(
        visible = confirmation.isNotEmpty(),
        title = "Отключить выбранные приложения?",
        message = "Создадим точку восстановления и отключим ${confirmation.size} приложений. " +
            "Их можно включить снова.\n\n" + confirmation.joinToString("\n"),
        confirmLabel = "Отключить",
        destructive = true,
        onConfirm = {
            val approved = confirmation
            confirmation = emptySet()
            if (approved.isNotEmpty() && !busy) {
                busy = true
                progress = ""
                report = null
                scope.launch {
                    try {
                        report = engine.execute(approved, fingerprint) { message ->
                            scope.launch { progress = message }
                        }
                    } finally {
                        busy = false
                        refresh++
                    }
                }
            }
        },
        onDismiss = { confirmation = emptySet() }
    )
}

@Composable
private fun ReportCard(report: CleanupReport) {
    val d = LocalDesign.current
    SectionCard(title = if (report.success) "Готово" else "Очистка прервана") {
        Text(report.messageRu, style = d.type.body, color = d.colors.onSurface)
        report.disabledNow.forEach { pkg -> ListRow(title = pkg, showChevron = false) }
        report.blockedPackages.forEach { p ->
            ListRow(title = p.packageName, subtitle = p.reason, showChevron = false)
        }
        report.restorePointId?.let { InfoRow("Точка восстановления", it, mono = true) }
    }
}


@Composable
fun ThemesScreen(
    client: AdbTvClient,
    context: Context,
    themes: List<TvTheme>,
    supported: Boolean,
    connected: Boolean,
    identity: TvIdentity?,
    evaluate: (TvIdentity) -> CompatibilityResult,
    onBack: () -> Unit
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val log = remember { mutableStateListOf<String>() }
    var busyId by remember { mutableStateOf<String?>(null) }
    val applier = remember(client) { ThemeApplier(context.applicationContext, client) }

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Темы CleanYourTV доступны на телевизоре с точным профилем.")
        if (!supported || !connected) {
            Text("Сейчас темы недоступны: нужно подключённое ТВ с точным профилем.", fontWeight = FontWeight.SemiBold)
        }
        OutlinedButton(
            onClick = {
                busyId = "reset"
                scope.launch {
                    try {
                        requireDesignTarget(client, identity, evaluate)
                        val r = applier.reset { msg -> scope.launch(Dispatchers.Main) { log.add(msg) } }
                        log.add(r.getOrThrow())
                    } catch (e: Exception) {
                        log.add("Ошибка сброса: ${e.message}")
                    } finally {
                        busyId = null
                    }
                }
            },
            enabled = connected && supported && busyId == null,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Сбросить тему к заводской") }

        themes.forEach { theme ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(theme.id, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(
                            if (theme.hasWallpaper) "с обоями" else "без обоев",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (theme.hasWallpaper) {
                        val bmp = remember(theme.id) { loadWallpaperBitmap(context, theme.id) }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Обои темы ${theme.id}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(110.dp).padding(top = 6.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = {
                            busyId = theme.id
                            scope.launch {
                                try {
                                    requireDesignTarget(client, identity, evaluate)
                                    val r = applier.apply(theme) { msg ->
                                        scope.launch(Dispatchers.Main) { log.add(msg) }
                                    }
                                    log.add(r.fold({ it }, { "Ошибка применения темы: ${it.message}" }))
                                } catch (e: Exception) {
                                    log.add("Ошибка: ${e.message}")
                                } finally { busyId = null }
                            }
                        },
                        enabled = connected && supported && busyId == null,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (busyId == theme.id) "Применяю…" else "Применить тему") }
                }
            }
        }
        LogCard(log)
        BackButton(onBack)
    }
}

private fun loadWallpaperBitmap(context: Context, themeId: String): android.graphics.Bitmap? {
    return try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.assets.open("themes/$themeId/wallpaper.jpg").use { BitmapFactory.decodeStream(it, null, opts) }
        opts.inSampleSize = calculateSampleSize(opts, 480, 270)
        opts.inJustDecodeBounds = false
        context.assets.open("themes/$themeId/wallpaper.jpg").use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (e: Exception) { null }
}

private fun calculateSampleSize(opts: BitmapFactory.Options, reqW: Int, reqH: Int): Int {
    var size = 1
    while (opts.outWidth / size > reqW * 2 || opts.outHeight / size > reqH * 2) size *= 2
    return size
}

/** Обои стиля из assets по произвольному пути (например, "styles/apple-tv/wallpaper.jpg"). */
private fun loadStyleWallpaper(context: Context, assetPath: String): android.graphics.Bitmap? {
    return try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.assets.open(assetPath).use { BitmapFactory.decodeStream(it, null, opts) }
        opts.inSampleSize = calculateSampleSize(opts, 640, 360)
        opts.inJustDecodeBounds = false
        context.assets.open(assetPath).use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (e: Exception) {
        null
    }
}

@Composable
fun RestoreScreen(
    client: AdbTvClient,
    restoreManager: RestoreManager,
    connected: Boolean,
    evaluate: (TvIdentity) -> CompatibilityResult,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val log = remember { mutableStateListOf<String>() }
    var points by remember { mutableStateOf(restoreManager.list()) }
    var busy by remember { mutableStateOf(false) }

    suspend fun requireRestoreTarget(point: RestorePoint): TvIdentity {
        val live = client.readIdentity()
        check(tierKind(evaluate(live)) == TierKind.EXACT && point.deviceKey != null &&
            point.fingerprint == live.fingerprintRaw && HomeApproval.readKey(client, live) == point.deviceKey
        ) {
            "Подключите тот же телевизор с проверенной прошивкой. Старые точки без привязки недоступны."
        }
        return live
    }

    fun restore(pointId: String, homeOnly: Boolean) {
        busy = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    val point = restoreManager.load(pointId) ?: error("Точка восстановления не найдена.")
                    val live = requireRestoreTarget(point)
                    val failures = mutableListOf<String>()
                    if (!homeOnly && point.states.isNotEmpty()) {
                        val toEnable = point.states.filterValues { !it }.keys
                        val current = client.listPackageStates().associate { it.packageName to it.disabled }
                        toEnable.filter { current[it] == true }.forEach { client.enable(it) }
                        val after = client.listPackageStates().associate { it.packageName to it.disabled }
                        failures.addAll(toEnable.filter { after[it] != false })
                    }
                    point.homeComponent?.let { home ->
                        check(HomeApproval.revoke(context, client, live)) {
                            "Не удалось отключить автоматический возврат TvHome."
                        }
                        val expected = ComponentName.unflattenFromString(home)
                        suspend fun matchesHome(): Boolean = expected != null &&
                            client.currentHomeComponent()?.let(ComponentName::unflattenFromString) == expected
                        if (!matchesHome()) client.setHomeActivity(home)
                        if (!matchesHome()) failures.add("домашний экран")
                    }
                    if (failures.isEmpty()) "Исходное состояние восстановлено."
                    else "Не удалось восстановить: ${failures.joinToString()}. Можно повторить."
                }
                log.add(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.add("Восстановление прервано: ${e.message}. После подключения можно повторить.")
            } finally {
                busy = false
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Точка создаётся перед очисткой или сменой домашнего экрана. Выберите действие, которое хотите отменить.")
        if (!connected) Text("Подключите ТВ, чтобы выполнять восстановление.", fontWeight = FontWeight.SemiBold)
        if (points.isEmpty()) Text("Точек восстановления пока нет.")
        points.forEach { p ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(10.dp)) {
                    Text(p.id, fontWeight = FontWeight.SemiBold)
                    Text("Создана: ${p.createdAt} · профиль: ${p.profileId}", style = MaterialTheme.typography.bodySmall)
                    Text("Пакетов в снимке: ${p.states.size} · HOME: ${p.homeComponent ?: "—"}", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = { restore(p.id, false) }, enabled = connected && !busy && p.deviceKey != null, modifier = Modifier.fillMaxWidth()
                    ) { Text("Вернуть как было") }
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { restore(p.id, true) }, enabled = connected && !busy && p.homeComponent != null && p.deviceKey != null, modifier = Modifier.fillMaxWidth()
                    ) { Text("Вернуть только домашний экран") }
                }
            }
        }
        OutlinedButton(onClick = { points = restoreManager.list() }, modifier = Modifier.fillMaxWidth()) { Text("Обновить список") }
        LogCard(log)
        BackButton(onBack)
    }
}

@Composable
fun SettingsScreen(
    client: AdbTvClient,
    context: Context,
    appearance: Appearance,
    onAppearance: (Appearance) -> Unit,
    profilesCount: Int,
    fullCount: Int,
    dbConfirmedCount: Int,
    reviewCount: Int,
    themesCount: Int,
    upstreamCommit: String,
    catalogVersion: String,
    catalogCommit: String,
    catalogSource: String,
    catalogCount: Int,
    updateState: String,
    updating: Boolean,
    vaultReportPath: String,
    vaultSnapshotCount: Int,
    vaultState: String,
    onCheckUpdates: () -> Unit,
    onExportVault: () -> Unit,
    onBack: () -> Unit,
    onWipe: () -> Unit
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    val d = LocalDesign.current
    val confirmed = fullCount + dbConfirmedCount
    val versionName = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
        } catch (e: Exception) { "?" }
    }
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Spacing.blockGap)
    ) {
        SectionCard(title = "Оформление") {
            SegmentedPill(
                entries = segmentsOf(*Appearance.entries.map { it.labelRu() }.toTypedArray()),
                selectedIndex = Appearance.entries.indexOf(appearance),
                onSelect = { onAppearance(Appearance.entries[it]) }
            )
        }
        SectionCard(title = "База моделей") {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                StatTile("подтверждено", confirmed.toString(), Modifier.weight(1f), Tone.SUCCESS)
                StatTile("нужны данные с ТВ", reviewCount.toString(), Modifier.weight(1f), Tone.WARNING)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                StatTile("всего моделей", profilesCount.toString(), Modifier.weight(1f))
                StatTile("тем", themesCount.toString(), Modifier.weight(1f))
            }
            InfoRow("Версия каталога", catalogVersion.ifBlank { "неизвестно" }, mono = true)
            InfoRow("Источник", catalogSource)
            InfoRow("Коммит", catalogCommit.take(8).ifBlank { "неизвестно" }, mono = true)
            InfoRow("Моделей в каталоге", catalogCount.toString())
            PrimaryButton(
                text = if (updating) "Проверяю обновления…" else "Проверить обновления на GitHub",
                onClick = onCheckUpdates,
                enabled = !updating,
                loading = updating,
                modifier = Modifier.fillMaxWidth()
            )
            if (updateState.isNotBlank()) {
                Text(updateState, style = d.type.bodySmall, color = d.colors.onSurfaceMuted)
            }
        }
        SectionCard(title = "Данные подключённых ТВ") {
            InfoRow("Снимков сохранено", vaultSnapshotCount.toString())
            InfoRow("Файл", vaultReportPath, mono = true)
            SecondaryButton(
                text = "Сохранить данные ТВ в файл",
                onClick = onExportVault,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "Файл лежит в Android/data/ru.tvCleaner.style/files/inventory/ — его можно забрать " +
                    "по ADB (adb pull) или файловым менеджером; обычно копия появляется и в Downloads.",
                style = d.type.bodySmall,
                color = d.colors.onSurfaceMuted
            )
            if (vaultState.isNotBlank()) {
                Text(vaultState, style = d.type.bodySmall, color = d.colors.onSurfaceMuted)
            }
        }
        SectionCard(title = "Версия и источники") {
            InfoRow("Версия приложения", versionName, mono = true)
            InfoRow("Каталог профилей", upstreamCommit.take(12).ifBlank { "неизвестно" }, mono = true)
            InfoRow("Домашний экран", "CleanYourTV 3.7 (com.gathin.tvhome)")
        }
        SectionCard(title = "Лицензии") {
            Text(
                "Профили и темы: проект Gathin23/cleanyourtv (см. upstream.lock в проекте).",
                style = d.type.bodySmall,
                color = d.colors.onSurfaceMuted
            )
            Text(
                "ADB-клиент: dadb 2.0.0 (Apache-2.0). Библиотеки AndroidX/Compose — Apache-2.0.",
                style = d.type.bodySmall,
                color = d.colors.onSurfaceMuted
            )
        }
        SecondaryButton(
            text = "Удалить ключи ADB",
            onClick = {
                scope.launch(Dispatchers.IO) { client.deleteKeys() }
                msg = "Ключи ADB удалены с телефона. При следующем подключении создастся новая пара " +
                    "ключей, и ТВ попросит разрешение снова."
            },
            modifier = Modifier.fillMaxWidth()
        )
        SecondaryButton(
            text = "Удалить все сохранённые данные",
            onClick = {
                scope.launch(Dispatchers.IO) {
                    File(context.filesDir, "restores").deleteRecursively()
                    File(context.filesDir, "designs").deleteRecursively()
                    AtomicFile(File(context.filesDir, "designer-wallpaper.jpg")).delete()
                    context.getSharedPreferences("tv_design", Context.MODE_PRIVATE).edit().clear().apply()
                    File(context.filesDir, "theme-backups").deleteRecursively()
                    client.deleteKeys()
                }
                msg = "Сохранённые данные удалены: точки восстановления, макеты, резервные темы и ключи ADB."
                onWipe()
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (msg.isNotBlank()) {
            StatusBanner(tone = Tone.ACCENT, title = "Готово", message = msg)
        }
        SecondaryButton(text = "Назад", onClick = onBack, modifier = Modifier.fillMaxWidth())
    }
}


/** Макет домашнего экрана ТВ: часы, две строки плиток и док в цветах стиля. */
@Composable
private fun TvHomeMock(style: TvStyle, context: Context) {
    val cols = runCatching { JSONObject(style.configJson).optInt("columns", 5) }
        .getOrDefault(5).coerceIn(3, 6)
    val bg = parseColor(style.background)
    val tile = parseColor(style.tile)
    val accent = parseColor(style.accent)
    val dock = parseColor(style.dock)
    val text = parseColor(style.text)
    val wallpaper = remember(style.id) {
        if (style.wallpaperAsset.isBlank()) null else loadStyleWallpaper(context, style.wallpaperAsset)
    }
    val tileShape = RoundedCornerShape(8.dp)
    Card(Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(bg)
        ) {
            if (wallpaper != null) {
                Image(
                    bitmap = wallpaper.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize()
                )
                // Затемнение, чтобы плитки читались поверх обоев.
                Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.28f)))
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Text("21:40", color = text, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "СР, 12 ДЕК",
                            color = text.copy(alpha = 0.55f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .background(accent.copy(alpha = 0.18f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("Wi-Fi", color = accent, style = MaterialTheme.typography.labelSmall)
                    }
                }
                for (row in 0 until 2) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                        repeat(cols) { i ->
                            val focused = row == 0 && i == 0
                            Box(
                                modifier = Modifier.weight(1f).height(30.dp)
                                    .background(if (focused) accent.copy(alpha = 0.9f) else tile, tileShape)
                                    .then(
                                        if (focused) Modifier.border(1.dp, Color.White.copy(alpha = 0.35f), tileShape)
                                        else Modifier
                                    )
                                    .padding(4.dp)
                            ) {
                                Box(
                                    Modifier.size(10.dp)
                                        .background(accent.copy(alpha = 0.7f), RoundedCornerShape(3.dp))
                                )
                            }
                        }
                    }
                }
            }
            Column(modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.fillMaxWidth()
                        .background(dock.copy(alpha = 0.92f), RoundedCornerShape(12.dp))
                        .padding(6.dp)
                ) {
                    repeat(cols) { i ->
                        Box(
                            Modifier.weight(1f).height(18.dp)
                                .background(if (i == 0) accent else tile, RoundedCornerShape(6.dp))
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TvStylesScreen(
    client: AdbTvClient,
    context: Context,
    styles: List<TvStyle>,
    supported: Boolean,
    connected: Boolean,
    identity: TvIdentity?,
    evaluate: (TvIdentity) -> CompatibilityResult,
    onDesign: () -> Unit,
    onBack: () -> Unit
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val log = remember { mutableStateListOf<String>() }
    var busyId by remember { mutableStateOf<String?>(null) }
    val applier = remember(client) { ThemeApplier(context.applicationContext, client) }
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SecondaryButton("Открыть конструктор", onClick = onDesign, enabled = busyId == null)

        if (!connected) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Телевизор не подключён", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Сначала подключитесь на главном экране.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted
                    )
                }
            }
        } else if (!supported) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Этот телевизор пока не подтверждён", fontWeight = FontWeight.SemiBold)
                    Text(
                        "Стили не ставятся, пока профиль не проверен — так ТВ не сломается.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted
                    )
                }
            }
        }

        styles.forEach { style ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    TvHomeMock(style, context)
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            style.title,
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Spacer(Modifier.weight(1f))
                        if (style.resetsToDefault) {
                            Box(
                                Modifier
                                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text("заводской", color = muted, style = MaterialTheme.typography.labelSmall)
                            }
                        } else if (style.hasWallpaper) {
                            val accent = parseColor(style.accent)
                            Box(
                                Modifier
                                    .background(accent.copy(alpha = 0.18f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text("обои внутри", color = accent, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(style.description, style = MaterialTheme.typography.bodySmall, color = muted)
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            busyId = style.id
                            scope.launch {
                                try {
                                    requireDesignTarget(client, identity, evaluate)
                                    val r = if (style.resetsToDefault) {
                                        applier.reset { msg ->
                                            scope.launch(Dispatchers.Main) { log.add(msg) }
                                        }
                                    } else {
                                        applier.applyConfig(
                                            label = style.title,
                                            configJson = style.configJson,
                                            wallpaperAsset = style.wallpaperAsset.ifBlank { null }
                                        ) { msg ->
                                            scope.launch(Dispatchers.Main) { log.add(msg) }
                                        }
                                    }
                                    log.add(r.fold({ it }, { "Ошибка: ${it.message}" }))
                                } catch (e: Exception) {
                                    log.add("Ошибка: ${e.message}")
                                } finally {
                                    busyId = null
                                }
                            }
                        },
                        enabled = connected && supported && busyId == null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            when {
                                busyId == style.id && style.resetsToDefault -> "Возвращаю стандарт…"
                                busyId == style.id -> "Ставлю на телевизор…"
                                style.resetsToDefault -> "Вернуть стандарт CleanYourTV"
                                else -> "Поставить на телевизор"
                            }
                        )
                    }
                }
            }
        }

        OutlinedButton(
            onClick = {
                busyId = "reset"
                scope.launch {
                    val r = applier.reset { msg -> scope.launch(Dispatchers.Main) { log.add(msg) } }
                    log.add(r.fold({ it }, { "Ошибка сброса: ${it.message}" }))
                    busyId = null
                }
            },
            enabled = connected && supported && busyId == null,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Вернуть заводской вид телевизора") }

        LogCard(log)
        BackButton(onBack)
    }
}

/** Справочник моделей ТВ из базы CleanYourTV: только просмотр, ничего на ТВ не применяется. */
@Composable
fun ModelsScreen(profiles: List<TvProfile>, identity: TvIdentity?, onBack: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    val normalized = query.trim()
    val visible = remember(profiles, normalized) {
        if (normalized.isEmpty()) profiles.take(40)
        else profiles.filter { p ->
            p.brandText.contains(normalized, ignoreCase = true) ||
                p.tvText.contains(normalized, ignoreCase = true) ||
                p.osText.contains(normalized, ignoreCase = true)
        }.take(60)
    }
    val confirmedCount = remember(profiles) {
        profiles.count { it.compatibilityStatus == "DB_CONFIRMED" }
    }
    val connectedFingerprint = identity?.fingerprintRaw?.trim()

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "Список из базы CleanYourTV: для каждой модели — что отключается и на что смотреть. " +
                "Ваш телевизор ищется по точному совпадению прошивки.",
            style = MaterialTheme.typography.bodySmall,
            color = muted
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Поиск по марке и модели") },
            placeholder = { Text("Например: TCL, Sony, Hisense") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        Text(
            "Всего моделей: ${profiles.size} · подтверждено базой: $confirmedCount",
            style = MaterialTheme.typography.bodySmall,
            color = muted
        )
        if (visible.isEmpty()) {
            Text(
                "Ничего не найдено. Попробуйте другую марку или модель.",
                style = MaterialTheme.typography.bodySmall,
                color = muted
            )
        }
        visible.forEach { profile ->
            val fp = profile.fingerprint
            val isMine = connectedFingerprint != null && fp != null &&
                connectedFingerprint == fp.raw.trim()
            val dbConfirmed = profile.compatibilityStatus == "DB_CONFIRMED"
            var expanded by remember(profile.profileId) { mutableStateOf(false) }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(profile.brandText, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Box(
                            Modifier
                                .background(
                                    if (dbConfirmed) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                    RoundedCornerShape(6.dp)
                                )
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                if (dbConfirmed) "подтверждено" else "неполные данные",
                                color = if (dbConfirmed) MaterialTheme.colorScheme.primary else muted,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    Text(
                        if (profile.tvText.length > 120) profile.tvText.take(120) + "…" else profile.tvText,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "${profile.osText} · пакетов: ${profile.packages.size}",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted
                    )
                    if (isMine) {
                        Text(
                            "Это ваш телевизор",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (profile.readmeExcerpt.isNotBlank()) {
                        val excerpt = profile.readmeExcerpt
                        if (expanded) {
                            Text(excerpt.take(1400), style = MaterialTheme.typography.bodySmall)
                            Text(
                                "Свернуть",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.clickable { expanded = false }
                            )
                        } else {
                            Text(
                                if (excerpt.length > 240) excerpt.take(240) + "…" else excerpt,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                "Показать инструкцию",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.clickable { expanded = true }
                            )
                        }
                    }
                    if (profile.themeConfigJson.isNotBlank()) {
                        Text(
                            "Есть готовый config.json модели",
                            style = MaterialTheme.typography.bodySmall,
                            color = muted
                        )
                    }
                }
            }
        }
        BackButton(onBack)
    }
}

