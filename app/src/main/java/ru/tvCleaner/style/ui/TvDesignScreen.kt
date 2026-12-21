package ru.tvCleaner.style.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.util.AtomicFile
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import ru.tvCleaner.style.adb.AdbTvClient
import ru.tvCleaner.style.data.HomeApproval
import ru.tvCleaner.style.backup.RestoreManager
import ru.tvCleaner.style.model.CompatibilityResult
import ru.tvCleaner.style.model.TvIdentity
import ru.tvCleaner.style.model.TvStyle
import ru.tvCleaner.style.theme.ThemeApplier
import ru.tvCleaner.style.ui.design.LocalDesign
import ru.tvCleaner.style.ui.design.PrimaryButton
import ru.tvCleaner.style.ui.design.SectionCard
import ru.tvCleaner.style.ui.design.SecondaryButton
import java.io.File
import kotlin.math.roundToInt

internal data class HomeDraft(
    val styleId: String,
    val dock: List<String>,
    val hidden: List<String>,
    val columns: Int,
    val rows: Int,
    val wallpaper: Boolean,
    val wallpaperDim: Int,
    val glassDock: Boolean,
    val grid: List<String> = emptyList()
) {
    fun layout(installed: List<String>?): HomeLayout {
        val packages = installed?.toSet()
        val hiddenSet = hidden.toSet()
        val ordered = (grid + installed.orEmpty() + dock).distinct().filter {
            (packages == null || it in packages) && it !in hiddenSet
        }
        val dockTiles = dock.distinct().filter { it in ordered }.take(columns)
        return HomeLayout(dockTiles, ordered - dockTiles.toSet())
    }

    fun moveGridTile(pkg: String, step: Int, installed: List<String>): HomeDraft {
        val active = layout(installed).grid
        val index = active.indexOf(pkg)
        val adjacent = active.getOrNull(index + step)
        if (index < 0 || adjacent == null) return this
        val order = (grid + installed + dock).distinct().toMutableList()
        java.util.Collections.swap(order, order.indexOf(pkg), order.indexOf(adjacent))
        return copy(grid = order)
    }

    fun config(base: TvStyle, customWallpaper: Boolean, installed: List<String>? = null): String {
        val layout = layout(installed)
        return JSONObject(base.configJson)
            .put("dock_apps", JSONArray(layout.dock))
            .put("grid_apps", JSONArray(layout.grid))
            .put("hidden_apps", JSONArray(hidden))
            .put("columns", columns)
            .put("rows_below_dock", rows)
            .put("dock_row", true)
            .put("single_row", false)
            .put("fill_dock", false)
            .put("header_white", true)
            .put("wallpaper", wallpaper && (base.hasWallpaper || customWallpaper))
            .put("wallpaper_dim", wallpaperDim)
            .put("dock_glass", glassDock)
            .apply { if (customWallpaper) put("wallpaper_rotation_minutes", 0) }
            .toString()
    }

    fun encode(): String = JSONObject()
        .put("style", styleId)
        .put("dock", JSONArray(dock))
        .put("grid_apps", JSONArray(grid))
        .put("hidden", JSONArray(hidden))
        .put("columns", columns)
        .put("rows", rows)
        .put("wallpaper", wallpaper)
        .put("wallpaperDim", wallpaperDim)
        .put("glassDock", glassDock)
        .toString()

    companion object {
        fun fromStyle(style: TvStyle): HomeDraft {
            val config = JSONObject(style.configJson)
            return HomeDraft(
                style.id, config.strings("dock_apps"), config.strings("hidden_apps"),
                config.optInt("columns", 5).coerceIn(1, 8),
                config.optInt("rows_below_dock", 0).coerceIn(0, 3), style.hasWallpaper,
                config.optInt("wallpaper_dim", 30).coerceIn(0, 90), config.optBoolean("dock_glass"),
                config.strings("grid_apps")
            )
        }

        fun decode(text: String): HomeDraft = JSONObject(text).let {
            HomeDraft(
                it.getString("style"), it.strings("dock"), it.strings("hidden"),
                it.getInt("columns").coerceIn(1, 8), it.getInt("rows").coerceIn(0, 3),
                it.getBoolean("wallpaper"), it.optInt("wallpaperDim", 30).coerceIn(0, 90),
                it.optBoolean("glassDock"), it.strings("grid_apps")
            )
        }
    }
}

internal data class HomeLayout(val dock: List<String>, val grid: List<String>)

private fun JSONObject.strings(key: String): List<String> {
    val values = optJSONArray(key) ?: return emptyList()
    return (0 until values.length()).map { values.getString(it) }.distinct()
}

