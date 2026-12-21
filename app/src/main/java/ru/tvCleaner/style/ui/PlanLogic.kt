package ru.tvCleaner.style.ui

import ru.tvCleaner.style.model.CompatibilityResult
import ru.tvCleaner.style.model.CompatibilityStatus

/** Уровень совместимости в терминах интерфейса. */
enum class TierKind { EXACT, PARTIAL, REFUSED }

fun tierKind(result: CompatibilityResult?): TierKind = when (result?.status) {
    CompatibilityStatus.FULL_SUPPORTED,
    CompatibilityStatus.DB_CONFIRMED -> TierKind.EXACT

    CompatibilityStatus.OWNER_CONFIRMED,
    CompatibilityStatus.FAMILY_CONFIRMED,
    CompatibilityStatus.SAFE_GENERIC,
    CompatibilityStatus.CLEANUP_ONLY -> TierKind.PARTIAL

    else -> TierKind.REFUSED
}

fun tierTitle(result: CompatibilityResult?): String = when (result?.status) {
    CompatibilityStatus.NOT_A_TV -> "Это не телевизор"
    CompatibilityStatus.FULL_SUPPORTED, CompatibilityStatus.DB_CONFIRMED -> "Полное совпадение с базой"
    CompatibilityStatus.OWNER_CONFIRMED,
    CompatibilityStatus.FAMILY_CONFIRMED,
    CompatibilityStatus.SAFE_GENERIC,
    CompatibilityStatus.CLEANUP_ONLY -> "Доступна диагностика"
    CompatibilityStatus.IDENTITY_INCOMPLETE -> "Данные телевизора прочитаны не полностью"
    CompatibilityStatus.ANDROID_VERSION_UNSUPPORTED -> "Слишком старая версия Android"
    CompatibilityStatus.AMBIGUOUS_PROFILE -> "Подходит несколько профилей"
    CompatibilityStatus.REVIEW_REQUIRED -> "Профиль ещё не проверен"
    CompatibilityStatus.NO_EXACT_PROFILE, CompatibilityStatus.FIRMWARE_MISMATCH -> "Точного совпадения нет"
    CompatibilityStatus.PROFILE_RESTRICTED, CompatibilityStatus.INCOMPLETE_PROFILE -> "В базе неполные данные"
    CompatibilityStatus.LAUNCHER_UNSUPPORTED -> "Домашний экран не поддерживается"
    CompatibilityStatus.NOT_CONNECTED, null -> "Телевизор не подключён"
}

fun tierSummary(result: CompatibilityResult?): String = when (result?.status) {
    CompatibilityStatus.FULL_SUPPORTED, CompatibilityStatus.DB_CONFIRMED ->
        "Модель и прошивка совпадают с проверенной записью базы CleanYourTV."
    CompatibilityStatus.OWNER_CONFIRMED,
    CompatibilityStatus.FAMILY_CONFIRMED,
    CompatibilityStatus.SAFE_GENERIC,
    CompatibilityStatus.CLEANUP_ONLY ->
        "Для этой сборки доступны сведения о телевизоре. Очистка требует точного совпадения с проверенной записью базы."
    else -> result?.messageRu ?: "Сначала подключитесь к телевизору."
}

fun tierNextStep(result: CompatibilityResult?): String = when (result?.status) {
    CompatibilityStatus.FULL_SUPPORTED, CompatibilityStatus.DB_CONFIRMED -> ""
    CompatibilityStatus.NOT_A_TV -> "Подключитесь к телевизору с Android TV."
    CompatibilityStatus.IDENTITY_INCOMPLETE -> "Переподключитесь к телевизору и повторите проверку."
    CompatibilityStatus.ANDROID_VERSION_UNSUPPORTED -> "Нужен телевизор с Android 8.0 или новее."
    CompatibilityStatus.AMBIGUOUS_PROFILE -> "Нужна более точная запись прошивки в базе."
    CompatibilityStatus.REVIEW_REQUIRED -> "Профиль снимут с проверки после подтверждения на реальном телевизоре."
    else -> "Нужна проверенная запись базы для этой модели и прошивки."
}


/**
 * Корзина пакета в плане очистки. Названия — ровно те, что видит пользователь.
 */
enum class PlanBucket(val labelRu: String) {
    SAFE("безопасно"),
    ASK("спросить"),
    DEFERRED("отложенно"),
    PROTECTED("защищено — не трогали")
}

/** Результат раскладки: списки пакетов по корзинам и быстрый поиск корзины по имени. */
data class PlanSplit(
    val safe: List<String>,
    val ask: List<String>,
    val deferred: List<String>,
    val protected: List<String>
) {
    private val index: Map<String, PlanBucket> = HashMap<String, PlanBucket>().apply {
        safe.forEach { put(it, PlanBucket.SAFE) }
        ask.forEach { put(it, PlanBucket.ASK) }
        deferred.forEach { put(it, PlanBucket.DEFERRED) }
        protected.forEach { put(it, PlanBucket.PROTECTED) }
    }

    /** Пакеты, которые уйдут в работу: безопасные и подтверждённые пользователем. */
    val planned: List<String> = safe + ask

    val total: Int = index.size

    fun bucketOf(packageName: String): PlanBucket? = index[packageName]

    fun count(bucket: PlanBucket): Int = when (bucket) {
        PlanBucket.SAFE -> safe.size
        PlanBucket.ASK -> ask.size
        PlanBucket.DEFERRED -> deferred.size
        PlanBucket.PROTECTED -> protected.size
    }

    /** Строки для виртуализированного списка: одна запись на пакет, в порядке корзин. */
    fun ordered(): List<Pair<String, PlanBucket>> =
        safe.map { it to PlanBucket.SAFE } +
            ask.map { it to PlanBucket.ASK } +
            deferred.map { it to PlanBucket.DEFERRED } +
            protected.map { it to PlanBucket.PROTECTED }
}

/**
 * Раскладывает пакеты по корзинам. Порядок приоритетов — от самого осторожного:
 * защищено → спросить → безопасно. Дубликаты и пустые имена отбрасываются,
 * порядок исходного списка сохраняется.
 */
fun splitPlan(
    candidates: List<String>,
    askPackages: List<String>,
    guardedPackages: List<String>,
    denylistHits: Set<String>
): PlanSplit {
    val askSet = askPackages.toSet()
    val guardedSet = guardedPackages.toSet()
    val safe = ArrayList<String>()
    val ask = ArrayList<String>()
    val deferred = ArrayList<String>()
    val protected = ArrayList<String>()
    val seen = HashSet<String>()

    candidates.forEach { raw ->
        val pkg = raw.trim()
        if (pkg.isEmpty() || !seen.add(pkg)) return@forEach
        when {
            pkg in denylistHits || pkg in guardedSet -> protected.add(pkg)
            pkg in askSet -> ask.add(pkg)
            else -> safe.add(pkg)
        }
    }
    return PlanSplit(safe, ask, deferred, protected)
}

/** Пояснение к строке пакета: почему он в этой корзине. */
fun packageReason(bucket: PlanBucket, alreadyDisabled: Boolean): String = when {
    alreadyDisabled -> "Уже отключён на телевизоре."
    bucket == PlanBucket.PROTECTED -> "В блок-листе профиля: отключение запрещено."
    bucket == PlanBucket.DEFERRED ->
        "Пакет защищён при очистке."
    bucket == PlanBucket.ASK -> "Нужно ваше подтверждение — может быть нужен."
    else -> "В проверенном списке для этой прошивки."
}
