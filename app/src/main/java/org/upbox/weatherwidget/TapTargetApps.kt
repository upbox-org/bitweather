// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import java.util.Locale

/** One installed launchable app offered as a widget tap target. */
data class LaunchableApp(
    val component: ComponentName,
    val label: String,
) {
    val flattened: String get() = component.flattenToString()
}

/**
 * Finds installed launcher apps through the manifest <queries> MAIN/LAUNCHER
 * entry (never QUERY_ALL_PACKAGES) and resolves user-chosen tap targets.
 */
object TapTargetApps {

    fun launchableApps(context: Context): List<LaunchableApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
        return resolved.mapNotNull { info ->
            val activity = info.activityInfo ?: return@mapNotNull null
            if (!activity.enabled) return@mapNotNull null
            val component = ComponentName(activity.packageName, activity.name)
            val label = runCatching { info.loadLabel(pm)?.toString() }.getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: activity.packageName
            LaunchableApp(component, label)
        }.distinctBy { it.flattened }
            .sortedWith(
                compareBy<LaunchableApp> { it.label.lowercase(Locale.ROOT) }
                    .thenBy { it.flattened },
            )
    }

    /** Explicit launcher intent for [component]. */
    fun launchIntent(component: ComponentName): Intent =
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

    /**
     * Returns the stored component only if it still resolves to an installed
     * activity. An uninstalled or malformed selection returns null so callers
     * fall back to the system default target.
     */
    fun resolveInstalled(context: Context, storedComponent: String?): ComponentName? {
        val component = storedComponent
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let(ComponentName::unflattenFromString)
            ?: return null
        val pm = context.packageManager
        val activityInfo = runCatching { pm.getActivityInfo(component, 0) }.getOrNull() ?: return null
        if (!activityInfo.enabled) return null
        val systemIntent = launchIntent(component)
        return if (systemIntent.resolveActivity(pm) != null) component else null
    }
}