@Composable
fun DesignScreen(
    client: AdbTvClient,
    context: Context,
    connected: Boolean,
    identity: TvIdentity?,
    supported: Boolean,
    styles: List<TvStyle>,
    evaluate: (TvIdentity) -> CompatibilityResult
) {
    val first = styles.firstOrNull { !it.resetsToDefault } ?: return
    val d = LocalDesign.current
    val scope = rememberCoroutineScope()
    val prefs = remember(context) { context.getSharedPreferences("tv_design", Context.MODE_PRIVATE) }
    val wallpaperFile = remember(context) { File(context.filesDir, "designer-wallpaper.jpg") }
    var draft by remember(prefs, first.id) {
        mutableStateOf(
            prefs.getString("draft", null)?.let { runCatching { HomeDraft.decode(it) }.getOrNull() }
                ?: HomeDraft.fromStyle(first)
        )
    }
    val style = styles.firstOrNull { it.id == draft.styleId } ?: first
    var customWallpaper by remember(wallpaperFile) { mutableStateOf(wallpaperFile.isFile) }
    var wallpaperRevision by remember { mutableStateOf(0) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var displaySize by remember(identity) { mutableStateOf(Size(1920, 1080)) }
    var apps by remember(identity) { mutableStateOf<List<String>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var fullPreview by remember { mutableStateOf(false) }
    var isHome by remember(identity) { mutableStateOf<Boolean?>(null) }
    var homeApproved by remember(identity) { mutableStateOf(false) }
    val applier = remember(context, client) { ThemeApplier(context, client) }

    fun edit(next: HomeDraft) {
        draft = next
        prefs.edit().putString("draft", next.encode()).apply()
    }

    LaunchedEffect(client, connected, identity) {
        if (!connected || identity == null) return@LaunchedEffect
        try {
            displaySize = readTvDisplay(client)
            val installed = client.listLauncherPackages()
            apps = installed
            val withCatalog = draft.copy(grid = (draft.grid + installed).distinct())
            if (!prefs.contains("draft") && installed.isNotEmpty()) {
                val available = installed.filterNot { it in draft.hidden }
                val dock = (draft.dock.filter { it in available } + available).distinct()
                edit(withCatalog.copy(dock = dock.take(draft.columns)))
            } else if (draft != withCatalog) {
                edit(withCatalog)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = e.message ?: "Не удалось прочитать приложения телевизора."
        }
    }

    LaunchedEffect(applier, connected, identity) {
        isHome = if (connected) {
            try {
                applier.isLauncherHome()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        } else null
        homeApproved = if (connected && identity != null && supported) {
            try {
                HomeApproval.isApproved(context, client, identity)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        } else false
    }

    LaunchedEffect(style.id, customWallpaper, wallpaperRevision, draft.wallpaper) {
        preview = withContext(Dispatchers.IO) {
            if (!draft.wallpaper) null else runCatching {
                if (customWallpaper) {
                    BitmapFactory.decodeFile(wallpaperFile.path, BitmapFactory.Options().apply { inSampleSize = 4 })
                } else if (style.hasWallpaper) {
                    context.assets.open(style.wallpaperAsset).use {
                        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 4 })
                    }
                } else null
            }.getOrNull()
        }
    }

    val pickWallpaper = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    val source = ImageDecoder.createSource(context.contentResolver, uri)
                    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        val width = info.size.width
                        val height = info.size.height
                        val scale = minOf(1.0, 3840.0 / width, 3840.0 / height)
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                        decoder.setTargetSize(
                            (width * scale).roundToInt().coerceAtLeast(1),
                            (height * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                    val file = AtomicFile(wallpaperFile)
                    try {
                        val output = file.startWrite()
                        try {
                            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 94, output))
                            file.finishWrite(output)
                        } catch (e: Exception) {
                            file.failWrite(output)
                            throw e
                        }
                    } finally {
                        bitmap.recycle()
                    }
                }
                customWallpaper = true
                wallpaperRevision++
                edit(draft.copy(wallpaper = true))
                message = ""
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = "Не удалось открыть изображение."
            } finally {
                busy = false
            }
        }
    }

    val installed = apps
    val layout = draft.layout(installed)
    val dock = layout.dock
    val gridRows = layout.grid.chunked(draft.columns)
    val displayedApps = (layout.grid + installed.orEmpty().filter { it in draft.hidden }).distinct().filter {
        it.contains(search, ignoreCase = true) || appLabel(it).contains(search, ignoreCase = true)
    }
    val background by animateColorAsState(
        targetValue = Color(android.graphics.Color.parseColor(style.background)),
        label = "Фон ТВ"
    )

    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            SectionCard(title = "Домашний экран") {
                BoxWithConstraints(
                    Modifier.fillMaxWidth().aspectRatio(displaySize.width.toFloat() / displaySize.height)
                        .clip(RoundedCornerShape(14.dp)).background(background)
                ) {
                    preview?.let {
                        Image(it.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = draft.wallpaperDim / 100f)))
                    }
                    val previewRows = listOf(dock) + if (fullPreview) gridRows else gridRows.take(draft.rows)
                    val scaledRowHeight = (maxHeight * 0.14f).coerceAtLeast(12.dp)
                    LazyColumn(
                        Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp),
                        userScrollEnabled = fullPreview,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(previewRows.size) { index ->
                            val row = previewRows[index]
                            val rowShape = RoundedCornerShape(8.dp)
                            val glass = index == 0 && dock.isNotEmpty() && draft.glassDock
                            val rowModifier = if (glass) {
                                Modifier.background(d.colors.surface3.copy(alpha = 0.65f), rowShape).padding(4.dp)
                            } else Modifier
                            Row(Modifier.fillMaxWidth().then(rowModifier), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                row.forEach { pkg ->
                                    Box(
                                        Modifier.weight(1f).height(scaledRowHeight).background(
                                            d.colors.surface2.copy(alpha = 0.94f), RoundedCornerShape(6.dp)
                                        ).padding(horizontal = 4.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Text(appLabel(pkg), style = d.type.bodySmall, color = d.colors.onSurface,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                repeat(draft.columns - row.size) { Box(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!fullPreview, { fullPreview = false }, label = { Text("Экран ТВ") })
                    FilterChip(fullPreview, { fullPreview = true }, label = { Text("Вся сетка") })
                }
                Text("Порядок плиток и пропорции экрана. Иконки и названия на ТВ могут выглядеть иначе.",
                    style = d.type.bodySmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(styles, key = { it.id }) { preset ->
                        FilterChip(
                            selected = preset.id == style.id,
                            onClick = {
                                val next = HomeDraft.fromStyle(preset)
                                edit(next.copy(dock = draft.dock, hidden = draft.hidden, grid = draft.grid,
                                    wallpaper = next.wallpaper || customWallpaper))
                            },
                            enabled = !busy,
                            label = { Text(preset.title) }
                        )
                    }
                }
            }
        }
        item {
            SectionCard {
                PrimaryButton(
                    text = if (busy) "Обработка…" else "Применить на телевизоре",
                    enabled = connected && supported && installed != null && !busy,
                    onClick = {
                        busy = true
                        message = "Применяю дизайн…"
                        scope.launch {
                            var prepared: File? = null
                            try {
                                requireDesignTarget(client, identity, evaluate)
                                val useCustom = customWallpaper && draft.wallpaper
                                if (useCustom) prepared = prepareTvWallpaper(context, client, wallpaperFile)
                                val result = applier.applyConfig(
                                    label = "Мой дизайн",
                                    configJson = draft.config(style, useCustom, installed),
                                    wallpaperAsset = style.wallpaperAsset.takeIf { draft.wallpaper && !useCustom },
                                    customWallpaper = prepared,
                                    onProgress = {}
                                )
                                message = result.getOrThrow()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                message = e.message ?: "Не удалось применить дизайн."
                            } finally {
                                prepared?.delete()
                                busy = false
                            }
                        }
                    }
                )
                if (!connected || !supported) {
                    Text("Черновик сохраняется автоматически. Для применения нужен ТВ с подходящим профилем.",
                        style = d.type.bodySmall)
                }
                if (connected && supported) {
                    Text(
                        when (isHome) {
                            true -> "TvHome выбран основным сейчас."
                            false -> "На ТВ выбран другой домашний экран."
                            null -> "Проверяю выбранный домашний экран…"
                        },
                        style = d.type.bodySmall
                    )
                    SecondaryButton(
                        if (homeApproved) "Сделать TvHome основным" else "Сделать основным и запомнить ТВ",
                        enabled = !busy && (isHome != true || !homeApproved),
                        onClick = {
                            busy = true
                            message = "Проверяю телевизор…"
                            scope.launch {
                                try {
                                    val fresh = requireDesignTarget(client, identity, evaluate)
                                    val activated = applier.activateAsHome(savePreviousHome = { previous ->
                                        val key = HomeApproval.readKey(client, fresh)
                                            ?: error("Не удалось надёжно опознать ТВ для восстановления.")
                                        RestoreManager(context).create(
                                            profileId = evaluate(fresh).profile?.profileId ?: "TvHome",
                                            fingerprint = fresh.fingerprintRaw,
                                            homeComponent = previous,
                                            states = emptyList(),
                                            themeOverlayPresent = false,
                                            deviceKey = key
                                        )
                                    }) {}.getOrThrow()
                                    isHome = applier.isLauncherHome()
                                    homeApproved = isHome == true && HomeApproval.record(context, client, fresh)
                                    message = if (homeApproved) activated else
                                        "$activated Разрешение на восстановление не сохранено."
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    message = e.message ?: "Не удалось назначить TvHome основным."
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    )
                    Text(
                        if (homeApproved) "При подключении к этому ТВ можно восстановить выбор TvHome на той же прошивке."
                        else "Приложение запомнит разрешение на восстановление при следующем подключении к этому ТВ с той же прошивкой.",
                        style = d.type.bodySmall
                    )
                    if (homeApproved) {
                        TextButton(enabled = !busy, onClick = {
                            busy = true
                            scope.launch {
                                try {
                                    val fresh = requireDesignTarget(client, identity, evaluate)
                                    if (HomeApproval.revoke(context, client, fresh)) {
                                        homeApproved = false
                                        message = "Разрешение на восстановление отозвано."
                                    } else {
                                        message = "Не удалось отозвать разрешение для этого ТВ."
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    message = e.message ?: "Не удалось отозвать разрешение."
                                } finally {
                                    busy = false
                                }
                            }
                        }) { Text("Отозвать разрешение") }
                    }
                }
                if (message.isNotBlank()) Text(message, style = d.type.body)
            }
        }
        item {
            SectionCard(title = "Обои") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Показывать обои", Modifier.weight(1f), style = d.type.body)
                    Switch(
                        checked = draft.wallpaper,
                        onCheckedChange = { edit(draft.copy(wallpaper = it)) },
                        enabled = !busy && (customWallpaper || style.hasWallpaper)
                    )
                }
                SecondaryButton("Выбрать фото", onClick = { pickWallpaper.launch("image/*") }, enabled = !busy)
                if (draft.wallpaper) {
                    Text("Затемнение · ${draft.wallpaperDim}%", style = d.type.body)
                    Slider(
                        value = draft.wallpaperDim.toFloat(),
                        onValueChange = { draft = draft.copy(wallpaperDim = it.roundToInt()) },
                        onValueChangeFinished = { edit(draft) },
                        valueRange = 0f..90f,
                        enabled = !busy
                    )
                }
                if (customWallpaper) TextButton(enabled = !busy, onClick = {
                    AtomicFile(wallpaperFile).delete()
                    customWallpaper = false
                    edit(draft.copy(wallpaper = style.hasWallpaper))
                }) { Text("Убрать своё фото") }
            }
        }
        item {
            SectionCard(title = "Плитки") {
                DesignStepper("Колонки", draft.columns, 1..8, !busy) { edit(draft.copy(columns = it)) }
                DesignStepper("Ряды под доком", draft.rows, 0..3, !busy) { edit(draft.copy(rows = it)) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Стеклянный док", Modifier.weight(1f), style = d.type.body)
                    Switch(
                        checked = draft.glassDock,
                        onCheckedChange = { edit(draft.copy(glassDock = it)) },
                        enabled = !busy
                    )
                }
                if (installed == null) Text("Подключите Android TV, чтобы увидеть его приложения.", style = d.type.body)
                if (layout.grid.isNotEmpty()) Text("Меняйте порядок в доке и во всей сетке.",
                    style = d.type.bodySmall)
            }
        }
        items(dock, key = { "dock:$it" }) { pkg ->
            val index = dock.indexOf(pkg)
            SectionCard(modifier = Modifier.animateItem(), title = appLabel(pkg), caption = "Док") {
                Row {
                    TextButton(enabled = index > 0 && !busy, onClick = {
                        val next = dock.toMutableList()
                        java.util.Collections.swap(next, index, index - 1)
                        edit(draft.copy(dock = next + (draft.dock - dock.toSet())))
                    }) { Text("←", style = d.type.titleSmall) }
                    TextButton(enabled = index < dock.lastIndex && !busy, onClick = {
                        val next = dock.toMutableList()
                        java.util.Collections.swap(next, index, index + 1)
                        edit(draft.copy(dock = next + (draft.dock - dock.toSet())))
                    }) { Text("→", style = d.type.titleSmall) }
                    TextButton(enabled = !busy, onClick = { edit(draft.copy(dock = draft.dock - pkg)) }) {
                        Text("Убрать из дока")
                    }
                }
                TextButton(enabled = !busy, onClick = { edit(draft.copy(hidden = draft.hidden + pkg)) }) {
                    Text("Скрыть")
                }
            }
        }
        if (installed?.isNotEmpty() == true) item {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text("Найти приложение") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        }
        items(displayedApps, key = { "app:$it" }) { pkg ->
            val hidden = pkg in draft.hidden
            val index = layout.grid.indexOf(pkg)
            SectionCard(modifier = Modifier.animateItem(), title = appLabel(pkg)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (hidden) "Скрыто" else "Плитка ${index + 1}",
                        Modifier.weight(1f), style = d.type.body)
                    Switch(
                        checked = !hidden,
                        enabled = !busy,
                        onCheckedChange = { visibleNow ->
                            edit(draft.copy(hidden = if (visibleNow) draft.hidden - pkg else draft.hidden + pkg))
                        }
                    )
                }
                if (!hidden && installed != null) {
                    Row {
                        TextButton(enabled = index > 0 && !busy,
                            onClick = { edit(draft.moveGridTile(pkg, -1, installed)) }) { Text("Раньше") }
                        TextButton(enabled = index < layout.grid.lastIndex && !busy,
                            onClick = { edit(draft.moveGridTile(pkg, 1, installed)) }) { Text("Позже") }
                        if (dock.size < draft.columns) {
                            TextButton(enabled = !busy, onClick = {
                                edit(draft.copy(dock = draft.dock + pkg))
                            }) { Text("В док") }
                        }
                    }
                }
            }
        }

    }
}

internal suspend fun requireDesignTarget(
    client: AdbTvClient,
    identity: TvIdentity?,
    evaluate: (TvIdentity) -> CompatibilityResult
): TvIdentity {
    val fresh = client.readIdentity()
    check(fresh.fingerprintRaw == identity?.fingerprintRaw) {
        "Телевизор или прошивка изменились. Переподключитесь и повторите."
    }
    val result = evaluate(fresh)
    check(tierKind(result) == TierKind.EXACT) { result.messageRu }
    return fresh
}

@Composable
private fun DesignStepper(label: String, value: Int, range: IntRange, enabled: Boolean, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = LocalDesign.current.type.body)
        TextButton(enabled = enabled && value > range.first, onClick = { onChange(value - 1) }) { Text("−") }
        Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) { Text(value.toString()) }
        TextButton(enabled = enabled && value < range.last, onClick = { onChange(value + 1) }) { Text("+") }
    }
}

