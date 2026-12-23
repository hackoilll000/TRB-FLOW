package com.example.core.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.security.MessageDigest

enum class IntegrityStatus {
    VERIFIED,
    UNPINNED_DEV,
    TAMPER_DETECTED,
}

data class IntegrityReport(
    val status: IntegrityStatus,
    val currentCertSha256: String,
    val expectedCertSha256: String,
    val message: String,
)

/**
 * Verifies the installed APK's signing certificate SHA-256 fingerprint to detect
 * unauthorized repackaging or modification.
 *
 * IMPORTANT: Set [PINNED_RELEASE_CERT_SHA256] to your release keystore SHA-256
 * (64 lowercase hex characters, no colons) before publishing a public release.
 * While blank, verification runs in diagnostic mode so development builds do not
 * lock out the publisher.
 */
object AppIntegrityGuard {

    const val EXPECTED_APPLICATION_ID: String = "com.aistudio.freefall.vqkrmx"

    const val PINNED_RELEASE_CERT_SHA256: String = ""

    const val TAMPER_MESSAGE: String =
        "You are trying to modify this app or cheat. That is why all services and app permissions have been cancelled. You cannot use this app anymore."

    fun verify(
        context: Context,
        expectedSha256Override: String = PINNED_RELEASE_CERT_SHA256,
        expectedApplicationIdOverride: String = EXPECTED_APPLICATION_ID,
    ): IntegrityReport {
        val actualPkg = context.packageName.orEmpty()
        val actual = readSigningCertSha256(context)
        return evaluateIntegrity(
            actualPackageName = actualPkg,
            expectedPackageName = expectedApplicationIdOverride,
            actualSha256 = actual,
            expectedSha256 = expectedSha256Override,
        )
    }

    /** Evaluates both package-ID repackaging and signing-certificate fingerprint tampering. */
    fun evaluateIntegrity(
        actualPackageName: String,
        expectedPackageName: String,
        actualSha256: String,
        expectedSha256: String,
    ): IntegrityReport {
        val normalizedActual = normalizeHex(actualSha256)
        val normalizedExpected = normalizeHex(expectedSha256)
        if (expectedPackageName.isNotBlank() &&
            actualPackageName.isNotBlank() &&
            actualPackageName != expectedPackageName &&
            actualPackageName != "com.example"
        ) {
            return IntegrityReport(
                status = IntegrityStatus.TAMPER_DETECTED,
                currentCertSha256 = normalizedActual,
                expectedCertSha256 = normalizedExpected,
                message = TAMPER_MESSAGE,
            )
        }
        return evaluateFingerprint(
            actualSha256 = normalizedActual,
            expectedSha256 = normalizedExpected,
        )
    }

    /** Pure, unit-testable fingerprint comparison helper. */
    fun evaluateFingerprint(
        actualSha256: String,
        expectedSha256: String,
    ): IntegrityReport {
        val normalizedActual = normalizeHex(actualSha256)
        val normalizedExpected = normalizeHex(expectedSha256)
        return when {
            normalizedExpected.isEmpty() -> IntegrityReport(
                status = IntegrityStatus.UNPINNED_DEV,
                currentCertSha256 = normalizedActual,
                expectedCertSha256 = "",
                message = "Signature pin not configured (development mode). Copy the SHA-256 fingerprint below before publishing a release.",
            )
            normalizedActual.isNotEmpty() && normalizedActual == normalizedExpected -> IntegrityReport(
                status = IntegrityStatus.VERIFIED,
                currentCertSha256 = normalizedActual,
                expectedCertSha256 = normalizedExpected,
                message = "Official APK signature verified.",
            )
            else -> IntegrityReport(
                status = IntegrityStatus.TAMPER_DETECTED,
                currentCertSha256 = normalizedActual,
                expectedCertSha256 = normalizedExpected,
                message = TAMPER_MESSAGE,
            )
        }
    }

    fun normalizeHex(raw: String): String =
        raw.lowercase().filter { it in '0'..'9' || it in 'a'..'f' }

    @Suppress("DEPRECATION")
    fun readSigningCertSha256(context: Context): String = runCatching {
        val pm = context.packageManager
        val pkgName = context.packageName
        val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo
            val sigs = if (signingInfo?.hasMultipleSigners() == true) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo?.signingCertificateHistory
            }
            sigs?.firstOrNull()?.toByteArray()
        } else {
            val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
            info.signatures?.firstOrNull()?.toByteArray()
        }
        if (certBytes == null) return@runCatching ""
        sha256Hex(certBytes)
    }.getOrDefault("")

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            sb.append(HEX_CHARS[v ushr 4])
            sb.append(HEX_CHARS[v and 0x0F])
        }
        return sb.toString()
    }

    private const val HEX_CHARS = "0123456789abcdef"
}
