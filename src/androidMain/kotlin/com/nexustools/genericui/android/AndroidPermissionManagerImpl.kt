package com.nexustools.genericui.android

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nexustools.genericui.enums.system.PermissionStatus
import com.nexustools.genericui.exception.NativeUninitializedException
import com.nexustools.genericui.nativeimpl.system.PermissionManagerNativeImpl
import com.nexustools.genericui.permission.PermissionId

/**
 * Android `ContextCompat.checkSelfPermission` + [AndroidActivityRegistry]
 * `RequestMultiplePermissions` / `ActivityCompat.requestPermissions` implementation of
 * [PermissionManagerNativeImpl].
 */
class AndroidPermissionManagerImpl(
    private val context: Context? = AndroidPreferenceStoreImpl.applicationContext ?: AndroidViewHandle.activeContext
) : PermissionManagerNativeImpl {

    private val requestedPermissions = mutableSetOf<PermissionId>()
    private val cachedStatuses = mutableMapOf<PermissionId, PermissionStatus>()

    private fun activeContext(): Context? =
        context ?: AndroidActivityRegistry.resolveActiveActivity()
            ?: AndroidPreferenceStoreImpl.applicationContext
            ?: AndroidViewHandle.activeContext

    override fun checkPermission(permission: PermissionId): PermissionStatus {
        val canonicalId = canonicalPermissionKey(permission)
        if (canonicalId == PermissionId.SYSTEM_TRAY.id) {
            return PermissionStatus.NOT_APPLICABLE
        }
        val manifestPermissions = mapToManifestPermissions(permission)
        if (canonicalId != "notifications" &&
            canonicalId != PermissionId.STORAGE_WRITE.id &&
            manifestPermissions.isEmpty()
        ) {
            return PermissionStatus.NOT_APPLICABLE
        }

        val ctx = activeContext()
            ?: throw NativeUninitializedException("AndroidPermissionManagerImpl", "checkPermission")

        if (canonicalId == "notifications" && Build.VERSION.SDK_INT < 33) {
            val enabled = try {
                NotificationManagerCompat.from(ctx).areNotificationsEnabled()
            } catch (_: SecurityException) {
                return PermissionStatus.DENIED
            }
            return if (enabled) PermissionStatus.GRANTED else PermissionStatus.DENIED
        }

        if (manifestPermissions.isEmpty()) {
            return PermissionStatus.GRANTED
        }

        val allGranted = manifestPermissions.all { perm ->
            try {
                ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED
            } catch (_: SecurityException) {
                return PermissionStatus.DENIED
            }
        }
        if (allGranted) {
            cachedStatuses[permission] = PermissionStatus.GRANTED
            return PermissionStatus.GRANTED
        }

        val activity = AndroidActivityRegistry.resolveActiveActivity()
        if (activity != null && permission in requestedPermissions) {
            val shouldShowRationale = manifestPermissions.any { perm ->
                try {
                    ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)
                } catch (_: SecurityException) {
                    false
                }
            }
            if (!shouldShowRationale) {
                return PermissionStatus.PERMANENTLY_DENIED
            }
        }
        return PermissionStatus.PROMPT_REQUIRED
    }

    override fun requestPermission(permission: PermissionId, onResult: (PermissionStatus) -> Unit) {
        val canonicalId = canonicalPermissionKey(permission)
        if (canonicalId == PermissionId.SYSTEM_TRAY.id) {
            onResult(PermissionStatus.NOT_APPLICABLE)
            return
        }
        val current = checkPermission(permission)
        if (current == PermissionStatus.GRANTED || current == PermissionStatus.NOT_APPLICABLE) {
            onResult(current)
            return
        }

        val manifestPermissions = mapToManifestPermissions(permission)
        if (manifestPermissions.isEmpty()) {
            val evaluated = checkPermission(permission)
            cachedStatuses[permission] = evaluated
            onResult(evaluated)
            return
        }

        requestedPermissions.add(permission)
        val launched = AndroidActivityRegistry.requestRuntimePermissions(manifestPermissions.toTypedArray()) { results ->
            val allGranted = manifestPermissions.all { perm -> results[perm] == true }
            val finalStatus = if (allGranted) {
                PermissionStatus.GRANTED
            } else {
                val activity = AndroidActivityRegistry.resolveActiveActivity()
                val canAskAgain = activity != null && manifestPermissions.any { perm ->
                    try {
                        ActivityCompat.shouldShowRequestPermissionRationale(activity, perm)
                    } catch (_: SecurityException) {
                        false
                    }
                }
                if (!canAskAgain) PermissionStatus.PERMANENTLY_DENIED else PermissionStatus.DENIED
            }
            cachedStatuses[permission] = finalStatus
            onResult(finalStatus)
        }
        if (!launched) {
            val fallback = checkPermission(permission)
            cachedStatuses[permission] = fallback
            onResult(fallback)
        }
    }

    override fun dispose() {
        requestedPermissions.clear()
        cachedStatuses.clear()
    }

    private fun canonicalPermissionKey(permission: PermissionId): String =
        when (val normalized = permission.id.trim().lowercase()) {
            "read_media_storage" -> PermissionId.STORAGE_READ.id
            "write_media_storage" -> PermissionId.STORAGE_WRITE.id
            else -> normalized
        }

    private fun mapToManifestPermissions(permission: PermissionId): List<String> {
        val raw = permission.id.trim()
        if (raw.startsWith("android.permission.")) {
            return listOf(raw)
        }
        return when (canonicalPermissionKey(permission)) {
            "notifications" -> if (Build.VERSION.SDK_INT >= 33) {
                listOf("android.permission.POST_NOTIFICATIONS")
            } else {
                emptyList()
            }
            PermissionId.SYSTEM_TRAY.id -> emptyList()
            "camera" -> listOf(Manifest.permission.CAMERA)
            "microphone" -> listOf(Manifest.permission.RECORD_AUDIO)
            PermissionId.STORAGE_READ.id -> if (Build.VERSION.SDK_INT >= 33) {
                listOf(
                    "android.permission.READ_MEDIA_IMAGES",
                    "android.permission.READ_MEDIA_VIDEO",
                    "android.permission.READ_MEDIA_AUDIO"
                )
            } else {
                listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            PermissionId.STORAGE_WRITE.id -> if (Build.VERSION.SDK_INT >= 29) {
                emptyList()
            } else {
                listOf(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
            "location" -> listOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
            else -> emptyList()
        }
    }
}
