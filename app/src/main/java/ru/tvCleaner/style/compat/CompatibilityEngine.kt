package ru.tvCleaner.style.compat

import ru.tvCleaner.style.model.CompatibilityResult
import ru.tvCleaner.style.model.CompatibilityStatus
import ru.tvCleaner.style.model.FingerprintParts
import ru.tvCleaner.style.model.TvIdentity
import ru.tvCleaner.style.model.TvProfile

/**
 * Fail-closed проверка совместимости (TZ §4.5–4.7).
 *
 * Подтверждением считается запись в базе CleanYourTV с ТОЧНЫМ fingerprint
 * (brand/product/device/release/buildId/incremental/type/tags) и непустым списком
 * пакетов — статус DB_CONFIRMED (или FULL_SUPPORTED для проверенных на реальном ТВ).
 * Никаких fallback по бренду, похожих моделей, CLEANUP_ONLY или «примерно той же
 * прошивки» здесь нет: любое сомнение — блокировка всех меняющих операций.
 */
object CompatibilityEngine {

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

    private fun sameDevice(a: FingerprintParts, b: FingerprintParts): Boolean =
        normToken(a.brand) == normToken(b.brand) &&
            normToken(a.product) == normToken(b.product) &&
            normToken(a.device) == normToken(b.device)

    fun evaluate(identity: TvIdentity?, profiles: List<TvProfile>): CompatibilityResult {
        if (identity == null || !identity.isComplete()) {
            return CompatibilityResult(
                CompatibilityStatus.IDENTITY_INCOMPLETE, null, identity,
                "Не удалось полностью прочитать данные ТВ (модель или прошивка пустые). " +
                    "Изменения заблокированы."
            )
        }
        val idFp = parseFingerprint(identity.fingerprintRaw)
            ?: return CompatibilityResult(
                CompatibilityStatus.IDENTITY_INCOMPLETE, null, identity,
                "Не удалось разобрать fingerprint прошивки ТВ. Изменения заблокированы."
            )

        val fullProfiles = profiles.filter {
            (it.compatibilityStatus == "FULL_SUPPORTED" || it.compatibilityStatus == "DB_CONFIRMED") &&
                it.fingerprint != null && it.packages.isNotEmpty()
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
                "Модель и прошивка точно совпадают с базой CleanYourTV (запись «${p.profileId}»). " +
                    "Очистка разрешена."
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

        val sameDeviceProfiles = fullProfiles.filter { sameDevice(it.fingerprint!!, idFp) }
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
}
