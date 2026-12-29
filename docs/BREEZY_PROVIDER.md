# Breezy Weather data-sharing ContentProvider contract

This document records the contract that bitweather's own Breezy client is
written against. The Breezy sources were cloned read-only outside this project
(`~/tools/src/breezy-weather` and
`~/tools/src/breezy-weather-data-sharing-lib`); no Breezy code was copied into
bitweather.

## Sources read

| Repository | Commit read | Notes |
|---|---|---|
| `github.com/breezy-weather/breezy-weather` | `cf26da4c6b396a6afda796552e999686a59d99cd` (2026-12-12, Breezy Weather 6.2.3) | Provider implementation, manifest, flavor config, weather-code enum, settings UI |
| `github.com/breezy-weather/breezy-weather-data-sharing-lib` | `628de1cfd5395e4501da3470e95b1d3fe59ee907` (2026-09-04) | Contract constants, cursor/JSON schema, usage notes; pinned by Breezy in `gradle/libs.versions.toml` line 9 |

### Files and lines consulted

Breezy Weather (`breezy-weather@cf26da4c6b396a6afda796552e999686a59d99cd`):

- `app/src/main/AndroidManifest.xml`
  - lines 40–46: custom permission `${applicationId}.READ_PROVIDER`
    (`protectionLevel="dangerous"`), label/description strings
  - lines 58–75: Breezy's own `<queries>`
  - lines 541–546: exported `WeatherContentProvider` with authority
    `${applicationId}.provider.weather` and
    `android:readPermission="${applicationId}.READ_PROVIDER"`
- `app/src/main/kotlin/org/breezyweather/background/provider/WeatherContentProvider.kt`
  - line 117: `WeatherContentProvider`
  - lines 174–211: `query()`, URI matching and `isAllowedPackage()`; a
    disallowed caller receives a `null` cursor
  - lines 216–221: `queryVersion()` returns one row with `major`, `minor`
  - lines 224–282: `queryLocations(limit)`
  - lines 285–388: `queryWeather(...)`, selection parsing, query parameters,
    and GZIP-compressed JSON in the `weather` column
  - lines 1012–1019: authority and URI matcher
- `app/src/main/kotlin/org/breezyweather/common/extensions/DataSharingExtensions.kt`
  - line 39: `gzipCompress()` (UTF-8 GZIP)
- `domain/src/main/kotlin/breezyweather/domain/weather/reference/WeatherCode.kt`
  - lines 19–34: all Breezy `weatherCode` ids
- `domain/src/main/kotlin/breezyweather/domain/location/model/Location.kt`
  - lines 70–78, 360: `formattedId` format and `CURRENT_POSITION`
- `app/build.gradle.kts`
  - lines 26, 55, 342–366: `applicationId = "org.breezyweather"`, debug
    `applicationIdSuffix = ".debug"`, flavors `basic`/`freenet`
- `app/src/main/res/values/strings.xml`
  - lines 838, 857, 935–936: "External modules", "Data sharing",
    "Read Breezy Weather data" permission label/description
- `app/src/main/kotlin/org/breezyweather/ui/settings/compose/ModulesSettingsScreen.kt`
  - lines 376–409: Data sharing screen (broadcast sources)
- `app/src/main/kotlin/org/breezyweather/background/weather/WeatherUpdateJob.kt`
  - line 185: broadcast/data-sharing packages increase background refresh to
    up to 5 locations
- `app/src/main/kotlin/org/breezyweather/sources/breezyupdatenotifier/BreezyUpdateNotifierService.kt`
  - action `${applicationId}.ACTION_UPDATE_NOTIFIER` and extras
    `UpdatedLocationIds`, `AllLocationIds`

Data-sharing library (`breezy-weather-data-sharing-lib@628de1cfd5395e4501da3470e95b1d3fe59ee907`):

- `README.md` lines 24–36, 56–86: permission, URI usage, selection, query
  parameters
- `lib/src/main/java/org/breezyweather/datasharing/provider/ProviderUri.kt`:
  paths `version`, `locations`, `weather`
