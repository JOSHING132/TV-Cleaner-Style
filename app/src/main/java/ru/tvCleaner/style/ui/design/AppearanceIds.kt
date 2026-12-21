package ru.tvCleaner.style.ui.design

/**
 * Идентификаторы оформления. Чистый Kotlin без Compose: парсинг сохранённого значения
 * и значение по умолчанию должны быть проверяемы JVM-тестами.
 *
 * [id] — ровно та строка, которая исторически лежит в `SharedPreferences("tv_cleaner")`
 * по ключу `appearance`. Менять её нельзя, иначе у пользователей сбросится выбор.
 */
enum class Appearance(val id: String) {
    Apple("APPLE"),
    Anime("ANIME"),
    Aurora("AURORA"),
    Minimal("MINIMAL")
}

/** Apple — основное оформление приложения. */
val DEFAULT_APPEARANCE: Appearance = Appearance.Apple

/**
 * Читает сохранённое значение настройки. Всё, что не распознано (null, пустая строка,
 * мусор, старое имя), превращается в [DEFAULT_APPEARANCE] — никогда в исключение.
 */
fun appearanceFromId(raw: String?): Appearance {
    val normalized = raw?.trim().orEmpty()
    if (normalized.isEmpty()) return DEFAULT_APPEARANCE
    return Appearance.entries.firstOrNull { it.id.equals(normalized, ignoreCase = true) }
        ?: DEFAULT_APPEARANCE
}

/** Подпись для экрана выбора оформления. Формулировки сохранены как были. */
fun Appearance.labelRu(): String = when (this) {
    Appearance.Apple -> "Apple"
    Appearance.Anime -> "Аниме"
    Appearance.Aurora -> "Аврора"
    Appearance.Minimal -> "Минимализм"
}
