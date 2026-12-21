package ru.tvCleaner.style.ui.design

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color

/**
 * Четыре оформления приложения. Идентификаторы и ключ настройки — те же, что были
 * в MainActivity (`SharedPreferences("tv_cleaner")`, ключ `appearance`), поэтому
 * уже сохранённый выбор пользователя не сломается. Apple — по умолчанию.
 */

/** Чтение и запись выбранного оформления. Ключи совпадают с историческими. */
object AppearanceStore {
    private const val PREFS = "tv_cleaner"
    private const val KEY = "appearance"

    fun load(context: Context): Appearance =
        appearanceFromId(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    fun save(context: Context, appearance: Appearance) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, appearance.id).apply()
    }
}

// ---------------------------------------------------------------------------
// Палитры
// ---------------------------------------------------------------------------

/** APPLE — глубокий графит, синий акцент, тяжёлое стекло. */
private val AppleColors = TvColors(
    backdrop = listOf(Color(0xFF070B14), Color(0xFF0A1020), Color(0xFF04070D)),
    mesh = listOf(Color(0xFF5B9BFF), Color(0xFF4ADE9B), Color(0xFF7C6BFF)),
    surface1 = Color(0xFF0C1322),
    surface2 = Color(0xFF121B2C),
    surface3 = Color(0xFF1A2538),
    onSurface = Color(0xFFF2F6FD),
    onSurfaceMuted = Color(0xFFAEBBD0),
    onSurfaceFaint = Color(0xFF8794A8),
    accent = Color(0xFF5B9BFF),
    onAccent = Color(0xFF06101F),
    success = Color(0xFF4ADE9B),
    warning = Color(0xFFFFC15E),
    danger = Color(0xFFFF6B6B),
    blocked = Color(0xFFFF5A3C),
    onBlocked = Color(0xFF1A0805),
    hairline = Color(0x1FFFFFFF),
    glassTint = Color(0xB310192B),
    glassHighlight = Color(0x33FFFFFF),
    shadow = Color(0xFF000000),
    glassEnabled = true,
    glowEnabled = false
)

/** ANIME — насыщенный фиолетово-малиновый неон на почти чёрном, со свечением. */
private val AnimeColors = TvColors(
    backdrop = listOf(Color(0xFF08040D), Color(0xFF14081F), Color(0xFF05020A)),
    mesh = listOf(Color(0xFFFF6EC7), Color(0xFFB07CFF), Color(0xFF5EEAD4)),
    surface1 = Color(0xFF150A20),
    surface2 = Color(0xFF1E0F2E),
    surface3 = Color(0xFF2A1440),
    onSurface = Color(0xFFFBF0FF),
    onSurfaceMuted = Color(0xFFC3AEDB),
    onSurfaceFaint = Color(0xFF9585AD),
    accent = Color(0xFFFF6EC7),
    onAccent = Color(0xFF1B0410),
    success = Color(0xFF5EEAD4),
    warning = Color(0xFFFFCF70),
    danger = Color(0xFFFF7A8A),
    blocked = Color(0xFFFF4D6D),
    onBlocked = Color(0xFF1B0410),
    hairline = Color(0x26FF6EC7),
    glassTint = Color(0xC41A0B28),
    glassHighlight = Color(0x40FF6EC7),
    shadow = Color(0xFF0A0008),
    glassEnabled = true,
    glowEnabled = true
)

/** AURORA — бирюзово-фиолетовая «аврора» в фоне, мягкое стекло. */
private val AuroraColors = TvColors(
    backdrop = listOf(Color(0xFF04121A), Color(0xFF07222C), Color(0xFF030B12)),
    mesh = listOf(Color(0xFF2DD4BF), Color(0xFFA78BFA), Color(0xFF38BDF8)),
    surface1 = Color(0xFF08202B),
    surface2 = Color(0xFF0D2C38),
    surface3 = Color(0xFF143B49),
    onSurface = Color(0xFFEAFBF7),
    onSurfaceMuted = Color(0xFFA6C6C9),
    onSurfaceFaint = Color(0xFF7FA5A9),
    accent = Color(0xFF2DD4BF),
    onAccent = Color(0xFF01201E),
    success = Color(0xFF5EEAD4),
    warning = Color(0xFFFFC15E),
    danger = Color(0xFFFF7A7A),
    blocked = Color(0xFFFF6B4A),
    onBlocked = Color(0xFF1A0A06),
    hairline = Color(0x1F2DD4BF),
    glassTint = Color(0xBB0B2733),
    glassHighlight = Color(0x33A78BFA),
    shadow = Color(0xFF01080C),
    glassEnabled = true,
    glowEnabled = false
)

/** MINIMAL — чистый монохром: ни стекла, ни свечения, только волосяные линии. */
private val MinimalColors = TvColors(
    backdrop = listOf(Color(0xFF000000), Color(0xFF050505), Color(0xFF000000)),
    mesh = emptyList(),
    surface1 = Color(0xFF0B0B0B),
    surface2 = Color(0xFF151515),
    surface3 = Color(0xFF1F1F1F),
    onSurface = Color(0xFFFFFFFF),
    onSurfaceMuted = Color(0xFFB4B4B4),
    onSurfaceFaint = Color(0xFF8A8A8A),
    accent = Color(0xFFFFFFFF),
    onAccent = Color(0xFF000000),
    success = Color(0xFF7EE787),
    warning = Color(0xFFF0B429),
    danger = Color(0xFFFF6B6B),
    blocked = Color(0xFFFF7A45),
    onBlocked = Color(0xFF120600),
    hairline = Color(0xFF262626),
    glassTint = Color(0x00000000),
    glassHighlight = Color(0x00000000),
    shadow = Color(0xFF000000),
    glassEnabled = false,
    glowEnabled = false
)

/** Токен-набор для выбранного оформления. */
fun Appearance.tokens(): TvTokens = when (this) {
    Appearance.Apple -> AppleTokens
    Appearance.Anime -> AnimeTokens
    Appearance.Aurora -> AuroraTokens
    Appearance.Minimal -> MinimalTokens
}

private val AppleTokens = TvTokens(AppleColors)
private val AnimeTokens = TvTokens(AnimeColors)
private val AuroraTokens = TvTokens(AuroraColors)
private val MinimalTokens = TvTokens(MinimalColors)

/** Оборачивает UI выбранным оформлением. */
@Composable
fun TvDesign(appearance: Appearance = DEFAULT_APPEARANCE, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDesign provides appearance.tokens(), content = content)
}