- `lib/src/main/java/org/breezyweather/datasharing/provider/ProviderVersion.kt`:
  version `major = 0`, `minor = 2`
- `lib/src/main/java/org/breezyweather/datasharing/provider/ProviderLocation.kt`:
  cursor column names
- `lib/src/main/java/org/breezyweather/datasharing/json/*.kt`: JSON schema
  (`BreezyWeather`, `BreezyCurrent`, `BreezyDaily`, `BreezyHalfDay`,
  `BreezyHourly`, `BreezyTemperature`, `BreezyUnit`, ...)
- `lib/src/main/java/org/breezyweather/datasharing/BreezyLocation.kt`:
  cursor reading, GZIP decompression, JSON decoding
- `app/src/main/java/org/breezyweather/datasharing/sample/BreezyContentProvider.kt`:
  `SUPPORTED_PACKAGES` and URI construction
- `app/src/main/AndroidManifest.xml` lines 4–5: both read permissions
- `README.md` line 33: users must manually allow the permission

## Package variants and authority names

`app/build.gradle.kts` sets `applicationId = "org.breezyweather"` for all
flavors. The `basic` (standard) and `freenet` flavors do **not** change the
application ID; `freenet` only adds `versionNameSuffix = "_freenet"` and swaps
network source classes. The debug build type adds `applicationIdSuffix = ".debug"`.

| Variant | Package name | Authority | Read permission |
|---|---|---|---|
| Standard (`basic`) release/debug flavors | `org.breezyweather` | `org.breezyweather.provider.weather` | `org.breezyweather.READ_PROVIDER` |
| Freenet release/debug flavors | `org.breezyweather` (same as standard) | `org.breezyweather.provider.weather` | `org.breezyweather.READ_PROVIDER` |
| Debug build type (of either flavor) | `org.breezyweather.debug` | `org.breezyweather.debug.provider.weather` | `org.breezyweather.debug.READ_PROVIDER` |

The data-sharing library's sample client lists exactly
`org.breezyweather` and `org.breezyweather.debug` as supported packages.

bitweather's manifest declares both read permissions and `<queries>` entries for
both package names.

## Provider contract

- **Read permission:** `${applicationId}.READ_PROVIDER`, declared by Breezy
  with `protectionLevel="dangerous"`. It is enforced with
  `android:readPermission` on the provider.
- **Authority:** `${applicationId}.provider.weather`.
- **Read-only:** `insert`, `update` and `delete` are no-ops; `getType` is null.
- **Version URI:** `content://<authority>/version`
  - returns a single row with columns `major` (int) and `minor` (int)
  - current contract version is `0.2`; bitweather requires major `0`
- **Locations URI:** `content://<authority>/locations`
  - optional query parameter `limit=N` (`N > 0`)
  - returns rows with columns:
    `id`, `latitude`, `longitude`, `is_current_position`,
    `timezone`, `custom_name`, `country`, `country_code`,
    `admin1`, `admin1_code`, `admin2`, `admin2_code`,
    `admin3`, `admin3_code`, `admin4`, `admin4_code`,
    `city`, `district`, `weather`
  - `weather` is always null for this URI
  - bitweather reads `id`, `latitude`, `longitude`, `is_current_position`,
    `timezone` and all name columns when present: `custom_name`, `city`,
    `district`, `admin4`, `admin3`, `admin2`, `admin1`, `country`
  - a `timezone` name the phone does not know (old time zone data) counts as the
    phone's own time zone
