# Weather data and asset provider (contract v1)

bitweather is a standalone app with its own home-screen widget. It also keeps
an optional read-only `ContentProvider` contract v1 that exposes the cached
weather snapshot, pixel-grid font and weather icons to third-party apps.
The standalone widget does not depend on this provider. The contract is fixed;
third-party clients rely on the names and URIs below. No provider name, URI,
permission or JSON key changes in 0.6.1.

## Contract

PROVIDER CONTRACT v1 (fixed, third-party clients rely on it):
- Authority org.upbox.weatherwidget.data, exported, readPermission org.upbox.weatherwidget.permission.READ_WEATHER (protectionLevel dangerous).
- content://org.upbox.weatherwidget.data/v1/snapshot: query returns 1 row, column "json" (UTF-8): {"version":1,"place":"Berlin","updatedAt":"ISO-8601","stale":false,"source":"breezy|open-meteo","unit":"C|F","current":{"temp":1,"condition":"CLOUDY","isDay":false},"daily":[{"date":"2026-12-15","max":9,"min":8,"condition":"RAIN"}],"font":{"nativePx":8}}. daily has >= 5 entries; condition uses the existing Condition enum names. Empty cursor if no data yet.
- .../v1/font: openFile("r") returns the TTF.
- .../v1/icon/<CONDITION>/<day|night>: openFile("r") returns the 16x16 PNG.
- After every refresh or settings change: notifyChange on content://org.upbox.weatherwidget.data/v1 (descendants).

## Manifest declaration

In `app/src/main/AndroidManifest.xml`:

```xml
<permission
    android:name="org.upbox.weatherwidget.permission.READ_WEATHER"
    android:description="@string/permission_read_weather_description"
    android:label="@string/permission_read_weather_label"
    android:protectionLevel="dangerous" />

<provider
    android:name=".data.WeatherDataProvider"
    android:authorities="org.upbox.weatherwidget.data"
    android:exported="true"
    android:grantUriPermissions="false"
    android:readPermission="org.upbox.weatherwidget.permission.READ_WEATHER" />
```

The permission label and description are localized in English
(`app/src/main/res/values/strings.xml`) and German
(`app/src/main/res/values-de/strings.xml`):

| Locale | Label | Description |
|---|---|---|
| English | Read weather data | Allows an app to read the latest weather data, pixel font and weather icons. |
| German | Wetterdaten lesen | Erlaubt einer App, die neuesten Wetterdaten, die Pixelschrift und die Wettersymbole zu lesen. |

The provider is read-only: `insert`, `update` and `delete` throw
`UnsupportedOperationException`, and `openFile` accepts only mode `"r"`.
Missing read permission throws `SecurityException` from the provider as well
as from the platform manifest check.

## Snapshot (content://org.upbox.weatherwidget.data/v1/snapshot)

Query `content://org.upbox.weatherwidget.data/v1/snapshot` (projection is
ignored; the cursor always has the single column `"json"`). The JSON is UTF-8
and comes from the existing repository cache
(`files/weather_cache.json`) using the existing `WeatherSnapshot` model:

| Field | Value |
|---|---|
| `version` | `1` |
| `place` | human-readable place name (`WeatherSnapshot.place.name`; never `"Manual"` — empty or legacy manual names fall back to latitude, longitude formatted with 2 decimals) |
| `updatedAt` | ISO-8601 instant for `WeatherSnapshot.updatedAt` (UTC, `Instant.toString()`) |
| `stale` | `true` when the cached snapshot is older than 3 hours (`Staleness.isStale`), otherwise `false` |
| `source` | `"breezy"` for `WeatherSource.BREEZY`, `"open-meteo"` for `WeatherSource.OPEN_METEO` |
| `unit` | `"C"` for `TemperatureUnit.CELSIUS`, `"F"` for `TemperatureUnit.FAHRENHEIT` |
| `current.temp` | rounded integer in the selected unit (`TemperatureUnit.fromCelsius`) |
| `current.condition` | existing `Condition` enum name, e.g. `"CLOUDY"`, `"RAIN"` |
| `current.isDay` | boolean from `Current.isDay` |
| `daily[]` | all cached daily entries passed through unchanged, with `date`, rounded integer `max`/`min` in the selected unit, and `condition` enum name; guaranteed minimum is 5 entries (Open-Meteo requests `forecast_days=8` and caches 8 entries, so at least 7 remain after one day of stale data) |
| `font.nativePx` | native pixel size of the active checked font (`upm / gridUnit`; `8` for the default Press Start 2P, `11` for Micro 5, `27` for Jersey 15, `9` for Pixeloid Sans, `16` for ProggyClean, `18` for Monocraft, `11` for Scientifica, `8` for Tiny5 and `10` for Ark Pixel 10) |

