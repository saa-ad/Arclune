package com.arclune.security

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.security.MessageDigest
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class ReleaseCertificateVerifierTest {

    private val fakeCertBytes = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10)
    private val fakeCertSha256: String = run {
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(fakeCertBytes)
        digest.joinToString("") { "%02X".format(Locale.US, it) }
    }

    private val fakeSignature = Signature(fakeCertBytes)
    private val mismatchedSignature = Signature(byteArrayOf(99, 98, 97))

    @Test
    fun verifySignatures_validExpectedCertificate_accepted() {
        val result = ReleaseCertificateVerifier.verifySignatures(
            signatures = arrayOf(fakeSignature),
            hasMultipleSigners = false,
            isDebug = false,
            expectedFingerprint = fakeCertSha256
        )
        assertThat(result).isEqualTo(ReleaseCertificateVerifier.VerificationResult.Success)
    }

    @Test
    fun verifySignatures_mismatchedCertificate_rejected() {
        val result = ReleaseCertificateVerifier.verifySignatures(
            signatures = arrayOf(mismatchedSignature),
            hasMultipleSigners = false,
            isDebug = false,
            expectedFingerprint = fakeCertSha256
        )
        assertThat(result).isInstanceOf(ReleaseCertificateVerifier.VerificationResult.Failure::class.java)
        val failure = result as ReleaseCertificateVerifier.VerificationResult.Failure
        assertThat(failure.reason).isEqualTo(ReleaseCertificateVerifier.FailureReason.CERTIFICATE_FINGERPRINT_MISMATCH)
    }

    @Test
    fun verifySignatures_missingSigningInformation_rejected() {
        val result = ReleaseCertificateVerifier.verifySignatures(
            signatures = null,
            hasMultipleSigners = false,
            isDebug = false,
            expectedFingerprint = fakeCertSha256
        )
        assertThat(result).isInstanceOf(ReleaseCertificateVerifier.VerificationResult.Failure::class.java)
        val failure = result as ReleaseCertificateVerifier.VerificationResult.Failure
        assertThat(failure.reason).isEqualTo(ReleaseCertificateVerifier.FailureReason.MISSING_SIGNING_INFO)
    }

    @Test
    fun verifySignatures_emptySigners_rejected() {
        val result = ReleaseCertificateVerifier.verifySignatures(
            signatures = emptyArray(),
            hasMultipleSigners = false,
            isDebug = false,
            expectedFingerprint = fakeCertSha256
        )
        assertThat(result).isInstanceOf(ReleaseCertificateVerifier.VerificationResult.Failure::class.java)
        val failure = result as ReleaseCertificateVerifier.VerificationResult.Failure
        assertThat(failure.reason).isEqualTo(ReleaseCertificateVerifier.FailureReason.NO_SIGNERS_FOUND)
    }

    @Test
    fun verifySignatures_multipleSignersFlag_rejected() {
        val result = ReleaseCertificateVerifier.verifySignatures(
            signatures = arrayOf(fakeSignature),
            hasMultipleSigners = true,
            isDebug = false,
            expectedFingerprint = fakeCertSha256
        )
        assertThat(result).isInstanceOf(ReleaseCertificateVerifier.VerificationResult.Failure::class.java)
        val failure = result as ReleaseCertificateVerifier.VerificationResult.Failure
        assertThat(failure.reason).isEqualTo(ReleaseCertificateVerifier.FailureReason.MULTIPLE_SIGNERS_UNEXPECTED)
    }

    @Test
    fun verifySignatures_multipleSignersArray_rejected() {
        val result = ReleaseCertificateVerifier.verifySignatures(
            signatures = arrayOf(fakeSignature, mismatchedSignature),
            hasMultipleSigners = false,
            isDebug = false,
            expectedFingerprint = fakeCertSha256
        )
        assertThat(result).isInstanceOf(ReleaseCertificateVerifier.VerificationResult.Failure::class.java)
        val failure = result as ReleaseCertificateVerifier.VerificationResult.Failure
        assertThat(failure.reason).isEqualTo(ReleaseCertificateVerifier.FailureReason.MULTIPLE_SIGNERS_UNEXPECTED)
    }

    @Test
    fun verifySignatures_debugBuild_doesNotBlockNormalDevelopment() {
        val resultWithMismatch = ReleaseCertificateVerifier.verifySignatures(
            signatures = arrayOf(mismatchedSignature),
            hasMultipleSigners = false,
            isDebug = true,
            expectedFingerprint = fakeCertSha256
        )
        assertThat(resultWithMismatch).isEqualTo(ReleaseCertificateVerifier.VerificationResult.DebugDevelopmentMode)

        val resultWithNull = ReleaseCertificateVerifier.verifySignatures(
            signatures = null,
            hasMultipleSigners = false,
            isDebug = true,
            expectedFingerprint = fakeCertSha256
        )
        assertThat(resultWithNull).isEqualTo(ReleaseCertificateVerifier.VerificationResult.DebugDevelopmentMode)
    }

    @Test
    fun normalizeFingerprint_variousFormats_normalizesCleanly() {
        val canonical = "8F:AD:5A:DA:8F:69:34:18:CD:01:FA:3B:5D:65:82:C3:9C:26:22:6C:7E:61:2B:F8:9C:7B:2F:11:BA:12:89:94"
        val lowercaseWithSpaces = " 8f:ad:5a:da:8f:69:34:18:cd:01:fa:3b:5d:65:82:c3:9c:26:22:6c:7e:61:2b:f8:9c:7b:2f:11:ba:12:89:94 "
        val withoutColons = "8FAD5ADA8F693418CD01FA3B5D6582C39C26226C7E612BF89C7B2F11BA128994"

        val norm1 = ReleaseCertificateVerifier.normalizeFingerprint(canonical)
        val norm2 = ReleaseCertificateVerifier.normalizeFingerprint(lowercaseWithSpaces)
        val norm3 = ReleaseCertificateVerifier.normalizeFingerprint(withoutColons)

        assertThat(norm1).isEqualTo("8FAD5ADA8F693418CD01FA3B5D6582C39C26226C7E612BF89C7B2F11BA128994")
        assertThat(norm2).isEqualTo("8FAD5ADA8F693418CD01FA3B5D6582C39C26226C7E612BF89C7B2F11BA128994")
        assertThat(norm3).isEqualTo("8FAD5ADA8F693418CD01FA3B5D6582C39C26226C7E612BF89C7B2F11BA128994")
    }

    @Test
    fun computeSha256Digest_knownVector_matchesExpected() {
        val input = "Arclune".toByteArray(Charsets.UTF_8)
        val digest = ReleaseCertificateVerifier.computeSha256Digest(input)
        // SHA-256("Arclune") = 8f026fa8b60b0fccb0a9f7af8aa4a0bd3419de0aae2ab6efde119ac2c4e77290
        assertThat(digest.lowercase(Locale.US)).isEqualTo("8f026fa8b60b0fccb0a9f7af8aa4a0bd3419de0aae2ab6efde119ac2c4e77290")
    }


    @Test
    fun verify_contextIntegration_debugModePasses() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val result = ReleaseCertificateVerifier.verify(context, isDebug = true)
        assertThat(result).isEqualTo(ReleaseCertificateVerifier.VerificationResult.DebugDevelopmentMode)
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.P])
    fun verify_contextIntegration_releaseModeFailsOnUnsignedEnvironment() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // In Robolectric default environment without release cert, release mode must fail closed
        val result = ReleaseCertificateVerifier.verify(context, isDebug = false)
        assertThat(result).isInstanceOf(ReleaseCertificateVerifier.VerificationResult.Failure::class.java)
    }
}