- **Weather URI:** `content://<authority>/weather`
  - uses the `query()` **selection** argument, not a path segment:
    `id=<LOCATION_ID>` where `<LOCATION_ID>` is the `id` column returned by the
    locations URI (for example `52.520000&13.410000&openmeteo` or
    `CURRENT_POSITION`)
  - query parameters:
    - `withDaily`, `withHourly`, `withMinutely`, `withAlerts`, `withNormals`
      (`false` to omit; default `true`)
    - `temperatureUnit`: `c`, `f`, `k`
    - `precipitationUnit`: `mm`, `cm`, `in`, `lpsqm`
    - `speedUnit`: `mps`, `kph`, `kn`, `mph`, `ftps`, `bf`
    - `distanceUnit`: `m`, `km`, `mi`, `nmi`, `ft`
    - `pressureUnit`: `mb`, `kpa`, `hpa`, `atm`, `mmhg`, `inhg`, `kgfpsqcm`
  - returns one row of the same location columns; the `weather` column is a
    **BLOB containing UTF-8 JSON compressed with GZIP**
  - bitweather requests
    `withDaily=true&withHourly=true&withMinutely=false&withAlerts=false&withNormals=false&temperatureUnit=c&speedUnit=kph&precipitationUnit=mm&pressureUnit=hpa`
    and uses the hourly `isDaylight` flag to derive current day/night state

### JSON payload (`weather` BLOB after GZIP decompression)

Unknown fields must be ignored and missing nullable fields tolerated. Fields
used by bitweather:

