package com.lingguang.toolkit

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.lingguang.toolkit.core.compat.DeviceCompat

/**
 * All-files access (v1.2.0, P0): the app used to live entirely inside
 * its private files dir. MANAGE_EXTERNAL_STORAGE unlocks the
 * user-chosen output folder (default Downloads/灵光打包）, importing a
 * local bundle/ZIP from anywhere, and the outputs file view.
 *
 * Flow: Android 11+ (API 30+) has no runtime permission dialog for
 * this — the user is sent to the Settings page
 * (ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION) and the grant is
 * re-checked in onResume (there is no result contract for the intent).
 * Below 11 the classic READ/WRITE_EXTERNAL_STORAGE runtime permissions
 * are requested instead. The decision table lives in core
 * (DeviceCompat.AllFilesAccess) and is unit-tested; this is the
 * Android-side half.
 *
 * Play policy note (see README): MANAGE_EXTERNAL_STORAGE needs a Play
 * declaration if the app is ever published on Play; this app is
 * sideloaded, so no declaration is filed.
 */
object AllFilesAccess {
    const val REQUEST_LEGACY_STORAGE = 9001

    fun isGranted(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    /** Open the right grant flow for this Android version. The
     * Settings action + "package:<pkg>" deep link come from the core
     * decision table ([DeviceCompat.AllFilesAccess.grantAction] /
     * [DeviceCompat.AllFilesAccess.grantDataUri]) so the intent
     * construction is unit-tested; this is the Android-side half. */
    fun request(activity: Activity) {
        val action = DeviceCompat.AllFilesAccess.grantAction(Build.VERSION.SDK_INT)
        if (action != null) {
            val intent = Intent(action)
            intent.data = Uri.parse(DeviceCompat.AllFilesAccess.grantDataUri(activity.packageName))
            activity.startActivity(intent)
        } else {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ),
                REQUEST_LEGACY_STORAGE,
            )
        }
    }
}
