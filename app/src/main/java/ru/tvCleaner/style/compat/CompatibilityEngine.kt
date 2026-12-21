package ru.tvCleaner.style.compat

import ru.tvCleaner.style.model.CompatibilityResult
import ru.tvCleaner.style.model.CompatibilityStatus
import ru.tvCleaner.style.model.DeviceClassifier
import ru.tvCleaner.style.model.FingerprintParts
import ru.tvCleaner.style.model.OwnerProfile
import ru.tvCleaner.style.model.TvFamily
import ru.tvCleaner.style.model.TvIdentity
import ru.tvCleaner.style.model.TvProfile
import ru.tvCleaner.style.model.UniversalSafe

/**
 * Fail-closed проверка совместимости (TZ §4.5–4.7) — лестница уровней доверия.
 *
 * 1. FULL_SUPPORTED / DB_CONFIRMED — точное совпадение всех 8 полей fingerprint с записью
 *    базы CleanYourTV. Список пакетов берётся из профиля.
 * 1a. OWNER_CONFIRMED — те же 8 полей совпали с ВЛАДЕЛЕЦСКИМ отчётом (`owner_profiles.json`).
 *    Это отдельный, более слабый по происхождению уровень: списка для сборки в корпусе нет,
 *    доказательство — опубликованный отчёт владельца такого же ТВ. Точная запись базы всегда
 *    выигрывает; сборка той же модели, но другого buildId/incremental — FIRMWARE_MISMATCH.
 * 2. FAMILY_CONFIRMED — бренд и major-версия Android совпали, а product/device — по правилу
 *    заполненных списков семьи (см. [matchesFamily]). Сама прошивка не тестировалась:
 *    список — только autoSafe семьи.
 * 3. SAFE_GENERIC — ничего не совпало. Список — только вручную собранный allowlist
 *    `universal_safe.json`, где нет ни лаунчеров, ни претендентов на HOME.
 * 4. Отказ — неполная идентичность, AMBIGUOUS_PROFILE, Android ниже 8.0 (SDK 26).
 *
 * Fallback по бренду, по «похожей модели» и по частоте пакетов в корпусе отсутствует:
 * корпус CleanYourTV — вывод уже защищённой процедуры апстрима, поэтому его топ-строки
 * это как раз то, что апстрим отключает последним, после охраны HOME.
 */
object CompatibilityEngine {

    /** Лаунчеру нужно Android 8.0; ниже — отказ, а не «попробуем». */
    private const val MIN_SDK = 26

    /** Разбор fingerprint; null, если формат не тот. */
    fun parseFingerprint(raw: String): FingerprintParts? {
        val segments = raw.trim().split('/')
        if (segments.size != 6) return null
        val deviceRelease = segments[2].split(':')
        val incrementalType = segments[4].split(':')
        if (deviceRelease.size != 2 || incrementalType.size != 2) return null
        val parts = FingerprintParts(
            brand = segments[0].trim(),
            product = segments[1].trim(),
            device = deviceRelease[0].trim(),
            release = deviceRelease[1].trim(),
            buildId = segments[3].trim(),
            incremental = incrementalType[0].trim(),
            buildType = incrementalType[1].trim(),
            tags = segments[5].trim(),
            raw = raw.trim()
        )
        return if (listOf(parts.brand, parts.product, parts.device, parts.release, parts.buildId, parts.tags)
                .any { it.isBlank() }
        ) null else parts
    }

    /** Проверка без уровней доверия: только база. Оставлена для существующих вызовов. */
    fun evaluate(identity: TvIdentity?, profiles: List<TvProfile>): CompatibilityResult =
        evaluate(identity, profiles, emptyList(), UniversalSafe.EMPTY)

