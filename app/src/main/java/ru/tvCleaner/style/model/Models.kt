package ru.tvCleaner.style.model

/** Разобранный fingerprint вида BRAND/PRODUCT/DEVICE:REL/BUILD/INC:TYPE/TAGS. */
data class FingerprintParts(
    val brand: String,
    val product: String,
    val device: String,
    val release: String,
    val buildId: String,
    val incremental: String,
    val buildType: String,
    val tags: String,
    val raw: String
)

/** Профиль из встроенной базы (assets/profiles.json). */
data class TvProfile(
    val profileId: String,
    val sourcePath: String,
    val tvText: String,
    val brandText: String,
    val osText: String,
    val notes: String,
    val fingerprint: FingerprintParts?,
    val androidSdkMentioned: Int?,
    val packages: List<String>,
    val denylistHits: Set<String>,
    /** FULL_SUPPORTED, DB_CONFIRMED или INCOMPLETE_PROFILE (как в каталоге). */
    val compatibilityStatus: String,
    val statusReason: String,
    /** Инструкция «что и как делать» из README записи базы CleanYourTV; "" — инструкции нет. */
    val readmeExcerpt: String = "",
    /** config.json модели из базы CleanYourTV (JSON-строка); "" — конфига нет. */
    val themeConfigJson: String = ""
)

/** Идентичность конкретного ТВ, прочитанная по ADB (getprop). */
data class TvIdentity(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val product: String,
    val hardware: String,
    val fingerprintRaw: String,
    val displayId: String,
    val release: String,
    val sdk: Int?,
    val incremental: String
) {
    fun isComplete(): Boolean =
        manufacturer.isNotBlank() && brand.isNotBlank() && model.isNotBlank() &&
            device.isNotBlank() && product.isNotBlank() && fingerprintRaw.isNotBlank()

    /** Техническая информация для кнопки «Копировать» на экране неподдерживаемого ТВ. */
    fun techInfo(): String =
        "manufacturer=$manufacturer\nbrand=$brand\nmodel=$model\ndevice=$device\n" +
            "product=$product\nhardware=$hardware\nfingerprint=$fingerprintRaw\n" +
            "displayId=$displayId\nrelease=$release\nsdk=${sdk ?: "?"}\nincremental=$incremental"
}

/** Статусы совместимости (TZ §4.6). */
enum class CompatibilityStatus {
    NOT_CONNECTED,
    IDENTITY_INCOMPLETE,
    NO_EXACT_PROFILE,
    AMBIGUOUS_PROFILE,
    FIRMWARE_MISMATCH,
    ANDROID_VERSION_UNSUPPORTED,
    CLEANUP_ONLY,
    LAUNCHER_UNSUPPORTED,
    INCOMPLETE_PROFILE,
    PROFILE_RESTRICTED,
    REVIEW_REQUIRED,
    DB_CONFIRMED,
    FULL_SUPPORTED
}

data class CompatibilityResult(
    val status: CompatibilityStatus,
    val profile: TvProfile?,
    val identity: TvIdentity?,
    val messageRu: String
) {
    val isSupported: Boolean
        get() = status == CompatibilityStatus.FULL_SUPPORTED || status == CompatibilityStatus.DB_CONFIRMED
}

/** Состояние пакета на ТВ. */
data class PackageState(
    val packageName: String,
    val disabled: Boolean
)

/** Тема (assets/themes.json). */
data class TvTheme(
    val id: String,
    val configJson: String,
    val hasWallpaper: Boolean,
    val hasScreenshot: Boolean
)

/** Плитка макета домашнего экрана (TZ §11, схема layout.json v1). */
data class DesignTile(
    val packageName: String,
    val label: String,
    val color: String,
    val position: Int
)

/** Готовый стиль домашнего экрана ТВ: RU-название, цвета предпросмотра и config.json лаунчера. */
data class TvStyle(
    val id: String,
    val title: String,
    val description: String,
    val background: String,
    val tile: String,
    val accent: String,
    val dock: String,
    val text: String,
    val configJson: String,
    /** true: не применять конфиг, а вернуть заводской вид лаунчера (удалить оверлей). */
    val resetsToDefault: Boolean,
    /** Обои встроены в APK и отправляются на ТВ вместе с конфигом. */
    val hasWallpaper: Boolean,
    /** Путь к обоям внутри assets, например "styles/apple-tv/wallpaper.jpg"; пусто — без обоев. */
    val wallpaperAsset: String
)