All temperatures are converted on read using the current temperature-unit
setting; the cached snapshot itself remains in Celsius. `daily[].condition`
uses the existing `Condition` enum names, and daily icons are always the day
variant (`.../day`), matching the provider's `WeatherIcons.daily` rule.

**Forecast length guarantee.** The contract guarantees at least 5 daily
entries. Open-Meteo is requested with `forecast_days=8` and the provider passes
all cached daily entries through unchanged, so an Open-Meteo snapshot carries 8
entries and at least 7 days remain after a full day of stale data (well above
the 5-day minimum). No names or URIs change in this contract version.

If there is no cached snapshot yet, the query returns an empty cursor (0 rows)
that still has the column `"json"`.

Example:

```json
{"version":1,"place":"Berlin","updatedAt":"2026-12-15T11:00:00Z","stale":false,"source":"open-meteo","unit":"C","current":{"temp":4,"condition":"CLOUDY","isDay":false},"daily":[{"date":"2026-12-15","max":6,"min":-1,"condition":"CLEAR"}],"font":{"nativePx":8}}
```

## Additive changes (0.5.0)

Contract v1 is unchanged: authority, permission, URIs, existing JSON names,
`version: 1` and existing value semantics stay exactly the same. 0.5.0 only adds
optional keys. Consumers that ignore unknown keys keep working; a consumer must
not require the new keys to be present. Any value the source does not provide
is omitted (or `null` where the key is explicitly nullable), never `0` or a
guess.

### `current` additive keys

| Key | Unit / type | Meaning | Omitted when |
|---|---|---|---|
| `current.feelsLike` | integer in `unit` (`C` or `F`) | Apparent temperature ("feels like"), converted and rounded like `current.temp` | source gives no apparent/feels-like temperature |
| `current.humidity` | integer percent (0–100) | Relative humidity | source gives no humidity |
| `current.windSpeed` | number, always km/h (rounded to 1 decimal) | Wind speed | source gives no wind speed or an unsupported unit |
| `current.windDir` | integer degrees (0–359) | Direction the wind comes **FROM** (meteorological direction); normalized modulo 360 | source gives no direction or reports a variable wind (`-1` in Breezy) |
| `current.pressure` | number, hPa at sea level (rounded to 1 decimal) | Mean sea-level pressure | source gives no pressure or an unsupported unit |
| `current.uv` | number, UV index (rounded to 1 decimal) | Current UV index | source gives no UV index |

All temperatures are converted on read using the same temperature-unit setting
as `current.temp` (`feelsLike` follows `unit`). The other new `current` values
are unit-fixed as listed and do not depend on user settings.

### `font` additive keys

The original `font.nativePx` key stays required and always describes the
active checked font. 0.5.0 also emits two optional keys in `snapshot.font`:

| Key | Type | Meaning |
|---|---|---|
| `font.id` | string | id of the active font from `app/src/main/assets/fonts.json` (for example `press-start-2p`) |
| `font.monospace` | boolean | whether all required glyphs of the active font have the same advance width |

Consumers that only read `font.nativePx` keep working.

### `precip` additive object

`snapshot.precip` is present when the source supplied hourly precipitation data
for the snapshot; it is omitted entirely when the source has no hourly
precipitation values.

```json
{"probMax":60,"startsAt":"2026-12-17T15:00:00+01:00","endsAt":"2026-12-17T17:00:00+01:00","ongoing":false}
```

| Key | Value | Meaning |
|---|---|---|
| `precip.probMax` | integer percent 0–100, **omitted** when the source gives no precipitation probability | Highest hourly precipitation probability among the 12 hourly buckets of the window |
| `precip.startsAt` | ISO-8601 date-time with the place's UTC offset (e.g. `2026-12-17T15:00:00+01:00`) or `null` | Start of the first wet run in the window when not ongoing; always `null` when `ongoing` is `true` or when there is no wet run |
| `precip.endsAt` | ISO-8601 date-time with the place's UTC offset or `null` | End (exclusive) of the wet run: when ongoing, end of the wet run starting with the current hour; when not ongoing, end of the first wet run; `null` when there is no wet run or the wet run reaches beyond the 12-hour window |
| `precip.ongoing` | boolean | `true` when the current hour is wet |

Rules:

- A bucket is the hour its values cover. Open-Meteo stamps an hour with its end
  ("Preceding hour sum"), so its 15:00 value is the bucket 14:00 to 15:00.
  For Breezy Weather see "Which hour the precipitation covers" in
  `docs/BREEZY_PROVIDER.md`.
