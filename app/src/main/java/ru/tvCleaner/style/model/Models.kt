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
    val incremental: String,
    /**
     * Признаки класса устройства, прочитанные вместе с остальными props (см. `adb/DeviceClass.kt`).
     *
     * Умолчания означают «сигнал не прочитан», а НЕ «телевизор»: классификатор обязан отказать,
     * если положительных признаков Android TV нет. Так телефон не может проехать на пустом наборе.
     */
    val characteristics: String = "",
    /** `pm has-feature android.software.leanback`: true/false, null — прочитать не удалось. */
    val leanback: Boolean? = null,
    /** Установлен leanback-лаунчер (Google TV / Android TV). */
    val leanbackLauncher: Boolean = false,
    /** Установлен TV input framework (тюнеры, HDMI-входы). */
    val tvInputService: Boolean = false
) {
    fun isComplete(): Boolean =
        manufacturer.isNotBlank() && brand.isNotBlank() && model.isNotBlank() &&
            device.isNotBlank() && product.isNotBlank() && fingerprintRaw.isNotBlank()

    /** Техническая информация для кнопки «Копировать» на экране неподдерживаемого ТВ. */
    fun techInfo(): String =
        "manufacturer=$manufacturer\nbrand=$brand\nmodel=$model\ndevice=$device\n" +
            "product=$product\nhardware=$hardware\nfingerprint=$fingerprintRaw\n" +
            "displayId=$displayId\nrelease=$release\nsdk=${sdk ?: "?"}\nincremental=$incremental\n" +
            "characteristics=$characteristics\nleanback=$leanback\n" +
            "leanbackLauncher=$leanbackLauncher\ntvInputService=$tvInputService"
}

/** Статусы совместимости (TZ §4.6). */
enum class CompatibilityStatus {
    NOT_CONNECTED,

    /**
     * Устройство не является телевизором: ни одного признака Android TV оно не сообщило.
     *
     * Стоит ПЕРВЫМ в лестнице проверок, до любого сопоставления с профилями: иначе телефон,
     * случайно слушающий `adb tcpip 5555` в той же сети, получил бы профиль, HOME-переключение
     * и отключение системных пакетов по телевизионным правилам. `isSupported` для него false.
     */
    NOT_A_TV,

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
    FULL_SUPPORTED,

    /** Совпала семья прошивки (brand+product+device+release-major); сама прошивка не тестировалась. */
    FAMILY_CONFIRMED,

    /** Ничего не совпало: разрешён только вручную собранный универсальный allowlist. */
    SAFE_GENERIC,

    /**
     * Точная прошивка подтверждена отчётами ВЛАДЕЛЬЦЕВ таких же ТВ (`owner_profiles.json`),
     * а не записью проверенной базы CleanYourTV. Это отдельный уровень доверия: списки
     * и источники у него свои, и приложение обязано называть их именно так.
     */
    OWNER_CONFIRMED
}

data class CompatibilityResult(
    val status: CompatibilityStatus,
    val profile: TvProfile?,
    val identity: TvIdentity?,
    val messageRu: String,
    /**
     * Список пакетов, разрешённых этим уровнем доверия (до пересечения с установленными).
     * Пустой на уровнях, где список берётся из профиля.
     */
    val scopePackages: List<String> = emptyList(),
    /** Записи уровня, требующие отдельного подтверждения пользователем. */
    val askPackages: List<String> = emptyList(),
    /** Лаунчеры и их контент уровня: отключаются только после подтверждения нового HOME. */
    val guardedPackages: List<String> = emptyList(),
    /** Семья, по которой выдан FAMILY_CONFIRMED; null на остальных уровнях. */
    val familyId: String? = null,
    /**
     * Владелецский профиль, по которому выдан OWNER_CONFIRMED; null на остальных уровнях.
     * Движок берёт из него `safe`/`askFirst`/`never`/`warnings` и печатает источники.
     */
    val ownerProfile: OwnerProfile? = null
) {
    val isSupported: Boolean
        get() = status == CompatibilityStatus.FULL_SUPPORTED ||
            status == CompatibilityStatus.DB_CONFIRMED ||
            status == CompatibilityStatus.OWNER_CONFIRMED ||
            status == CompatibilityStatus.FAMILY_CONFIRMED ||
            status == CompatibilityStatus.SAFE_GENERIC

    /** Уровень, на котором список пакетов задаётся не профилем, а allowlist'ом. */
    val usesTierScope: Boolean
        get() = status == CompatibilityStatus.FAMILY_CONFIRMED ||
            status == CompatibilityStatus.SAFE_GENERIC
}