    fun evaluate(
        identity: TvIdentity?,
        profiles: List<TvProfile>,
        families: List<TvFamily>,
        universalSafe: UniversalSafe,
        /**
         * Владелецские профили (`owner_profiles.json`). Пусто — уровень OWNER_CONFIRMED
         * недоступен, и движок ведёт себя ровно как раньше.
         */
        ownerProfiles: List<OwnerProfile> = emptyList()
    ): CompatibilityResult {
        if (identity == null || !identity.isComplete()) {
            return CompatibilityResult(
                CompatibilityStatus.IDENTITY_INCOMPLETE, null, identity,
                "Не удалось полностью прочитать данные ТВ (модель или прошивка пустые). " +
                    "Изменения заблокированы."
            )
        }
        // Класс устройства проверяется ДО сопоставления с профилями: ни один уровень —
        // ни база, ни владелецский отчёт, ни семья, ни универсальный allowlist — не выдаётся
        // не-телевизору. Телефон в той же сети с `adb tcpip 5555` не должен получить ничего.
        val deviceClass = DeviceClassifier.classify(identity)
        if (!DeviceClassifier.isTv(deviceClass)) {
            return CompatibilityResult(
                CompatibilityStatus.NOT_A_TV, null, identity,
                DeviceClassifier.refusalRu(deviceClass)
                    ?: "Приложение работает только с телевизорами."
            )
        }

        val idFp = parseFingerprint(identity.fingerprintRaw)
            ?: return CompatibilityResult(
                CompatibilityStatus.IDENTITY_INCOMPLETE, null, identity,
                "Не удалось разобрать fingerprint прошивки ТВ. Изменения заблокированы."
            )

        // Лаунчер требует Android 8.0 (minSdk 26). Без версии API мы не знаем, что ставим.
        if (identity.sdk == null || identity.sdk < MIN_SDK) {
            return CompatibilityResult(
                CompatibilityStatus.ANDROID_VERSION_UNSUPPORTED, null, identity,
                "Версия Android на ТВ: ${identity.sdk ?: "не определена"} (нужна 8.0 / API $MIN_SDK и выше). " +
                    "Изменения заблокированы."
            )
        }

        val fullProfiles = profiles.filter {
            it.fingerprint != null && (it.compatibilityStatus == "FULL_SUPPORTED" ||
                (it.compatibilityStatus == "DB_CONFIRMED" && it.packages.isNotEmpty()))
        }

        val exact = fullProfiles.filter { fieldsEqual(it.fingerprint!!, idFp) }
        if (exact.isNotEmpty()) {
            val sdkOk = exact.filter { p ->
                identity.sdk == null || p.androidSdkMentioned == null || p.androidSdkMentioned == identity.sdk
            }
            if (sdkOk.isEmpty()) {
                return CompatibilityResult(
                    CompatibilityStatus.ANDROID_VERSION_UNSUPPORTED, null, identity,
                    "Профиль этого ТВ существует, но для другой версии Android " +
                        "(ТВ: API ${identity.sdk}). Изменения заблокированы."
                )
            }
            if (sdkOk.size > 1) {
                return CompatibilityResult(
                    CompatibilityStatus.AMBIGUOUS_PROFILE, null, identity,
                    "Нашлось сразу несколько одинаковых профилей для этого ТВ. Изменения заблокированы."
                )
            }
            val p = sdkOk.single()
            val status = if (p.compatibilityStatus == "FULL_SUPPORTED")
                CompatibilityStatus.FULL_SUPPORTED else CompatibilityStatus.DB_CONFIRMED
            return CompatibilityResult(
                status, p, identity,
                if (p.packages.isEmpty()) "Точная прошивка проверена. Доступна настройка домашнего экрана."
                else "Точная прошивка найдена в каталоге. Доступен план очистки.",
                scopePackages = p.packages
            )
        }

        // Владелецское подтверждение: та же строгая проверка 8 полей, что и для базы.
        // Стоит ПОСЛЕ точной записи базы (корпус сильнее) и ДО «профиль есть, но не проверен»:
        // опубликованный отчёт владельца на этой самой сборке — больше, чем запись без проверки.
        val ownerExact = ownerProfiles.filter { fieldsEqual(it.fingerprint, idFp) }
        if (ownerExact.isNotEmpty()) {
            val sdkOk = ownerExact.filter { it.sdk == null || it.sdk == identity.sdk }
            if (sdkOk.isEmpty()) {
                return CompatibilityResult(
                    CompatibilityStatus.ANDROID_VERSION_UNSUPPORTED, null, identity,
                    "Отчёт владельца для этой прошивки есть, но для другой версии Android " +
                        "(ТВ: API ${identity.sdk}). Изменения заблокированы."
                )
            }
            if (sdkOk.size > 1) {
                return CompatibilityResult(
                    CompatibilityStatus.AMBIGUOUS_PROFILE, null, identity,
                    "Нашлось сразу несколько владелецских отчётов для этой прошивки. Изменения заблокированы."
                )
            }
            val op = sdkOk.single()
            return CompatibilityResult(
                CompatibilityStatus.OWNER_CONFIRMED, null, identity,
                "Модель и прошивка точно совпадают с отчётами владельцев таких же ТВ " +
                    "(${op.retailName.ifBlank { op.model }}). Источников: ${op.sources.size}. " +
                    "Это НЕ проверенная база CleanYourTV: списка для этой сборки в ней нет, " +
                    "разрешённые пакеты собраны по сообщениям владельцев именно этой прошивки — " +
                    "${op.safe.size} шт. Очистка разрешена.",
                scopePackages = op.safe,
                askPackages = op.askFirst,
                ownerProfile = op
            )
        }

        val reviewExact = profiles.filter {
            it.compatibilityStatus == "REVIEW_REQUIRED" && it.fingerprint != null &&
                fieldsEqual(it.fingerprint, idFp)
        }
        if (reviewExact.isNotEmpty()) {
            return CompatibilityResult(
                CompatibilityStatus.REVIEW_REQUIRED, null, identity,
                "Такая модель и прошивка есть в нашей базе, но этот профиль ещё не проверен " +
                    "на реальном телевизоре. По правилам безопасности изменения заблокированы, " +
                    "пока человек не подтвердит профиль проверкой на ТВ."
            )
        }

        // Модель подтверждена владельцами, а сборка другая: списки НЕ переносим.
        val ownerSameDevice = ownerProfiles.filter { sameDevice(it.fingerprint, idFp) }
        if (ownerSameDevice.isNotEmpty()) {
            val known = ownerSameDevice.joinToString(", ") { "${it.model} ${it.fingerprint.buildId}" }
            return CompatibilityResult(
                CompatibilityStatus.FIRMWARE_MISMATCH, null, identity,
                "Эта модель ТВ подтверждена отчётами владельцев, но прошивка другая " +
                    "(ваша сборка ${idFp.buildId}, в отчётах — $known). Переносить список " +
                    "с чужой сборки нельзя: изменения заблокированы."
            )
        }

        val sameDeviceProfiles = fullProfiles.filter { sameDevice(it.fingerprint!!, idFp) }
        val releaseMajor = idFp.release.trim().toIntOrNull()

        // Семья: бренд и major-версия Android, затем product и device по правилу списков.
        val familyMatches = families.filter { matchesFamily(it, idFp, releaseMajor) }
        if (familyMatches.size > 1) {
            return CompatibilityResult(
                CompatibilityStatus.AMBIGUOUS_PROFILE, null, identity,
                "Под описание этого ТВ подходит сразу ${familyMatches.size} семьи прошивок " +
                    "(${familyMatches.joinToString(", ") { it.familyId }}). Изменения заблокированы."
            )
        }
        val family = familyMatches.singleOrNull()
        if (family != null && family.autoSafe.isNotEmpty()) {
            return CompatibilityResult(
                CompatibilityStatus.FAMILY_CONFIRMED, null, identity,
                "Прошивка из семьи «${family.familyId}» (${family.brand}, доказательств: " +
                    "${family.evidenceLevel}). Эта конкретная сборка не тестировалась, поэтому " +
                    "разрешены только общие для семьи пакеты: ${family.autoSafe.size}.",
                scopePackages = family.autoSafe,
                askPackages = family.askFirst,
                guardedPackages = family.guarded,
                familyId = family.familyId
            )
        }

        // Ничего не совпало: только явный универсальный allowlist.
        if (universalSafe.autoSafe.isNotEmpty()) {
            val tail = if (sameDeviceProfiles.isNotEmpty())
                " Эта модель есть в базе, но для другой прошивки (сборка ${idFp.buildId}), " +
                    "поэтому её список не применяется."
            else ""
            return CompatibilityResult(
                CompatibilityStatus.SAFE_GENERIC, null, identity,
                "Проверенного профиля для этой прошивки нет.$tail Разрешён только универсальный " +
                    "список из ${universalSafe.autoSafe.size} пакетов: он собран вручную, без лаунчеров " +
                    "и без приложений, отвечающих на HOME. Ничего не отмечено по умолчанию.",
                scopePackages = universalSafe.autoSafe,
                askPackages = universalSafe.askFirst
            )
        }

        if (sameDeviceProfiles.isNotEmpty()) {
            return CompatibilityResult(
                CompatibilityStatus.FIRMWARE_MISMATCH, null, identity,
                "Эта модель ТВ нам известна, но прошивка другая (сборка " +
                    "${idFp.buildId}). Для вашей прошивки проверенного профиля нет — изменения заблокированы."
            )
        }

        return CompatibilityResult(
            CompatibilityStatus.NO_EXACT_PROFILE, null, identity,
            "Для этой модели и прошивки нет проверенного профиля в встроенной базе. Изменения заблокированы."
        )
    }

