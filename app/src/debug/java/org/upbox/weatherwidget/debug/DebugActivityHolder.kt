// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.debug

import android.app.Activity
import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import org.upbox.weatherwidget.ConfigActivity
import java.lang.ref.WeakReference

/**
 * Debug-only holder of the settings activity currently in front.
 *
 * Registered by [DebugActivityHolderProvider] from the debug manifest so the
 * release source set and release manifest contain neither the provider nor
 * this holder. The weak reference avoids leaking the activity.
 */
object DebugActivityHolder {
    private var resumed: WeakReference<ConfigActivity>? = null
    private var registeredApplication: Application? = null

    fun register(application: Application) {
        synchronized(this) {
            if (registeredApplication === application) return
            registeredApplication = application
            resumed = null
        }
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityResumed(activity: Activity) {
                    if (activity is ConfigActivity) {
                        resumed = WeakReference(activity)
                        DebugScrollProbe.onResumed(activity)
                    }
                }

                override fun onActivityPaused(activity: Activity) {
                    if (resumed?.get() === activity) {
                        resumed = null
                    }
                }

                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            },
        )
    }

    fun resumedConfigActivity(): ConfigActivity? {
        val activity = resumed?.get() ?: return null
        if (activity.isFinishing || activity.isDestroyed) return null
        return activity
    }
}

/** Debug-only manifest entry that installs the activity lifecycle callbacks. */
class DebugActivityHolderProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        val app = context?.applicationContext as? Application ?: return false
        DebugActivityHolder.register(app)
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0
}
