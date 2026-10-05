package com.arclune.security

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import com.arclune.BuildConfig
import java.security.MessageDigest
import java.util.Locale

/**
 * Validates the runtime signing certificate of the Arclune application.
 *
 * In release builds, enforces that the application is signed with the genuine
 * Arclune release key. In debug builds, allows development workflows to proceed.
 */
object ReleaseCertificateVerifier {

    /**
     * Canonical SHA-256 fingerprint of the private Arclune release certificate.
     */
    const val EXPECTED_RELEASE_CERT_SHA256 =
        "8F:AD:5A:DA:8F:69:34:18:CD:01:FA:3B:5D:65:82:C3:9C:26:22:6C:7E:61:2B:F8:9C:7B:2F:11:BA:12:89:94"

    sealed interface VerificationResult {
        object Success : VerificationResult
        object DebugDevelopmentMode : VerificationResult
        data class Failure(val reason: FailureReason) : VerificationResult
    }

    enum class FailureReason {
        MISSING_SIGNING_INFO,
        NO_SIGNERS_FOUND,
        MULTIPLE_SIGNERS_UNEXPECTED,
        CERTIFICATE_FINGERPRINT_MISMATCH,
        COMPUTATION_ERROR
    }

    /**
     * Verifies the application's runtime signing certificate.
     *
     * @param context Application context
     * @param isDebug Whether running in debug/development mode (defaults to BuildConfig.DEBUG)
     * @param expectedFingerprint Expected SHA-256 certificate fingerprint
     */
    fun verify(
        context: Context,
        isDebug: Boolean = BuildConfig.DEBUG,
        expectedFingerprint: String = EXPECTED_RELEASE_CERT_SHA256
    ): VerificationResult {
        if (isDebug) {
            return VerificationResult.DebugDevelopmentMode
        }

        val (hasMultipleSigners, signatures) = getSignatures(context)
        return verifySignatures(
            signatures = signatures,
            hasMultipleSigners = hasMultipleSigners,
            isDebug = false,
            expectedFingerprint = expectedFingerprint
        )
    }

    /**
     * Evaluates certificate signatures against expected release identity.
     */
    fun verifySignatures(
        signatures: Array<Signature>?,
        hasMultipleSigners: Boolean,
        isDebug: Boolean,
        expectedFingerprint: String = EXPECTED_RELEASE_CERT_SHA256
    ): VerificationResult {
        if (isDebug) {
            return VerificationResult.DebugDevelopmentMode
        }

        if (signatures == null) {
            return VerificationResult.Failure(FailureReason.MISSING_SIGNING_INFO)
        }

        if (hasMultipleSigners || signatures.size > 1) {
            return VerificationResult.Failure(FailureReason.MULTIPLE_SIGNERS_UNEXPECTED)
        }

        if (signatures.isEmpty()) {
            return VerificationResult.Failure(FailureReason.NO_SIGNERS_FOUND)
        }

        return try {
            val certBytes = signatures[0].toByteArray()
            val actualDigest = computeSha256Digest(certBytes)
            val normalizedActual = normalizeFingerprint(actualDigest)
            val normalizedExpected = normalizeFingerprint(expectedFingerprint)

            if (normalizedActual.equals(normalizedExpected, ignoreCase = true)) {
                VerificationResult.Success
            } else {
                VerificationResult.Failure(FailureReason.CERTIFICATE_FINGERPRINT_MISMATCH)
            }
        } catch (_: Exception) {
            VerificationResult.Failure(FailureReason.COMPUTATION_ERROR)
        }
    }

    /**
     * Retrieves application signing certificates using modern SigningInfo on API 28+
     * with compatible fallback for API 26-27.
     */
    @Suppress("DEPRECATION")
    fun getSignatures(context: Context): Pair<Boolean, Array<Signature>?> {
        return try {
            val pm = context.packageManager
            val packageName = context.packageName

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val packageInfo: PackageInfo = pm.getPackageInfo(
                    packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                val signingInfo = packageInfo.signingInfo ?: return Pair(false, null)
                val hasMultiple = signingInfo.hasMultipleSigners()
                val signers = signingInfo.apkContentsSigners
                Pair(hasMultiple, signers)
            } else {
                val packageInfo: PackageInfo = pm.getPackageInfo(
                    packageName,
                    PackageManager.GET_SIGNATURES
                )
                val signatures = packageInfo.signatures
                val hasMultiple = (signatures?.size ?: 0) > 1
                Pair(hasMultiple, signatures)
            }
        } catch (_: Exception) {
            Pair(false, null)
        }
    }

    /**
     * Computes the SHA-256 hex digest for certificate DER bytes.
     */
    fun computeSha256Digest(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format(Locale.US, "%02X", b))
        }
        return sb.toString()
    }

    /**
     * Normalizes a fingerprint string by removing colons, spaces, and converting to uppercase.
     */
    fun normalizeFingerprint(fingerprint: String): String {
        return fingerprint
            .replace(":", "")
            .replace(" ", "")
            .trim()
            .uppercase(Locale.US)
    }
}