    /**
     * Предикат семейства — чистая функция, проверяемая тестами без Android.
     *
     * Совпасть должны бренд (точно, по нормализованному токену) и major-версия Android.
     * Дальше правило по заполненным спискам:
     *  - заполнены оба списка  → совпасть должны И product, И device;
     *  - заполнен только один  → совпасть должен он;
     *  - оба пусты             → семья не совпадает никогда (fail closed).
     *
     * Никаких подстрок и «похожих» имён: одно совпадение device-токена не должно
     * открывать весь список семьи бренда.
     */
    fun matchesFamily(family: TvFamily, idFp: FingerprintParts, releaseMajor: Int?): Boolean {
        if (releaseMajor == null || releaseMajor !in family.releases) return false
        if (family.brandExact.none { normToken(it) == normToken(idFp.brand) }) return false
        val hasProduct = family.productExact.isNotEmpty()
        val hasDevice = family.deviceExact.isNotEmpty()
        if (!hasProduct && !hasDevice) return false
        val productOk = !hasProduct || family.productExact.any { normToken(it) == normToken(idFp.product) }
        val deviceOk = !hasDevice || family.deviceExact.any { normToken(it) == normToken(idFp.device) }
        return productOk && deviceOk
    }

    private fun normToken(s: String): String =
        s.trim().lowercase().replace(Regex("\\s+"), " ").trimEnd('.')

    private fun normBuild(s: String): String = s.trim().trimEnd('.')

    private fun fieldsEqual(a: FingerprintParts, b: FingerprintParts): Boolean =
        normToken(a.brand) == normToken(b.brand) &&
            normToken(a.product) == normToken(b.product) &&
            normToken(a.device) == normToken(b.device) &&
            normBuild(a.release) == normBuild(b.release) &&
            normBuild(a.buildId) == normBuild(b.buildId) &&
            normBuild(a.incremental) == normBuild(b.incremental) &&
            normToken(a.buildType) == normToken(b.buildType) &&
            normToken(a.tags) == normToken(b.tags)

    /**
     * Строгое сравнение fingerprint по тем же 8 полям — для движка, который обязан
     * отказаться, если ТВ подменили или прошивка обновилась между подключением и очисткой.
     */
    fun fingerprintsMatch(a: FingerprintParts, b: FingerprintParts): Boolean = fieldsEqual(a, b)

    private fun sameDevice(a: FingerprintParts, b: FingerprintParts): Boolean =
        normToken(a.brand) == normToken(b.brand) &&
            normToken(a.product) == normToken(b.product) &&
            normToken(a.device) == normToken(b.device)
}
