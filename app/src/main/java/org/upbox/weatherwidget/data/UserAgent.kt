// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.upbox.weatherwidget.BuildConfig

/** Shared HTTP User-Agent: app name and version only, no device or place data. */
val USER_AGENT: String = "bitweather/${BuildConfig.VERSION_NAME} (Android)"
