package ru.tvCleaner.style.adb

/**
 * Защита пакетов: что можно отключать, а что нельзя ни при каких условиях.
 *
 * [CORE_RE] и [CORE_OK] дословно повторяют `upstream/cleanyourtv/tools/disable.sh` строки 108–109
 * (совпадение проверяет `PackageGuardTest` и `universal_safe.json`). Правила остальных категорий
 * взяты оттуда же: `NOT_LAUNCHERS` и `FALLBACK_HOME_RE` — `tools/check.py` строки 53–62,
 * `KNOWN_LAUNCHERS` — `disable.sh` строка 154.
 *
 * Модуль без зависимостей от Android: чистые функции, покрытые JVM-тестами.
 */
object PackageGuard {

    /** Ядро Android и TV-middleware. Якоря обязательны: иначе совпадёт префикс. */
    const val CORE_RE =
        """^(android|android\.ext\.(services|shared)|com\.(google\.)?android\.sdksandbox|com\.android\.location\.fused|com\.android\.systemui|com\.android\.shell|com\.android\.phone|com\.android\.settings|com\.android\.tv\.settings|com\.(google\.)?android\.(permissioncontroller|packageinstaller|ext\.services|ext\.shared|modulemetadata)|com\.google\.android\.overlay\.modules.*|com\.android\.providers\..*|com\.cltv\.mal|com\.mediatek\.(tis|tv\.service|tv\.agent))$"""

    /** Провайдеры, которые проверенные списки отключают: из-под [CORE_RE] их надо выпустить. */
    const val CORE_OK =
        """^com\.android\.providers\.(calendar|contacts|userdictionary|blockednumber)$"""

    const val SETUP_WRAITH = "com.google.android.tungsten.setupwraith"

    /** Наш собственный домашний экран: ставим и проверяем сами, в guarded-логике не участвует. */
    const val OUR_LAUNCHER = "com.gathin.tvhome"

    /** Платформенный пакет: единственное допустимое имя без точки (входит в [CORE_RE]). */
    private const val PLATFORM_PACKAGE = "android"

    /** Стоковые домашние экраны из `disable.sh` строка 154. */
    val KNOWN_LAUNCHERS = setOf(
        "com.google.android.tvlauncher",
        "com.google.android.apps.tv.launcherx",
        "com.google.android.leanbacklauncher",
        "com.mitv.tvhome",
        "com.droidlogic.mboxlauncher"
    )

    /** Отвечают HOME, но лаунчерами не являются (`check.py` NOT_LAUNCHERS). */
    private val NOT_LAUNCHERS = setOf(
        SETUP_WRAITH,
        "com.android.tv.settings",
        "com.android.settings",
        "com.android.provision"
    )

    /** Заводские приложения, чьё имя не содержит общего маркера. */
    private val FACTORY_EXACT = setOf("com.cvte.tv.hkcfac")

    /** Маркеры заводских и тестовых приложений (`disable.sh`, `check.py` FACTORY_HOME_RE). */
    private val FACTORY_MARKERS = listOf("factorytest", "factory_test", "factorymode", "factorymenu")

    /** Лаунчер CVTE: на его прошивках это домашний экран, а не обычное приложение. */
    private const val CVTE_LAUNCHER_PREFIX = "com.cvte.tv.launcher"

    /**
     * Пакеты, запрещённые к отключению на реальных сборках пользователя, независимо от того,
     * что написано в профиле или списке уровня. Это не «страховка на всякий случай»:
     * каждая запись — доказанный риск из отчётов владельцев (см. `assets/owner_profiles.json`).
     *
     *  - `ru.haier.evo` — обычный (DEFAULT) претендент на HOME на Haier holargos: его отключение
     *    отдаёт домашний экран рекламному Haier EVO;
     *  - `com.telink.lt` — BLE-прошивка пульта («RC update»); что теряется при отключении,
     *    не проверял никто;
     *  - `com.mediatek.tis` — владеет HDMI 1–4 и AV через HdmiInputService/CompositeInputService:
     *    отключил вход — на экране «нет сигнала» (дублирует CORE_RE осознанно);
     *  - `com.xiaomi.tvqs.overseas.y24` — на родственной сборке MZTU0 доказанно убивает
     *    кнопку Settings; на MZTU1 не проверялось;
     *  - `com.mediatek.android.leanbacklauncher.partnercustomizer` — его потеря обнуляет
     *    иконки Inputs/Wi-Fi на Leanback.
     */
    val DEVICE_NEVER = setOf(
        "ru.haier.evo",
        "com.telink.lt",
        "com.mediatek.tis",
        "com.xiaomi.tvqs.overseas.y24",
        "com.mediatek.android.leanbacklauncher.partnercustomizer"
    )

