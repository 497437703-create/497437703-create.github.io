package com.aihuiji.meeting.integration

import android.content.Context
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.util.Log
import com.aihuiji.meeting.BuildConfig
import java.security.MessageDigest

/**
 * Authorizes Binder callers for [ZhiqingConfigService].
 * Only [ZhiqingProtocol.CALLER_PACKAGE] with a release-cert SHA-256 on the
 * build-type whitelist may call. Test vs prod fingerprints are separate BuildConfig fields.
 */
object ZhiqingCallerAuth {
    private const val TAG = "ZhiqingCallerAuth"

    fun requireAuthorized(context: Context) {
        if (!isAuthorized(context)) {
            throw SecurityException("Unauthorized caller")
        }
    }

    fun isAuthorized(context: Context): Boolean {
        val uid = Binder.getCallingUid()
        if (uid == android.os.Process.myUid()) {
            // Same-app self-bind (instrumentation / local status) is allowed.
            return true
        }
        val pm = context.packageManager
        val packages = pm.getPackagesForUid(uid)?.toList().orEmpty()
        if (packages.isEmpty()) {
            Log.w(TAG, "deny: empty packages for uid")
            return false
        }
        if (packages.any { it != ZhiqingProtocol.CALLER_PACKAGE }) {
            Log.w(TAG, "deny: uid has unexpected package")
            return false
        }
        if (!packages.contains(ZhiqingProtocol.CALLER_PACKAGE)) {
            Log.w(TAG, "deny: caller package mismatch")
            return false
        }
        val allowed = allowedFingerprints()
        if (allowed.isEmpty() || allowed.any { it.startsWith("PLACEHOLDER") }) {
            // Whitelist not filled at 联调 yet — reject rather than open the door.
            Log.w(TAG, "deny: cert whitelist empty or placeholder")
            return false
        }
        val actual = signingCertSha256(pm, ZhiqingProtocol.CALLER_PACKAGE)
        if (actual.isEmpty()) {
            Log.w(TAG, "deny: cannot read caller certs")
            return false
        }
        val ok = actual.any { it in allowed }
        if (!ok) Log.w(TAG, "deny: cert fingerprint not on whitelist")
        return ok
    }

    /** SHA-256 fingerprints (lowercase hex, no colons) for the active build type. */
    fun allowedFingerprints(): Set<String> {
        val raw = if (BuildConfig.DEBUG) {
            BuildConfig.ZHIQING_CERT_SHA256_TEST
        } else {
            BuildConfig.ZHIQING_CERT_SHA256_PROD
        }
        return raw.split(',', ';', ' ', '\n', '\t')
            .map { normalizeFingerprint(it) }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun normalizeFingerprint(raw: String): String =
        raw.trim().lowercase().replace(":", "").replace(" ", "")

    @Suppress("DEPRECATION")
    fun signingCertSha256(pm: PackageManager, packageName: String): Set<String> = runCatching {
        val info = if (Build.VERSION.SDK_INT >= 28) {
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
        }
        val signatures = if (Build.VERSION.SDK_INT >= 28) {
            val signing = info.signingInfo ?: return emptySet()
            if (signing.hasMultipleSigners()) {
                signing.apkContentsSigners
            } else {
                signing.signingCertificateHistory ?: signing.apkContentsSigners
            }
        } else {
            info.signatures
        }
        signatures.orEmpty().mapNotNull { sig ->
            val digest = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
            digest.joinToString("") { "%02x".format(it) }
        }.toSet()
    }.getOrDefault(emptySet())
}