private fun appLabel(pkg: String): String = when (pkg) {
    "com.netflix.ninja" -> "Netflix"
    "com.google.android.youtube.tv" -> "YouTube"
    "com.amazon.amazonvideo.livingroom" -> "Prime Video"
    "in.startv.hotstar" -> "Hotstar"
    "com.disney.disneyplus" -> "Disney+"
    else -> pkg.substringAfterLast('.').replace('_', ' ').replaceFirstChar { it.titlecase() }
}

private suspend fun readTvDisplay(client: AdbTvClient): Size {
    val output = client.shell("wm size").first
    val dimensions = Regex("""(?:Physical|Override) size:\s*(\d+)x(\d+)""")
        .findAll(output).lastOrNull()?.groupValues ?: return Size(1920, 1080)
    val width = dimensions[1].toIntOrNull()?.takeIf { it > 0 } ?: return Size(1920, 1080)
    val height = dimensions[2].toIntOrNull()?.takeIf { it > 0 } ?: return Size(1920, 1080)
    val scale = minOf(1.0, 3840.0 / width, 2160.0 / height)
    return Size((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
}

private suspend fun prepareTvWallpaper(context: Context, client: AdbTvClient, file: File): File =
    withContext(Dispatchers.IO) {
        val (width, height) = readTvDisplay(client).let { it.width to it.height }
        val original = BitmapFactory.decodeFile(file.path) ?: error("Не удалось открыть выбранные обои.")
        val target = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val temp = File.createTempFile("tv-wallpaper-", ".jpg", context.cacheDir)
        try {
            val scale = maxOf(width.toDouble() / original.width, height.toDouble() / original.height)
            val cropW = (width / scale).roundToInt().coerceIn(1, original.width)
            val cropH = (height / scale).roundToInt().coerceIn(1, original.height)
            val left = (original.width - cropW) / 2
            val top = (original.height - cropH) / 2
            Canvas(target).drawBitmap(
                original, Rect(left, top, left + cropW, top + cropH),
                Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG)
            )
            temp.outputStream().use { check(target.compress(Bitmap.CompressFormat.JPEG, 94, it)) }
            temp
        } catch (e: Exception) {
            temp.delete()
            throw e
        } finally {
            target.recycle()
            original.recycle()
        }
    }
