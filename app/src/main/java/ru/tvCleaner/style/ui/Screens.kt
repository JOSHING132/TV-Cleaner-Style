package ru.tvCleaner.style.ui

import android.content.Context
import android.graphics.BitmapFactory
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.tvCleaner.style.adb.AdbTvClient
import ru.tvCleaner.style.backup.RestoreManager
import ru.tvCleaner.style.compat.CompatibilityEngine
import ru.tvCleaner.style.engine.CleanupEngine
import ru.tvCleaner.style.model.DesignTile
import ru.tvCleaner.style.model.PackageState
import ru.tvCleaner.style.model.TvIdentity
import ru.tvCleaner.style.model.TvProfile
import ru.tvCleaner.style.model.TvStyle
import ru.tvCleaner.style.model.TvTheme
import ru.tvCleaner.style.theme.ThemeApplier
import java.io.File

private val TILE_COLORS = listOf(
    "#1565C0", "#2E7D32", "#EF6C00", "#6A1B9A", "#00838F", "#AD1457", "#5D4037", "#283593"
)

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
fun PlanScreen(
    client: AdbTvClient,
    restoreManager: RestoreManager,
    profile: TvProfile?,
    identity: TvIdentity?,
    profiles: List<TvProfile>,
    onBack: () -> Unit
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val log = remember { mutableStateListOf<String>() }
    var states by remember { mutableStateOf<List<PackageState>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var busy by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (profile != null) {
            selected = profile.packages.toSet() - profile.denylistHits
            states = withContext(Dispatchers.IO) { runCatching { client.listPackageStates() }.getOrDefault(emptyList()) }
            loaded = true
        }
    }

    if (profile == null || identity == null) {
        Column(Modifier.fillMaxWidth().padding(4.dp)) {
            Text("Сначала подключите поддерживаемое ТВ.")
            Spacer(Modifier.height(8.dp)); BackButton(onBack)
        }
        return
    }

    val stateByName = states.associate { it.packageName to it.disabled }

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("План очистки: ${profile.tvText}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Что и как делать (из базы CleanYourTV)",
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleSmall
                )
                val instruction = profile.readmeExcerpt.ifBlank { profile.notes }
                Text(
                    when {
                        instruction.isBlank() -> "Для этой модели в базе нет отдельной инструкции."
                        instruction.length > 900 -> instruction.take(900) + "…"
                        else -> instruction
                    },
                    style = MaterialTheme.typography.bodySmall
                )
                if (profile.compatibilityStatus == "DB_CONFIRMED") {
                    Text(
                        "Профиль подтверждён базой CleanYourTV (${profile.profileId})",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Text("Ничего не будет удалено безвозвратно: пакеты отключаются только для пользователя 0, а перед началом создастся точка восстановления. Снимите галочки, если не хотите трогать пакет.")
        if (!loaded) Text("Читаю состояние пакетов на ТВ…")

        profile.packages.forEach { pkg ->
            val denied = pkg in profile.denylistHits
            val guarded = pkg in CleanupEngine.GUARDED
            val alreadyDisabled = stateByName[pkg] == true
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Checkbox(
                    checked = if (denied) false else pkg in selected,
                    enabled = !denied && !busy,
                    onCheckedChange = { on ->
                        selected = if (on) selected + pkg else selected - pkg
                    }
                )
                Column(Modifier.weight(1f)) {
                    Text(pkg, style = MaterialTheme.typography.bodyMedium)
                    val note = when {
                        denied -> "В блок-листе ядра: отключение запрещено."
                        alreadyDisabled -> "Уже отключён на ТВ."
                        guarded -> "Стоковый компонент домашнего экрана: отключится только после проверки нового HOME."
                        stateByName.containsKey(pkg) -> "Установлен на ТВ, включён."
                        else -> "На этом ТВ не найден (пропустится при выполнении)."
                    }
                    Text(note, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Button(
            onClick = {
                busy = true
                scope.launch {
                    try {
                        val fresh = withContext(Dispatchers.IO) { client.readIdentity() }
                        val check = withContext(Dispatchers.Default) {
                            CompatibilityEngine.evaluate(fresh, profiles)
                        }
                        if (!check.isSupported) {
                            log.add("Повторная проверка не пройдена (${check.status}): ${check.messageRu}")
                            busy = false
                            return@launch
                        }
                        val engine = CleanupEngine(client.context, client, restoreManager)
                        val report = engine.execute(
                            profile = check.profile!!,
                            selected = selected.toList(),
                            fingerprintRaw = fresh.fingerprintRaw,
                            onProgress = { msg -> scope.launch(Dispatchers.Main) { log.add(msg) } }
                        )
                        log.add(report.messageRu)
                    } catch (e: Exception) {
                        log.add("Ошибка: ${e.message}")
                    } finally { busy = false }
                }
            },
            enabled = !busy && selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "Выполняю…" else "Создать точку восстановления и выполнить очистку") }

        LogCard(log)
        BackButton(onBack)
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
    profiles: List<TvProfile>,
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
        Text("Готовые темы CleanYourTV", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Темы встроены в приложение и работают офлайн. Применение требует установленного домашнего экрана CleanYourTV (выполните очистку) и подключённого поддерживаемого ТВ.")
        if (!supported || !connected) {
            Text("Сейчас темы недоступны: нужно подключённое ТВ с точным профилем.", fontWeight = FontWeight.SemiBold)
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
                                    val fresh = withContext(Dispatchers.IO) { client.readIdentity() }
                                    val check = withContext(Dispatchers.Default) {
                                        CompatibilityEngine.evaluate(fresh, profiles)
                                    }
                                    if (!check.isSupported) {
                                        log.add("Проверка не пройдена: ${check.messageRu}")
                                        busyId = null
                                        return@launch
                                    }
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
fun DesignScreen(
    client: AdbTvClient,
    context: Context,
    connected: Boolean,
    supported: Boolean,
    onBack: () -> Unit
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val log = remember { mutableStateListOf<String>() }
    val tiles = remember { mutableStateListOf<DesignTile>() }
    var selectedIndex by remember { mutableStateOf(-1) }
    var manualPkg by remember { mutableStateOf("") }
    var manualLabel by remember { mutableStateOf("") }
    var tvApps by remember { mutableStateOf<List<PackageState>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }

    fun renumber() {
        for (i in tiles.indices) tiles[i] = tiles[i].copy(position = i)
    }

    fun addTile(pkg: String, label: String) {
        if (pkg.isBlank()) { log.add("Укажите имя пакета."); return }
        if (tiles.any { it.packageName == pkg }) { log.add("Плитка для $pkg уже есть."); return }
        if (tiles.size >= 10) { log.add("Макет 5×2: максимум 10 плиток."); return }
        tiles.add(DesignTile(pkg.trim(), label.ifBlank { pkg.trim() }, TILE_COLORS[tiles.size % TILE_COLORS.size], tiles.size))
        selectedIndex = tiles.lastIndex
        log.add("Добавлено: $pkg")
    }

    fun move(from: Int, to: Int) {
        if (from !in tiles.indices || to !in tiles.indices || from == to) return
        val item = tiles.removeAt(from)
        tiles.add(to, item)
        selectedIndex = to
        renumber()
    }

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Мой дизайн домашнего экрана", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Соберите плитки для домашнего экрана ТВ (сетка 5×2). Затем сохраните макет и отправьте на ТВ.")

        // Предпросмотр сетки 5x2
        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            modifier = Modifier.fillMaxWidth().height(150.dp),
            userScrollEnabled = false,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(tiles) { index, tile ->
                val isSel = index == selectedIndex
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .background(parseColor(tile.color))
                        .clickable { selectedIndex = index }
                        .padding(4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(tile.label.take(12), color = Color.White, style = MaterialTheme.typography.bodySmall)
                    if (isSel) Text("▸", color = Color.White)
                }
            }
        }
        Text("Плиток: ${tiles.size}/10. Нажмите плитку, чтобы выбрать.")

        if (selectedIndex in tiles.indices) {
            val tile = tiles[selectedIndex]
            Text("Выбрано: ${tile.packageName}", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { move(selectedIndex, selectedIndex - 5) }, modifier = Modifier.weight(1f)) { Text("↑") }
                OutlinedButton(onClick = { move(selectedIndex, selectedIndex - 1) }, modifier = Modifier.weight(1f)) { Text("←") }
                OutlinedButton(onClick = { move(selectedIndex, selectedIndex + 1) }, modifier = Modifier.weight(1f)) { Text("→") }
                OutlinedButton(onClick = { move(selectedIndex, selectedIndex + 5) }, modifier = Modifier.weight(1f)) { Text("↓") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        val cur = TILE_COLORS.indexOf(tile.color).let { if (it < 0) 0 else it }
                        tiles[selectedIndex] = tile.copy(color = TILE_COLORS[(cur + 1) % TILE_COLORS.size])
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Цвет") }
                OutlinedButton(
                    onClick = {
                        tiles.removeAt(selectedIndex)
                        selectedIndex = -1
                        renumber()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Удалить") }
            }
        }

        OutlinedButton(
            onClick = {
                busy = true
                scope.launch {
                    try {
                        tvApps = withContext(Dispatchers.IO) { client.listPackageStates() }
                        log.add("Получено с ТВ пакетов: ${tvApps.size}. Нажмите пакет ниже, чтобы добавить плитку.")
                    } catch (e: Exception) { log.add("Ошибка чтения пакетов ТВ: ${e.message}") }
                    busy = false
                }
            },
            enabled = connected && !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Загрузить приложения с ТВ") }

        if (tvApps.isNotEmpty()) {
            Text("Пакеты с ТВ (нажмите, чтобы добавить):", fontWeight = FontWeight.SemiBold)
            tvApps.take(60).forEach { st ->
                Text(
                    st.packageName + if (st.disabled) " (отключён)" else "",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.fillMaxWidth().clickable { addTile(st.packageName, st.packageName.substringAfterLast('.')) }.padding(vertical = 3.dp)
                )
            }
            if (tvApps.size > 60) Text("Показаны первые 60. Остальные можно добавить вручную по имени пакета.")
        }

        OutlinedTextField(value = manualPkg, onValueChange = { manualPkg = it }, label = { Text("Имя пакета вручную") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedTextField(value = manualLabel, onValueChange = { manualLabel = it }, label = { Text("Подпись (необязательно)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        OutlinedButton(onClick = { addTile(manualPkg, manualLabel); manualPkg = ""; manualLabel = "" }, modifier = Modifier.fillMaxWidth()) {
            Text("Добавить плитку вручную")
        }

        Button(
            onClick = {
                val dir = File(context.filesDir, "designs").apply { mkdirs() }
                val arr = JSONArray()
                tiles.forEach { t ->
                    arr.put(JSONObject().put("package", t.packageName).put("label", t.label).put("color", t.color).put("position", t.position))
                }
                val layout = JSONObject().put("schemaVersion", 1).put("tiles", arr)
                val f = File(dir, "layout-${System.currentTimeMillis()}.json")
                f.writeText(layout.toString(2), Charsets.UTF_8)
                log.add("Макет сохранён на телефоне: ${f.name} (плиток: ${tiles.size})")
            },
            enabled = tiles.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Сохранить макет на телефоне") }

        Button(
            onClick = {
                busy = true
                scope.launch {
                    try {
                        val dir = File(context.filesDir, "designs").apply { mkdirs() }
                        val arr = JSONArray()
                        tiles.forEach { t ->
                            arr.put(JSONObject().put("package", t.packageName).put("label", t.label).put("color", t.color).put("position", t.position))
                        }
                        val layout = JSONObject().put("schemaVersion", 1).put("tiles", arr)
                        val local = File(dir, "layout.json").apply { writeText(layout.toString(2), Charsets.UTF_8) }
                        val r = withContext(Dispatchers.IO) {
                            client.pushFile(local, "${ThemeApplier.REMOTE_DIR}/layout.json")
                        }
                        if (r.isSuccess) {
                            log.add("layout.json отправлен на ТВ (${tiles.size} плиток).")
                            log.add("Честно: чтение layout.json самим лаунчером — Фаза 9 (нужна пересборка лаунчера с runtime-чтением макетов). Сейчас лаунчер показывает темы из config.json, а макет хранится на ТВ готовым к применению.")
                        } else {
                            log.add("Не удалось отправить макет: ${r.exceptionOrNull()?.message}")
                        }
                    } catch (e: Exception) { log.add("Ошибка: ${e.message}") }
                    busy = false
                }
            },
            enabled = connected && supported && tiles.isNotEmpty() && !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Отправить макет на ТВ") }

        LogCard(log)
        BackButton(onBack)
    }
}

@Composable
fun RestoreScreen(
    client: AdbTvClient,
    restoreManager: RestoreManager,
    connected: Boolean,
    onBack: () -> Unit
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val log = remember { mutableStateListOf<String>() }
    var points by remember { mutableStateOf(restoreManager.list()) }
    var busy by remember { mutableStateOf(false) }

    fun restoreAll(pointId: String) {
        busy = true
        scope.launch {
            try {
                val point = restoreManager.load(pointId)
                if (point == null) { log.add("Точка восстановления не найдена."); busy = false; return@launch }
                withContext(Dispatchers.IO) {
                    var ok = 0; var fail = 0
                    point.states.forEach { (pkg, wasDisabled) ->
                        val done = if (wasDisabled) client.disableUser(pkg) else client.enable(pkg)
                        if (done) ok++ else fail++
                    }
                    if (!point.homeComponent.isNullOrBlank()) {
                        client.setHomeActivity(point.homeComponent)
                    }
                    log.add("Восстановлено из ${point.id}: применено $ok, ошибок $fail. HOME возвращён: ${point.homeComponent ?: "—"}.")
                }
            } catch (e: Exception) { log.add("Ошибка восстановления: ${e.message}") }
            busy = false
        }
    }

    fun restoreHome(pointId: String) {
        busy = true
        scope.launch {
            try {
                val point = restoreManager.load(pointId)
                val home = point?.homeComponent
                if (home.isNullOrBlank()) { log.add("В точке нет сохранённого HOME."); busy = false; return@launch }
                val ok = withContext(Dispatchers.IO) { client.setHomeActivity(home) }
                log.add(if (ok) "HOME возвращён на $home." else "Не удалось вернуть HOME на $home.")
            } catch (e: Exception) { log.add("Ошибка: ${e.message}") }
            busy = false
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Точки восстановления", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Точка создаётся автоматически перед очисткой. Восстановление возвращает отключённые пакеты и домашний экран к сохранённому состоянию.")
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
                        onClick = { restoreAll(p.id) }, enabled = connected && !busy, modifier = Modifier.fillMaxWidth()
                    ) { Text("Восстановить всё из этой точки") }
                    Spacer(Modifier.height(4.dp))
                    OutlinedButton(
                        onClick = { restoreHome(p.id) }, enabled = connected && !busy, modifier = Modifier.fillMaxWidth()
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
    onCheckUpdates: () -> Unit,
    onBack: () -> Unit,
    onWipe: () -> Unit
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
    val versionName = remember {
        try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
        } catch (e: Exception) { "?" }
    }
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("Настройки и информация", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Версия приложения: $versionName (0.1.0)")
                Text("Версия каталога профилей (upstream): ${upstreamCommit.take(12)}")
                Text("Профилей в базе: $profilesCount, из них FULL_SUPPORTED: $fullCount, подтверждено базой CleanYourTV: $dbConfirmedCount")
                Text("Профилей REVIEW_REQUIRED (точный fingerprint, ждут проверки на ТВ): $reviewCount")
                Text("Тем в базе: $themesCount")
                Text("Домашний экран: CleanYourTV (com.gathin.tvhome), версия 3.7")
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("База моделей", fontWeight = FontWeight.SemiBold)
                Text("Версия: ${catalogVersion.ifBlank { "неизвестно" }}")
                Text("Источник: $catalogSource")
                Text("Коммит: ${catalogCommit.take(8).ifBlank { "неизвестно" }}")
                Text("Моделей: $catalogCount")
                OutlinedButton(
                    onClick = onCheckUpdates,
                    enabled = !updating,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (updating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        }
                        Text(if (updating) "Проверяю обновления…" else "Проверить обновления на GitHub")
                    }
                }
                if (updateState.isNotBlank()) {
                    Text(updateState, style = MaterialTheme.typography.bodySmall, color = muted)
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Лицензии и источники", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("Профили и темы: проект Gathin23/cleanyourtv (репозиторий-источник, см. upstream.lock в проекте).")
                Text("ADB-клиент: dadb 2.0.0 (Apache-2.0). Библиотеки AndroidX/Compose — Apache-2.0.")
            }
        }
        OutlinedButton(
            onClick = {
                scope.launch(Dispatchers.IO) { client.deleteKeys() }
                msg = "Ключи ADB удалены с телефона. При следующем подключении создастся новая пара ключей, и ТВ попросит разрешение снова."
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Удалить ключи ADB") }
        OutlinedButton(
            onClick = {
                scope.launch(Dispatchers.IO) {
                    File(context.filesDir, "restores").deleteRecursively()
                    File(context.filesDir, "designs").deleteRecursively()
                    File(context.filesDir, "theme-backups").deleteRecursively()
                    client.deleteKeys()
                }
                msg = "Сохранённые данные удалены: точки восстановления, макеты, резервные темы и ключи ADB."
                onWipe()
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text("Удалить все сохранённые данные") }
        if (msg.isNotBlank()) Text(msg)
        BackButton(onBack)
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
    profiles: List<TvProfile>,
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
        Text("Стили для телевизора", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            "Готовые оформления домашнего экрана. Всё уже внутри приложения: обои, настройки и сам лаунчер. " +
                "Нажмите кнопку — остальное приложение сделает само.",
            style = MaterialTheme.typography.bodySmall,
            color = muted
        )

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

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Как это работает",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text("1. Приложение проверит телевизор", style = MaterialTheme.typography.bodySmall)
                Text("2. Поставит лаунчер, если его нет", style = MaterialTheme.typography.bodySmall)
                Text("3. Отправит стиль и перезапустит домашний экран", style = MaterialTheme.typography.bodySmall)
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
                                    val fresh = withContext(Dispatchers.IO) { client.readIdentity() }
                                    val check = withContext(Dispatchers.Default) {
                                        CompatibilityEngine.evaluate(fresh, profiles)
                                    }
                                    if (!check.isSupported) {
                                        log.add("Проверка не пройдена: ${check.messageRu}")
                                        busyId = null
                                        return@launch
                                    }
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
        Text("База моделей телевизоров", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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

