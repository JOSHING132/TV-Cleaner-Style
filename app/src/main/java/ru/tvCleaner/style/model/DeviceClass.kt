package ru.tvCleaner.style.model

/**
 * Класс устройства, определённый ДО любого изменяющего действия.
 *
 * [UNKNOWN] — не «наверное телевизор»: признаков Android TV не нашлось либо их не удалось
 * прочитать. Приложение работает только с [TV]; оба остальных значения означают отказ.
 */
enum class DeviceClass {
    TV,
    /** Явно не телевизор: телефон, планшет, приставка без TV-признаков. */
    PHONE,
    /** Класс не установлен: сигналов нет или они не прочитались. Отказ, а не разрешение. */
    UNKNOWN
}

/**
 * Определение «это телевизор?» по признакам Android TV.
 *
 * Одного признака мало: `pm has-feature` может не ответить, а `ro.build.characteristics`
 * на телевизоре бывает пустым. Поэтому сигналы считаются вместе, и любой положительный
 * TV-признак перевешивает — кроме случая, когда он вообще не прочитан.
 *
 * Правило специально асимметрично: доказать «ТВ» нужно положительным сигналом, а «не ТВ» —
 * это просто отсутствие таких сигналов. Обратная логика («нет признаков телефона → ТВ»)
 * пропустила бы телефон, у которого просто нечего читать.
 */
object DeviceClassifier {

    /** Определяющий признак Android TV: есть на каждом телевизоре, нет ни на одном телефоне. */
    private const val LEANBACK_FEATURE = "android.software.leanback"

    /** Значения `ro.build.characteristics`, которыми прошивки помечают телевизор. */
    private val TV_CHARACTERISTICS = setOf("tv", "atv", "androidtv")

    /** Значения `ro.build.characteristics`, которыми прошивки помечают телефон/планшет. */
    private val PHONE_CHARACTERISTICS = setOf("phone", "nosdcard", "tablet", "emulator", "watch")

    /** Пакеты, существующие только на Android TV / Google TV. */
    private val TV_ONLY_PACKAGES = setOf(
        "com.google.android.tvlauncher",
        "com.google.android.leanbacklauncher",
        "com.google.android.apps.tv.launcherx",
        "com.android.tv.settings",
        "com.android.tv"
    )

    /** Пакеты TV input framework: без них на устройстве нет ни тюнера, ни HDMI-входов. */
    private val TV_INPUT_PACKAGES = setOf(
        "com.android.tv.input",
        "com.google.android.tv",
        "com.android.tv.tuner"
    )

    fun classify(identity: TvIdentity?): DeviceClass {
        if (identity == null) return DeviceClass.UNKNOWN

        // 1. Определяющий признак: единственный, которому достаточно быть одному.
        if (identity.leanback == true) return DeviceClass.TV

        val characteristics = tokens(identity.characteristics)

        // 2. Признаки прошивки: пометка tv/atv, leanback-лаунчер, TV input framework.
        if (characteristics.any { it in TV_CHARACTERISTICS }) return DeviceClass.TV
        if (identity.leanbackLauncher) return DeviceClass.TV
        if (identity.tvInputService) return DeviceClass.TV

        // 3. Признаки «не ТВ»: leanback прочитан и его нет, либо прошивка сама себя зовёт телефоном.
        if (identity.leanback == false) return DeviceClass.PHONE
        if (characteristics.any { it in PHONE_CHARACTERISTICS }) return DeviceClass.PHONE

        // 4. Ничего не прочитано — не угадываем.
        return DeviceClass.UNKNOWN
    }

    /** Телевизор ли это. Всё, что не [DeviceClass.TV], — отказ. */
    fun isTv(deviceClass: DeviceClass): Boolean = deviceClass == DeviceClass.TV

    /**
     * Отказ по-русски для экрана; null — устройство телевизор и отказ не нужен.
     * Текст без имён enum и без сырых props: его читает человек.
     */
    fun refusalRu(deviceClass: DeviceClass): String? = when (deviceClass) {
        DeviceClass.TV -> null
        DeviceClass.PHONE ->
            "Это не телевизор, а телефон или планшет: у устройства нет ни одного признака " +
                "Android TV. Приложение работает только с телевизорами и не будет ничего " +
                "менять на этом устройстве."
        DeviceClass.UNKNOWN ->
            "Не удалось подтвердить, что это телевизор: устройство не сообщило признаков " +
                "Android TV. Ради безопасности изменения заблокированы — приложение работает " +
                "только с телевизорами."
    }

    /** Пакеты, по которым видно Android TV; нужны клиенту при чтении идентичности. */
    fun tvOnlyPackages(): Set<String> = TV_ONLY_PACKAGES + TV_INPUT_PACKAGES

    /** Имя признака для `pm has-feature`. */
    fun leanbackFeature(): String = LEANBACK_FEATURE

    /** true — пакет относится к TV-слою (лаунчер или TV input). */
    fun isTvPackage(pkg: String): Boolean =
        pkg.trim() in TV_ONLY_PACKAGES || pkg.trim() in TV_INPUT_PACKAGES

    private fun tokens(raw: String): Set<String> =
        raw.lowercase().split(',', ' ', ';').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
}
