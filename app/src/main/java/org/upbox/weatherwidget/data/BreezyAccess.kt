// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import android.content.Context
import android.content.pm.PackageManager

data class BreezyAccessStatus(
    val variant: BreezyVariant,
    val installed: Boolean,
    val permissionGranted: Boolean,
)

object BreezyAccess {

    fun status(context: Context): List<BreezyAccessStatus> {
        return BreezyContract.VARIANTS.map { variant ->
            val installed = isInstalled(context, variant.packageName)
            val granted = installed &&
                context.checkSelfPermission(variant.readPermission) ==
                PackageManager.PERMISSION_GRANTED
            BreezyAccessStatus(variant, installed, granted)
        }
    }

    fun firstInstalled(context: Context): BreezyVariant? {
        return BreezyContract.VARIANTS.firstOrNull {
            isInstalled(context, it.packageName)
        }
    }

    private fun isInstalled(context: Context, packageName: String): Boolean {
        return try {
            val info = context.packageManager.getPackageInfo(packageName, 0)
            info.applicationInfo?.enabled == true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