- The window is the 12 hourly buckets starting with the hour containing "now"
  in the place's time zone (current hour + next 11 hours). Time-zone offsets and
  DST transitions follow the place's IANA zone (e.g. `Europe/Berlin` on
  2026-03-29 switches from `+01:00` to `+02:00` inside the window).
- An hour is wet when its precipitation is at least `0.1 mm`. Wet runs are
  consecutive hourly buckets; an hour boundary is inclusive at the start and
  exclusive at the end (`startsAt` 15:00 and `endsAt` 17:00 means the 15:00 and
  16:00 buckets are wet).
- An hour the source does not have, as with 3-hour steps, counts like the last hour
  before it, at most 3 hours back. A wet run ends with the first hour known to be
  dry.
- If `ongoing` is `true`, `startsAt` is `null` and `endsAt` is the end of the
  wet run that starts with the current hour, or `null` if that run continues
  beyond the 12-hour window.
- If `ongoing` is `false`, `startsAt`/`endsAt` delimit the first wet run in the
  window; both are `null` if the window is dry. If that first run still
  continues at the end of the window, `endsAt` is `null` (end unknown).
- `precip.probMax` is computed over the same 12 buckets and only from hours
  where the source supplied a probability; if none do, the key is omitted
  while `startsAt`, `endsAt` and `ongoing` are still present.
- Widget-only cached fields (`runProbMax`, `validUntil` and `slotProbabilities`)
  are not part of this provider object; contract v1 keeps only `probMax`,
  `startsAt`, `endsAt` and `ongoing`.

Example of a 0.5.0 snapshot with additive keys:

```json
{"version":1,"place":"Berlin","updatedAt":"2026-12-17T02:30:00Z","stale":false,"source":"open-meteo","unit":"C","current":{"temp":4,"condition":"CLOUDY","isDay":false,"feelsLike":1,"humidity":89,"windSpeed":10.8,"windDir":195,"pressure":1015.4,"uv":0.0},"precip":{"probMax":60,"startsAt":"2026-12-17T15:00:00+01:00","endsAt":"2026-12-17T17:00:00+01:00","ongoing":false},"daily":[{"date":"2026-12-17","max":6,"min":-1,"condition":"CLEAR"}],"font":{"nativePx":8,"id":"press-start-2p","monospace":true}}
```

An older snapshot (0.4.0 or a source without a value) still contains only the
original keys; the new keys are omitted rather than emitted as `0` or guesses.

## Font (content://org.upbox.weatherwidget.data/v1/font)