- `refreshTime`: epoch milliseconds of the source's weather refresh (nullable)
- `current`:
  - `weatherCode`: Breezy weather-code id string (nullable)
  - `temperature.temperature.value`: temperature value in the requested unit
    (`c` in bitweather's query); `BreezyUnit.unit` should be `c`
  - `temperature.sourceFeelsLike` (preferred) or `temperature.computedApparent`:
    feels-like temperature in the requested unit (mapped to `current.feelsLike`)
  - `wind.degree` (`-1` means variable, omitted) and `wind.speed` (requested
    `speedUnit=kph`, converted to km/h; mapped to `current.windDir`/`windSpeed`)
  - `relativeHumidity` (`unit = "percent"`, mapped to `current.humidity`)
  - `pressure` (sea-level pressure, requested `pressureUnit=hpa`, mapped to
    `current.pressure`)
  - `uV` (`unit = "uvi"`, mapped to `current.uv`)
- `daily[]`:
  - `date`: epoch milliseconds at 00:00 local time in the location's timezone
  - `day`, `night`: each has `weatherCode` and
    `temperature.temperature.value`
- `hourly[]`:
  - `date`: epoch milliseconds
  - `isDaylight`: boolean (defaults to `true` in the schema)
  - `precipitation.total` (requested `precipitationUnit=mm`) and
    `precipitationProbability.total` (`unit = "percent"`): mapped to the
    provider `precip` window (values missing from the payload are omitted)
- `sources.forecast.text`: attribution of the weather service behind `daily[]` and
  `hourly[]`, used to tell which hour a value covers (see below)

The `BreezyWeather` JSON schema has no location or place-name fields: it only
carries `refreshTime`, `bulletin`, `current`, `daily`, `hourly`, `minutely`,
`alerts`, `normals`, `sources` and `pollenLevels`. Location names therefore
come from the `locations` cursor row.

### Which hour the precipitation covers

Breezy copies the time stamps of its weather services. Some of them stamp an
hour with its end, others with its start, and the payload does not say which.
bitweather moves the hours of a service back by one only when the documentation
of that service proves that the value covers the hour before the stamp. The hours
of every other service are used as Breezy sends them.

The payload has no source id. The `id` column of the locations URI ends with it
(`<lat>&<lon>&<forecast source>`), except for `CURRENT_POSITION`. There bitweather
recognises the service by the beginning of `sources.forecast.text`, the attribution.
The texts below are not translated, but they are no promised interface: an unknown
text means that nothing is shifted.

| Source id | `text` begins with | The value stamped 14:00 covers | Proof | Shifted |
|---|---|---|---|---|
| `openmeteo` | `Open-Meteo` | 13:00 to 14:00 | [Open-Meteo](https://open-meteo.com/en/docs): `precipitation` "Preceding hour sum", `precipitation_probability` "Preceding hour probability" | yes |
| `brightsky` | `Bright Sky` | 13:00 to 14:00 | [Bright Sky](https://api.brightsky.dev/openapi.json): `precipitation` "Total precipitation during previous 60 minutes", `precipitation_probability` "Probability of more than 0.1 mm of precipitation in the previous hour" | yes |
| `smhi` | `SMHI` | 13:00 to 14:00 | [SMHI](https://opendata.smhi.se/metfcst/snow1gv1): every entry has a `time` and an `intervalParametersStartTime` one hour earlier (3 and 6 hours from the third day on) | yes |
| `geosphereat` | `GeoSphere Austria` | 13:00 to 14:00 | Breezy's `GeoSphereAtService.kt` subtracts the sum up to 13:00 from the sum up to 14:00 | yes |
| `openweather` | `OpenWeather` | 11:00 to 14:00, one value every 3 hours | [OpenWeather](https://openweathermap.org/forecast5): `rain.3h` "Rain volume for last 3 hours" | yes, as three hours |
| `metno` | `MET Norway` | 14:00 to 15:00 | [MET Norway](https://docs.api.met.no/doc/ForecastJSON): "the next hour starting with time" | no, already the start |
| `nws` | | 14:00 to 15:00 | [NWS](https://weather-gov.github.io/api/gridpoints): "an interval starting on" the stamp | no, already the start |
| all others | | not proven | | no |

A shifted value covers the time since the stamp before it, at most 3 hours. For
the other services an hour missing from the list counts like the last hour before
it, at most 3 hours back. An hour that is in the list without an amount is dry:
OpenWeather, for example, leaves out the zero.

### Opening a day in Breezy

A tap on a forecast day starts `<package>.ACTION_SHOW_DAILY_FORECAST` with two
extras:

- `DAILY_INDEX`: position in the raw `daily[]` list, or `-1` for today
- `MAIN_ACTIVITY_LOCATION_FORMATTED_ID`: the place this list belongs to. It is the
  `id` column of the locations URI, unchanged; the provider fills it with
  Breezy's `formattedId`, which is `CURRENT_POSITION` for the current position.

Without the second extra, or with an unknown id, `DetailsViewModel` opens the
first place in Breezy's list, and the index then counts in the wrong list. Every
version with the provider that was read (6.0.6, 6.0.12, 6.1.0, 6.1.3, 6.2.0 and
6.2.3) knows both extras. A known place without days gives an empty page, so
bitweather sends no place in that case and Breezy opens on today.

Weather from Open-Meteo belongs to the widget's place, which Breezy may not know.
bitweather then reads all of Breezy's places (no `limit`) and opens the day in the
nearest one within 30 km. If none is that near, or Breezy does not answer or may not
be read, it opens Breezy's start page (its launcher activity) without extras, because the page of a
day does not name its place.

### Places that Breezy has not located yet

Breezy lists a new current position at exactly 0/0 with the time zone `GMT`, no names
and the weather `null` until it has found the phone. Its own `Location.isUsable` calls
such a place unusable, but the provider does not leave it out. bitweather treats 0/0 and
missing or impossible coordinates as "not located" (`PlaceResolver.isLocated`). It never
remembers such a place and never opens a day in it. If the place that bitweather would
use is not located, bitweather does not take the next one, which can be another town: automatic
mode uses Open-Meteo, "Breezy Weather only" asks the user to open Breezy once.

A located place whose weather Breezy has never loaded also has the weather `null`.
Automatic mode then asks Open-Meteo for that place, and the app says that Breezy has no
weather for it yet.

### Place name resolution

bitweather resolves `place.name` deterministically and never emits
`"Breezy Weather"` or `"Manual"` as the place name. The resolution chain is:

1. Breezy `custom_name` when non-blank and not a placeholder.
2. Breezy `city`.
3. Breezy `district`, then `admin4`, `admin3`, `admin2`, `admin1`, `country`
   (first non-blank valid name).
4. Previous cached snapshot's place name when it is a real name (not
   `"Breezy Weather"`, `"Manual"`, blank or raw `lat, lon` coordinates) and
   its coordinates are within 10 km by Haversine distance.
5. Configured bitweather place display name when its coordinates are within
   10 km and it is not `"Manual"`, blank or raw coordinates.
6. Coordinates formatted with two decimals in `Locale.US` as `"lat, lon"`.

`place.adminArea` is populated from the first non-blank Breezy `admin1`,
`admin2`, `admin3` or `admin4`, and `place.country` from Breezy `country`.
Cache loading and the snapshot provider sanitize any already-cached legacy
`"Breezy Weather"` name to formatted coordinates immediately, so existing
users are not stuck with the placeholder until the next refresh.

### Breezy weather codes

From `WeatherCode.kt`, the provider's `weatherCode` field can be one of:
`clear`, `partly_cloudy`, `cloudy`, `rain`, `snow`, `wind`, `fog`, `haze`,
`sleet`, `hail`, `thunder`, `thunderstorm`.

bitweather maps them to its own `Condition` enum as follows:

| Breezy id | bitweather condition |
|---|---|
| `clear` | `CLEAR` |
| `partly_cloudy` | `PARTLY_CLOUDY` |
| `cloudy` | `CLOUDY` |
| `fog` | `FOG` |
| `haze` | `FOG` |
| `rain` | `RAIN` |
| `snow` | `SNOW` |
| `sleet` | `SLEET` |
| `hail` | `HAIL` |
| `thunder`, `thunderstorm` | `THUNDER` |
| `wind` | `WIND` |
| missing / unknown | `UNKNOWN` |

Breezy does not currently emit `drizzle` or `heavy_rain` codes; those
conditions are only produced by the Open-Meteo WMO mapping.

## How the user grants access

The provider is gated by an Android **dangerous custom permission** declared
by Breezy. In the read source above there is no in-app Breezy switch that
turns the ContentProvider on or off (`WeatherContentProvider.isAllowedPackage()`
returns `true`; the only gate is `android:readPermission`). The "Data sharing"
screen in Breezy (Settings → External modules → Data sharing) manages
**broadcast** sharing with other apps, not the ContentProvider; it is still
useful because enabling the Breezy Weather Location Update Notifier for an app
makes Breezy refresh up to 5 locations in the background. bitweather then loads the
new weather. Any app can send this broadcast, so it starts at most one refresh in 5
minutes; an update that comes earlier is loaded at the end of that time, not dropped.

Steps on the phone:

1. Install and open Breezy Weather (standard/freenet package
   `org.breezyweather`, or a debug build `org.breezyweather.debug`), add a
   location and let Breezy fetch weather for it.
2. In Breezy, optionally open **Settings → External modules → Data sharing**
   and enable **Breezy Weather Location Update Notifier** for bitweather (and
   keep Breezy's background updates enabled) so Breezy keeps the location's
   weather refreshed in the background.
3. Grant bitweather the Breezy read permission. Either:
   - open **Settings** in bitweather, tap **Allow access** under **Breezy
     Weather access** and accept the system permission dialog (the app
     requests `org.breezyweather.READ_PROVIDER` or
     `org.breezyweather.debug.READ_PROVIDER`), or
   - open Android **Settings → Apps → bitweather → Permissions → Read Breezy
     Weather data** and allow it, or
   - from a development host:
     `adb shell pm grant org.upbox.weatherwidget org.breezyweather.READ_PROVIDER`
     (use `org.breezyweather.debug.READ_PROVIDER` for a debug Breezy build).
4. Return to bitweather's **Settings** screen and tap **Refresh now**.

The permission label shown by Android comes from Breezy's
`content_provider_permission_label` = "Read Breezy Weather data"; the
description mentions access to Breezy weather information and location
coordinates.

## Error conditions exposed by bitweather's Breezy client

- **Provider absent:** no Breezy package is installed, or its provider is not
  reachable (unknown authority).
- **Permission missing:** Breezy is installed but the matching
  `*.READ_PROVIDER` runtime permission is not granted (also mapped from
  `SecurityException`).
- **Data sharing disabled:** the provider returns a `null` cursor, which is how
  Breezy's provider rejects a caller when `isAllowedPackage()` is false, or the
  provider is disabled for this app. (Also used if the provider returns no
  cursor for the version query.)
- **Empty data:** no locations, no row for the selected location, missing
  `weather` blob, missing current temperature, or fewer than 5 daily entries.
- **Incompatible provider:** provider major version is not `0`.