/**
 * Семья прошивки из `assets/families.json`: несколько моделей одного бренда, у которых
 * совпадают brand/product/device и набор major-версий Android.
 */
data class TvFamily(
    val familyId: String,
    val brand: String,
    val brandExact: List<String>,
    val productExact: List<String>,
    val deviceExact: List<String>,
    /** Major-версии Android (7, 8, …), для которых собрана семья. */
    val releases: Set<Int>,
    /** ok — доказательств достаточно, low — одна-две записи. */
    val evidenceLevel: String,
    val autoSafe: List<String>,
    val askFirst: List<String>,
    val guarded: List<String>,
    val notes: String
)

/** Содержимое `assets/universal_safe.json`: явный allowlist для уровня SAFE_GENERIC. */
data class UniversalSafe(
    val autoSafe: List<String>,
    val askFirst: List<String>,
    val knownLaunchers: List<String>,
    val neverList: List<String>,
    val neverRegex: String,
    val coreOkRegex: String
) {
    companion object {
        /** Пустой allowlist: уровень SAFE_GENERIC недоступен (так работают старые вызовы). */
        val EMPTY = UniversalSafe(
            autoSafe = emptyList(),
            askFirst = emptyList(),
            knownLaunchers = emptyList(),
            neverList = emptyList(),
            neverRegex = "",
            coreOkRegex = ""
        )
    }
}

/**
 * Приложение, отвечающее на HOME, из отчёта владельца прошивки.
 *
 * [hasDefault] — был ли у интента CATEGORY_DEFAULT. Без него приложение в списке
 * `query-activities` есть, но «Always» на него не встаёт: именно так ведёт себя
 * `com.telink.lt` на Haier.
 */
data class HomeClaimant(
    val packageName: String,
    val component: String,
    val priority: Int,
    val hasDefault: Boolean
)

/** Ловушка прошивки: текст по-русски и ссылка на источник. Данные, а не UI-код. */
data class ProfileWarning(
    val id: String,
    val messageRu: String,
    val source: String
)

/**
 * Владелецское подтверждение ТОЧНОЙ сборки (`assets/owner_profiles.json`).
 *
 * Это не запись базы CleanYourTV и не мейнтейнерская проверка: доказательство —
 * опубликованный отчёт владельца такого же ТВ с тем же fingerprint. Поэтому списки
 * разделены честно: [safe] подтверждён на этой сборке, [candidatesUnverified] взят
 * с родственных сборок и движком НЕ предлагается, [askFirst] требует отдельного шага,
 * [never] не трогаем никогда.
 */
data class OwnerProfile(
    val fingerprint: FingerprintParts,
    val brand: String,
    val model: String,
    val retailName: String,
    val release: String,
    val sdk: Int?,
    val homeComponent: String?,
    val homeClaimants: List<HomeClaimant>,
    val safe: List<String>,
    val askFirst: List<String>,
    val never: List<String>,
    val candidatesUnverified: List<String>,
    val sources: List<String>,
    /** true — списки подтверждены отчётами владельцев именно этой сборки. */
    val verifiedOnHardware: Boolean,
    val warnings: List<ProfileWarning>,
    val notes: String
) {
    /** Пакеты, которые движок имеет право отключать в обычной фазе. */
    val autoSafe: List<String> get() = safe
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
    val hasScreenshot: Boolean,
    /**
     * Русское название для экрана тем. Никогда не пустое: если метки в ассете нет,
     * загрузчик подставляет читаемый вариант из id (см. `Registry.themeTitleFromId`).
     */
    val titleRu: String = ""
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