`ContentResolver.openFileDescriptor(uri, "r")` / `openInputStream(uri)` (the
provider's `openFile("r")`) returns the active font TTF from the fixed checked
list in `app/src/main/assets/fonts.json` (`press-start-2p`, `micro5`,
`jersey15`, `pixeloid-sans`, `proggyclean`, `monocraft`, `scientifica`,
`tiny5` or `ark-pixel-10`; SIL Open Font License 1.1, except ProggyClean under
MIT; see [`FONT.md`](FONT.md)). The
default is Press Start 2P Regular (`app/src/main/assets/fonts/press_start_2p.ttf`).
Its MIME type is `font/ttf`. The selected font is
changed in the settings screen **Font** entry; a change calls `notifyChange`
and updates `font.id`, `font.monospace` and `font.nativePx` in the snapshot.

## Icons (`content://org.upbox.weatherwidget.data/v1/icon/...`)

`openFile("r")` returns the active icon pack's PNG (MIME type `image/png`).
The four built-in packs live in `app/src/main/assets/` (`iconpack/`,
`iconpack-mono/`, `iconpack-dark/`, `iconpack-syed/`); a user-installed pack
is validated and copied into app-private storage (see
[`ICONS.md`](ICONS.md)). URIs and the contract v1 variant rule are unchanged;
the larger format v2 drawings in `weather-large/` are never offered here.

### Weather icons (`.../v1/icon/<CONDITION>/<day|night>`)

- `<CONDITION>` is the exact `Condition` enum name: `CLEAR`,
  `PARTLY_CLOUDY`, `CLOUDY`, `FOG`, `DRIZZLE`, `RAIN`, `HEAVY_RAIN`, `SNOW`,
  `SLEET`, `HAIL`, `THUNDER`, `WIND`, `UNKNOWN`.
- `<day|night>` is `day` or `night`. `day` always returns the day PNG.
  `night` returns the night PNG for `CLEAR` and `PARTLY_CLOUDY` and falls back
  to the day PNG for the other 11 conditions (the same rule as
  `WeatherIcons.currentFile`). Forecast/daily icons use `day`.
- Files are 16x16 RGBA PNGs in the pack's `weather/` folder.
- An unknown condition or variant throws `FileNotFoundException`.

For example, `content://org.upbox.weatherwidget.data/v1/icon/RAIN/day` and
`content://org.upbox.weatherwidget.data/v1/icon/CLEAR/night` are valid.

### Metric icons (additive, `.../v1/icon/metric/<name>`)

`openFile("r")` returns an 8x8 RGBA PNG (MIME type `image/png`) from the active
pack's `metric/` folder. Valid `<name>` values are:

`feels`, `humidity`, `precip`, `pressure`, `uv`, `wind_n`, `wind_ne`,
`wind_e`, `wind_se`, `wind_s`, `wind_sw`, `wind_w`, `wind_nw`.

`<name>` is case-sensitive; any other name throws `FileNotFoundException`.
Example: `content://org.upbox.weatherwidget.data/v1/icon/metric/feels`.
The metric URI is additive in 0.5.0; the weather/font URIs above are unchanged.

## Change notifications

After every refresh attempt (the `RefreshWorker`, including manual **Refresh
now** in the app), after every settings change (source mode, manual place
coordinates/display name, temperature unit, font and the internal
last-place/last-error updates), and after an icon pack change (installing a
validated pack or returning to the default), bitweather calls:

```text
notifyChange(content://org.upbox.weatherwidget.data/v1, null, false)
```

The notification has descendants enabled by default, so clients observing
`content://org.upbox.weatherwidget.data/v1` or
`content://org.upbox.weatherwidget.data/v1/snapshot` receive it. Observers on
the snapshot URI also get the cursor notification URI set by the provider.
Clients should re-query the snapshot after a notification rather than poll.

## How a client requests the permission

The calling app (for example a third-party client app) declares the permission
in its own manifest:

```xml
<uses-permission android:name="org.upbox.weatherwidget.permission.READ_WEATHER" />

<!-- Optional on Android 11+ so the provider authority is visible to queries. -->
<queries>
    <provider android:authorities="org.upbox.weatherwidget.data" />
</queries>
```

Because `org.upbox.weatherwidget.permission.READ_WEATHER` has protection level
`dangerous`, the client must request it at runtime after checking it. In a
plain `Activity`:

```kotlin
private const val REQUEST_READ_WEATHER = 4202

if (checkSelfPermission("org.upbox.weatherwidget.permission.READ_WEATHER")
    != PackageManager.PERMISSION_GRANTED
) {
    requestPermissions(
        arrayOf("org.upbox.weatherwidget.permission.READ_WEATHER"),
        REQUEST_READ_WEATHER,
    )
}
```

Handle the result in `onRequestPermissionsResult`, then query
`content://org.upbox.weatherwidget.data/v1/snapshot` or open the font/icon
URIs. Android shows bitweather's localized permission label/description in the
system dialog. With AndroidX/Compose the same flow is
`rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission())`
with the same permission string. Without the grant, provider calls throw
`SecurityException`.

### adb grant command (development/testing)

On a connected device or emulator, grant the dangerous permission directly to
the client package (the app that will read bitweather's provider):

```bash
adb shell pm grant <CLIENT_PACKAGE> org.upbox.weatherwidget.permission.READ_WEATHER
```

`<CLIENT_PACKAGE>` is the client application ID (for example
`com.example.weatherclient`), **not** `org.upbox.weatherwidget`. The permission
is defined and owned by bitweather (`org.upbox.weatherwidget`); the grant is
recorded for the calling package so its `ContentResolver` calls pass
bitweather's `readPermission` check. The client must still declare the
`<uses-permission>` entry above; `pm grant` fails if the package has not
requested the permission or is not installed. This skips the runtime permission
dialog for local development and test automation. Revoke it with:

```bash
adb shell pm revoke <CLIENT_PACKAGE> org.upbox.weatherwidget.permission.READ_WEATHER
```

bitweather itself does not need this grant: it writes and reads
`files/weather_cache.json` directly in-process.

## Verification note

The provider contract is covered by Robolectric tests
(`WeatherDataProviderTest`: permission denial/grant, JSON schema and unit
conversion, empty cursor, font and every weather/metric icon URI, and change
notifications; `IconPackStoreTest`: custom pack install, built-in pack
selection, legacy selections, provider bytes from the active pack and
notifications; `ProviderSnapshotForecastTest`:
human-readable place fallback and 8-day forecast pass-through). The settings
place search adds parser tests using a recorded Berlin geocoding fixture and a
settings migration test. Real cross-package permission enforcement,
`adb shell pm grant`, third-party client `ContentResolver` access, geocoding
network search and real-device asset opening are not verified on a physical
device in this repository run.