    /** Запрещённые в имени пакета символы оболочки и подстановки (точка — разрешена). */
    private const val SHELL_METACHARACTERS = "'\"`\$;|&()<>\u005C*?[]{}# "

    private const val MIN_PACKAGE_LENGTH = 3
    private const val MAX_PACKAGE_LENGTH = 255

    private val PACKAGE_RE = Regex("^[a-z][a-z0-9_]*(\\.[a-z0-9_]+)+$")
    private val core = Regex(CORE_RE)
    private val deviceRole = Regex(
        "launcher|tvhome|leanback|partnercustomizer|" +
            "(^|[._])(home|homepage|hdmi[a-z0-9]*|displayport|cec|usb[a-z0-9]*|tuner|dvb|tvinput|" +
            "input[a-z0-9]*|remote[a-z0-9]*|keyboard|ime|power[a-z0-9]*|standby|media|" +
            "mediacenter|mediaplayer|audioproxy|storage|documentsui|filemanager|downloads|" +
            "audio|bluetooth|wifi|ethernet|network[a-z0-9]*|tethering|connectivity|" +
            "system[a-z0-9]*|provision|setupwizard|updater|ota|gms|vending)([._]|$)"
    )
    private val coreOk = Regex(CORE_OK)

    /** Что означает пакет для безопасности. */
    enum class Verdict {
        /** Обычный пакет: отключать можно. */
        SAFE,
        /** Ядро Android, TV-middleware или never-список: отключать нельзя никогда. */
        PROTECTED,
        /** Домашний экран: защищён при очистке. */
        LAUNCHER,
        /** Заводское или тестовое приложение: не отключать и не запускать. */
        FACTORY,
        /** Обнаружен на ТВ как обработчик входов или Settings (ставится движком по живому запросу). */
        INPUT_HANDLER,
        /** Первый запуск: отключается запрещено при очистке. */
        SETUP_WRAITH,
        /** Просит android.permission.TV_INPUT_HARDWARE: слой под HDMI/AV/тюнером. */
        TV_INPUT,
        /** Имя не прошло проверку формата: в shell такое подставлять нельзя. */
        UNKNOWN
    }

    /** Итог разбора списка: что можно, что нельзя и почему. */
    data class GuardReport(
        val allowed: List<String>,
        val blocked: List<Pair<String, Verdict>>,
        /** Имена, не прошедшие проверку формата (инъекция, wildcard, пустая строка). */
        val invalid: List<String>
    ) {
        /** Записи, при которых запуск отменяется целиком: ТВ может не загрузиться. */
        val hardBlocked: List<Pair<String, Verdict>>
            get() = blocked.filter { it.second != Verdict.LAUNCHER && it.second != Verdict.SETUP_WRAITH }

        /** Битое имя — тоже причина не начинать: в shell такое подставлять нельзя. */
        val hasHardBlock: Boolean get() = hardBlocked.isNotEmpty() || invalid.isNotEmpty()

        fun packagesOf(verdict: Verdict): List<String> = blocked.filter { it.second == verdict }.map { it.first }
    }

    /**
     * Единственная проверка имени пакета: строчная буква в начале, сегменты через точку,
     * только `a-z0-9_`, без символов оболочки. Используется и здесь, и в `AdbTvClient`.
     * Односегментное исключение — только `android`: это имя платформенного пакета из CORE_RE.
     */
    fun isValidPackage(pkg: String): Boolean {
        if (pkg.length !in MIN_PACKAGE_LENGTH..MAX_PACKAGE_LENGTH) return false
        if (pkg.any { it in SHELL_METACHARACTERS }) return false
        if (pkg == PLATFORM_PACKAGE) return true
        return PACKAGE_RE.matches(pkg)
    }

    /** Компонент `пакет/Активити` или `пакет/.Активити` — для `set-home-activity`. */
    fun isValidComponent(component: String): Boolean {
        if (component.length !in MIN_PACKAGE_LENGTH..MAX_PACKAGE_LENGTH) return false
        if (component.any { it in SHELL_METACHARACTERS }) return false
        val pkg = component.substringBefore('/')
        val cls = component.substringAfter('/', "")
        if (cls.isEmpty() || !isValidPackage(pkg)) return false
        return cls.all { it.isLetterOrDigit() || it == '.' || it == '_' || it == '$' } &&
            cls.any { it.isLetter() }
    }

    fun isCore(pkg: String): Boolean {
        val name = pkg.trim()
        return core.matches(name) && !coreOk.matches(name)
    }

