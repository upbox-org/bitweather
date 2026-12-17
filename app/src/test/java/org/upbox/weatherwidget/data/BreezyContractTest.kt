// SPDX-License-Identifier: GPL-3.0-or-later

package org.upbox.weatherwidget.data

import org.junit.Assert.assertEquals
import org.junit.Test

class BreezyContractTest {

    @Test
    fun `standard and freenet share package authority and permission`() {
        val standard = BreezyContract.VARIANTS.first { it.packageName == "org.breezyweather" }
        assertEquals("org.breezyweather.provider.weather", standard.authority)
        assertEquals("org.breezyweather.READ_PROVIDER", standard.readPermission)
        assertEquals(
            "content://org.breezyweather.provider.weather/version",
            standard.contentUri(BreezyContract.PATH_VERSION),
        )
        assertEquals(
            "content://org.breezyweather.provider.weather/locations",
            standard.contentUri(BreezyContract.PATH_LOCATIONS),
        )
        assertEquals(
            "content://org.breezyweather.provider.weather/weather",
            standard.contentUri(BreezyContract.PATH_WEATHER),
        )
    }

    @Test
    fun `debug package has debug authority and permission`() {
        val debug = BreezyContract.VARIANTS.first { it.packageName == "org.breezyweather.debug" }
        assertEquals("org.breezyweather.debug.provider.weather", debug.authority)
        assertEquals("org.breezyweather.debug.READ_PROVIDER", debug.readPermission)
    }

    @Test
    fun `contract lists both supported packages`() {
        assertEquals(
            setOf("org.breezyweather", "org.breezyweather.debug"),
            BreezyContract.VARIANTS.map { it.packageName }.toSet(),
        )
        assertEquals(12, BreezyContract.WEATHER_CODES.size)
        assertEquals(0, BreezyContract.SUPPORTED_MAJOR_VERSION)
    }

    @Test
    fun `location cursor column names match the provider schema`() {
        assertEquals(
            listOf(
                "custom_name",
                "city",
                "district",
                "admin4",
                "admin3",
                "admin2",
                "admin1",
                "country",
            ),
            listOf(
                BreezyContract.COLUMN_CUSTOM_NAME,
                BreezyContract.COLUMN_CITY,
                BreezyContract.COLUMN_DISTRICT,
                BreezyContract.COLUMN_ADMIN4,
                BreezyContract.COLUMN_ADMIN3,
                BreezyContract.COLUMN_ADMIN2,
                BreezyContract.COLUMN_ADMIN1,
                BreezyContract.COLUMN_COUNTRY,
            ),
        )
    }
}
