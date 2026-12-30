// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget

import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.content.pm.ProviderInfo
import android.content.pm.ServiceInfo
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Security contract of the merged manifest as the Android package manager
 * sees it (including entries merged from libraries).
 *
 * When this test fails on something new, look at app/src/main/AndroidManifest.xml
 * and the merged manifest in
 * app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml
 * (or the dependency that contributes the entry). Add it deliberately with its
 * reason below, never lower the check casually.
 */
@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ManifestSecurityTest {

    private val context get() = RuntimeEnvironment.getApplication()
    private val packageManager: PackageManager get() = context.packageManager
    private val packageName: String get() = context.packageName

    private fun packageInfo(): PackageInfo =
        packageManager.getPackageInfo(
            packageName,
            PackageManager.GET_PERMISSIONS or
                PackageManager.GET_ACTIVITIES or
                PackageManager.GET_RECEIVERS or
                PackageManager.GET_SERVICES or
                PackageManager.GET_PROVIDERS,
        )

    // SCHEDULE_EXACT_ALARM is declared with maxSdkVersion="32", so the package
    // manager reports it on Android 12 and 12L but omits it on Android 13+.
    private val scheduleExactAlarm = "android.permission.SCHEDULE_EXACT_ALARM"

    private fun expectedPermissions(sdkInt: Int): Map<String, String> = linkedMapOf<String, String>().apply {
        // Open-Meteo weather and city search use HTTPS only.
        put("android.permission.INTERNET", "HTTPS requests to Open-Meteo weather and geocoding")
        // BootReceiver schedules the periodic refresh and refreshes once after boot or an app update.
        put("android.permission.RECEIVE_BOOT_COMPLETED", "refresh after reboot and app update")
        // Clock tap opens the system alarm clock through AlarmClock.ACTION_SHOW_ALARMS.
        put("com.android.alarm.permission.SET_ALARM", "clock tap opens the alarm clock")
        if (sdkInt <= Build.VERSION_CODES.S_V2) {
            // Widget clock exact-minute alarms on Android 12 and 12L (maxSdkVersion 32).
            put(scheduleExactAlarm, "widget clock on Android 12 and 12L")
        }
        // Widget clock exact-minute alarms on Android 13 and later.
        put("android.permission.USE_EXACT_ALARM", "widget clock on Android 13 and later")
        // Optional read-only Breezy Weather data-sharing integration.
        put("org.breezyweather.READ_PROVIDER", "optional Breezy Weather data sharing")
        put("org.breezyweather.debug.READ_PROVIDER", "optional Breezy Weather debug data sharing")
        // Merged from AndroidX WorkManager for Worker execution.
        put("android.permission.WAKE_LOCK", "WorkManager refresh jobs")
        put("android.permission.ACCESS_NETWORK_STATE", "WorkManager network constraint")
        // Merged from AndroidX Core for dynamic receivers on Android 13+.
        put(
            "org.upbox.weatherwidget.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
            "AndroidX Core dynamic receiver protection",
        )
    }

    private data class Exported(
        val permission: String?,
        val reason: String,
    )

    private val expectedExported: Map<String, Exported> = linkedMapOf(
        // Release components. Each is exported only for its declared Android
        // contract or a protected system broadcast; none exposes user data.
        "activity:org.upbox.weatherwidget.MainActivity" to Exported(
            null,
            "launcher activity (MAIN/LAUNCHER intent filter)",
        ),
        "activity:org.upbox.weatherwidget.WidgetConfigActivity" to Exported(
            null,
            "widget configure trampoline for APPWIDGET_CONFIGURE; returns the widget id only",
        ),
        "receiver:org.upbox.weatherwidget.data.BootReceiver" to Exported(
            null,
            "receives protected BOOT_COMPLETED and MY_PACKAGE_REPLACED and schedules a refresh",
        ),
        "receiver:org.upbox.weatherwidget.data.BreezyUpdateReceiver" to Exported(
            null,
            "receives Breezy Weather update notifications and schedules a refresh",
        ),
        "provider:org.upbox.weatherwidget.data.WeatherDataProvider" to Exported(
            "org.upbox.weatherwidget.permission.READ_WEATHER",
            "read-only contract v1 provider, guarded by dangerous READ_WEATHER",
        ),
        // AndroidX WorkManager merged components.
        "service:androidx.work.impl.background.systemjob.SystemJobService" to Exported(
            "android.permission.BIND_JOB_SERVICE",
            "WorkManager JobScheduler service",
        ),
        "receiver:androidx.work.impl.diagnostics.DiagnosticsReceiver" to Exported(
            "android.permission.DUMP",
            "WorkManager diagnostics receiver",
        ),
        // AndroidX Profile Installer merged component.
        "receiver:androidx.profileinstaller.ProfileInstallReceiver" to Exported(
            "android.permission.DUMP",
            "Profile Installer receiver",
        ),
    )

    // Debug-only entries; release builds do not export these.
    private val debugOnlyExported: Map<String, Exported> = linkedMapOf(
        "activity:org.upbox.weatherwidget.ConfigActivity" to Exported(
            null,
            "DEBUG ONLY: Maestro resume helper starts ConfigActivity directly; release keeps it non-exported",
        ),
        "receiver:org.upbox.weatherwidget.debug.FixtureReceiver" to Exported(
            null,
            "DEBUG ONLY: deterministic Maestro UI test fixture; not in release builds",
        ),
    )

    private fun isDebuggable(): Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    private fun exportedComponents(info: PackageInfo): Map<String, String?> {
        val result = linkedMapOf<String, String?>()
        info.activities?.filter { it.exported }.orEmpty().forEach { activity: ActivityInfo ->
            result["activity:${activity.name}"] = activity.permission
        }
        info.receivers?.filter { it.exported }.orEmpty().forEach { receiver: ActivityInfo ->
            result["receiver:${receiver.name}"] = receiver.permission
        }
        info.services?.filter { it.exported }.orEmpty().forEach { service: ServiceInfo ->
            result["service:${service.name}"] = service.permission
        }
        info.providers?.filter { it.exported }.orEmpty().forEach { provider: ProviderInfo ->
            result["provider:${provider.name}"] = provider.readPermission
        }
        return result
    }

    @Test
    fun `backup and unencrypted traffic are off`() {
        val app = context.applicationInfo
        if ((app.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0) {
            fail(
                "Android backup is enabled (FLAG_ALLOW_BACKUP is set). " +
                    "Look at android:allowBackup in app/src/main/AndroidManifest.xml; it must be false.",
            )
        }
        if ((app.flags and ApplicationInfo.FLAG_USES_CLEARTEXT_TRAFFIC) != 0) {
            fail(
                "Unencrypted HTTP traffic is allowed (FLAG_USES_CLEARTEXT_TRAFFIC is set). " +
                    "Look at android:usesCleartextTraffic in app/src/main/AndroidManifest.xml; it must be false.",
            )
        }
    }

    private fun assertRequestedPermissions(expected: Map<String, String>) {
        val info = packageInfo()
        val actual = info.requestedPermissions?.toSet().orEmpty()
        val unexpected = (actual - expected.keys).sorted()
        val missing = (expected.keys - actual).sorted()
        if (unexpected.isNotEmpty() || missing.isNotEmpty()) {
            fail(
                buildString {
                    append("Requested permissions changed. ")
                    if (unexpected.isNotEmpty()) {
                        append("New permission(s): ${unexpected.joinToString()} (add each with a reason here). ")
                    }
                    if (missing.isNotEmpty()) {
                        append("Missing expected permission(s): ${missing.joinToString()} (remove from the list if intended). ")
                    }
                    append(
                        "Look in app/src/main/AndroidManifest.xml and the merged manifest " +
                            "(app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml).",
                    )
                },
            )
        }
        assertEquals(expected.keys, actual)
    }

    @Test
    fun `requested permissions are exactly the reviewed list`() {
        assertRequestedPermissions(expectedPermissions(Build.VERSION.SDK_INT))
    }

    @Test
    @Config(sdk = [32])
    fun `schedule exact alarm is requested on Android 12L`() {
        val info = packageInfo()
        assertTrue(
            "SCHEDULE_EXACT_ALARM is missing on SDK 32. Look at " +
                "app/src/main/AndroidManifest.xml uses-permission android.permission.SCHEDULE_EXACT_ALARM " +
                "with android:maxSdkVersion=\"32\".",
            info.requestedPermissions?.contains(scheduleExactAlarm) == true,
        )
        assertRequestedPermissions(expectedPermissions(32))
    }

    @Test
    @Config(sdk = [33])
    fun `schedule exact alarm is not requested on Android 13 and later`() {
        val info = packageInfo()
        assertFalse(
            "SCHEDULE_EXACT_ALARM is still requested on SDK 33; its uses-permission in " +
                "app/src/main/AndroidManifest.xml must keep android:maxSdkVersion=\"32\".",
            info.requestedPermissions?.contains(scheduleExactAlarm) == true,
        )
        assertRequestedPermissions(expectedPermissions(33))
    }

    @Test
    fun `read weather permission is dangerous and provider is read-only and protected`() {
        val permission = try {
            packageManager.getPermissionInfo("org.upbox.weatherwidget.permission.READ_WEATHER", 0)
        } catch (error: PackageManager.NameNotFoundException) {
            fail(
                "Permission org.upbox.weatherwidget.permission.READ_WEATHER is missing. " +
                    "Look at the <permission> declaration in app/src/main/AndroidManifest.xml. $error",
            )
            return
        }
        assertEquals(
            "READ_WEATHER must stay protectionLevel dangerous",
            PermissionInfo.PROTECTION_DANGEROUS,
            permission.protectionLevel,
        )

        val provider = packageInfo().providers?.firstOrNull {
            it.authority == "org.upbox.weatherwidget.data"
        } ?: run {
            fail(
                "Provider org.upbox.weatherwidget.data is missing. " +
                    "Look at the <provider> entry in app/src/main/AndroidManifest.xml.",
            )
            return
        }
        assertTrue(
            "WeatherDataProvider must stay exported for contract v1 clients",
            provider.exported,
        )
        assertEquals(
            "WeatherDataProvider needs readPermission READ_WEATHER",
            "org.upbox.weatherwidget.permission.READ_WEATHER",
            provider.readPermission,
        )
        assertFalse(
            "WeatherDataProvider must not grant URI permissions",
            provider.grantUriPermissions,
        )
        assertNull("WeatherDataProvider must not expose write access", provider.writePermission)
    }

    @Test
    fun `exported components are exactly the reviewed list with reasons or permissions`() {
        val actual = exportedComponents(packageInfo())
        val expected = linkedMapOf<String, String?>().apply {
            expectedExported.forEach { (name, entry) -> put(name, entry.permission) }
            if (isDebuggable()) {
                debugOnlyExported.forEach { (name, entry) -> put(name, entry.permission) }
            }
        }
        val unexpected = (actual.keys - expected.keys).sorted()
        val missing = (expected.keys - actual.keys).sorted()
        val wrongPermission = expected.keys.intersect(actual.keys).filter { actual[it] != expected[it] }
        if (unexpected.isNotEmpty() || missing.isNotEmpty() || wrongPermission.isNotEmpty()) {
            fail(
                buildString {
                    append("Exported components changed. ")
                    if (unexpected.isNotEmpty()) {
                        append("New exported component(s): ${unexpected.joinToString()} ")
                    }
                    if (missing.isNotEmpty()) {
                        append("No longer exported/missing: ${missing.joinToString()} ")
                    }
                    if (wrongPermission.isNotEmpty()) {
                        append(
                            "Protection changed: " +
                                wrongPermission.joinToString { name ->
                                    "$name is ${actual[name] ?: "unprotected"}, expected ${expected[name] ?: "unprotected"}"
                                } + " ",
                        )
                    }
                    append(
                        "Look in app/src/main/AndroidManifest.xml and the merged manifest " +
                            "(app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml); " +
                            "add each new exported entry with a protection permission or reason in ManifestSecurityTest.",
                    )
                },
            )
        }
        assertEquals(expected, actual)
    }
}