    fun isKnownLauncher(pkg: String): Boolean {
        val name = pkg.trim()
        return name in KNOWN_LAUNCHERS || name == OUR_LAUNCHER || name.startsWith(CVTE_LAUNCHER_PREFIX)
    }

    /** Заводское или тестовое приложение: HOME ему отдавать нельзя, отключать — тоже. */
    fun looksFactoryOrTest(pkg: String): Boolean {
        val name = pkg.trim().lowercase()
        if (name in FACTORY_EXACT) return true
        if (name.startsWith("com.cvte.") && name.contains("fac")) return true
        return FACTORY_MARKERS.any { name.contains(it) }
    }

    /** Отвечает HOME, но лаунчером не является: настройки, setupwizard, provision. */
    fun isNotLauncher(pkg: String): Boolean = pkg.trim() in NOT_LAUNCHERS

    /** Пакет из доказанного никогда-списка: на реальных ТВ его не отключают ни при каких уровнях. */
    fun isDeviceNever(pkg: String): Boolean = pkg.trim() in DEVICE_NEVER

    /** Один пакет по имени: ядро, setupwraith, заводское, лаунчер или обычный. */
    fun classify(pkg: String): Verdict {
        val name = pkg.trim()
        return when {
            !isValidPackage(name) -> Verdict.UNKNOWN
            isCore(name) -> Verdict.PROTECTED
            isDeviceNever(name) -> Verdict.PROTECTED
            name == SETUP_WRAITH -> Verdict.SETUP_WRAITH
            looksFactoryOrTest(name) -> Verdict.FACTORY
            isKnownLauncher(name) -> Verdict.LAUNCHER
            deviceRole.containsMatchIn(name) -> Verdict.PROTECTED
            else -> Verdict.SAFE
        }
    }

    /** Разбор списка без never-списка. */
    fun audit(list: List<String>): GuardReport = audit(list, emptyList())

    /**
     * Разбор списка с продуктовым never-списком. Порядок входа сохраняется, дубликаты
     * схлопываются, ни одна запись не теряется молча: каждая попадает в [GuardReport.allowed],
     * [GuardReport.blocked] или [GuardReport.invalid].
     */
    fun audit(list: List<String>, neverList: List<String>): GuardReport {
        val never = neverList.map { it.trim() }.toSet()
        val allowed = ArrayList<String>()
        val blocked = ArrayList<Pair<String, Verdict>>()
        val invalid = ArrayList<String>()
        val seen = HashSet<String>()
        for (raw in list) {
            val pkg = raw.trim()
            if (!seen.add(pkg)) continue
            val verdict = classify(pkg).let {
                if (it == Verdict.SAFE && pkg in never) Verdict.PROTECTED else it
            }
            when (verdict) {
                Verdict.UNKNOWN -> invalid.add(pkg)
                Verdict.SAFE -> allowed.add(pkg)
                else -> blocked.add(pkg to verdict)
            }
        }
        return GuardReport(allowed, blocked, invalid)
    }

    /** Причина по-русски для отчёта и UI. */
    fun reason(verdict: Verdict): String = when (verdict) {
        Verdict.SAFE -> "разрешён"
        Verdict.PROTECTED -> "системный пакет или компонент функций телевизора"
        Verdict.LAUNCHER -> "домашний экран: защищён при очистке"
        Verdict.FACTORY -> "заводское или тестовое приложение: не отключаем и не запускаем"
        Verdict.INPUT_HANDLER -> "им открываются входы или Settings"
        Verdict.SETUP_WRAITH -> "первый запуск и настройка устройства: защищены при очистке"
        Verdict.TV_INPUT -> "слой под HDMI/AV/тюнером: без него входы останутся чёрными"
        Verdict.UNKNOWN -> "недопустимое имя пакета"
    }

    /**
     * Точная причина для пакета из [DEVICE_NEVER]; null — пакета там нет.
     * Нужна, чтобы отчёт называл доказанный риск, а не общее «ядро Android».
     */
    fun deviceNeverReason(pkg: String): String? = when (pkg.trim()) {
        "ru.haier.evo" ->
            "претендент на домашний экран (DEFAULT): его отключение отдаёт Home рекламному Haier EVO"
        "com.telink.lt" ->
            "BLE-прошивка пульта (RC update): последствия отключения не проверял никто"
        "com.mediatek.tis" ->
            "владеет HDMI 1–4 и AV: отключение оставляет входы без сигнала"
        "com.xiaomi.tvqs.overseas.y24" ->
            "на родственной сборке доказанно убивает кнопку Settings"
        "com.mediatek.android.leanbacklauncher.partnercustomizer" ->
            "его потеря обнуляет иконки Inputs и Wi-Fi на Leanback"
        else -> null
    }
}
