package com.example.cooldown.apps

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.content.pm.PackageManager
import android.os.Build
import java.io.ByteArrayOutputStream

data class InstalledApp(
    val packageName: String,
    val label: String,
    val iconPng: ByteArray,
)

class InstalledApps(context: Context) {
    private val packageManager = context.packageManager

    fun list(): List<InstalledApp> {
        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(
                launcherIntent,
                PackageManager.ResolveInfoFlags.of(0),
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(launcherIntent, 0)
        }
        return activities
            .map { resolveInfo ->
                val drawable = resolveInfo.loadIcon(packageManager)
                InstalledApp(
                    packageName = resolveInfo.activityInfo.packageName,
                    label = resolveInfo.loadLabel(packageManager).toString(),
                    iconPng = drawable.toPng(),
                )
            }
            .distinctBy(InstalledApp::packageName)
            .sortedBy(InstalledApp::label)
    }

    private fun Drawable.toPng(): ByteArray {
        val bitmap = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val iconWidth = intrinsicWidth
        val iconHeight = intrinsicHeight
        val width: Int
        val height: Int
        if (iconWidth <= 0 || iconHeight <= 0) {
            width = ICON_SIZE_PX
            height = ICON_SIZE_PX
        } else {
            val aspectRatio = iconWidth.toFloat() / iconHeight
            if (aspectRatio > 1f) {
                width = ICON_SIZE_PX
                height = (ICON_SIZE_PX / aspectRatio).toInt().coerceAtLeast(1)
            } else {
                width = (ICON_SIZE_PX * aspectRatio).toInt().coerceAtLeast(1)
                height = ICON_SIZE_PX
            }
        }
        val left = (ICON_SIZE_PX - width) / 2
        val top = (ICON_SIZE_PX - height) / 2
        setBounds(left, top, left + width, top + height)
        draw(canvas)
        return ByteArrayOutputStream().use { output ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) {
                bitmap.recycle()
                throw IllegalStateException("Could not encode app icon.")
            }
            bitmap.recycle()
            output.toByteArray()
        }
    }

    private companion object {
        const val ICON_SIZE_PX = 96
    }
}
