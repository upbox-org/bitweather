# <img src="docs/images/app-icon.png" width="64" height="64" alt=""> bitweather

An Android weather app with a pixel-art home-screen widget.

![Weather widget at 21:02 with clock, date, current weather, details and a five-day forecast](docs/images/hero.png)

## What it does

- Clock, date, current weather, a detail row and a 3 to 5 day forecast in one widget.
- Three pixel fonts, any text colour, and an outline or shadow to stay readable on your wallpaper.
- Three icon packs, and you can make your own.
- Weather from Breezy Weather if you use it, otherwise from Open-Meteo. No account needed.
- Rows, detail values, units, text size, date and time format can be changed.
- Tap the clock, date or forecast day to open your alarm, calendar or Breezy Weather.
- English and German. Works with screen readers.

![Fonts and icon packs on night, dusk, dawn and day skies](docs/images/styles.png)

*Fonts and icon packs: Jersey 15 and Micro 5 on top, the light and dark icon packs below. The colour pack is in the first picture.*

<img src="docs/images/settings.png" width="360" alt="Settings with the live preview, source and place">

*Settings: live preview, source and place.*

## Installation

Android 8.0 or newer is required. There is no Google Play listing.

- **GitHub Releases:** open the [Releases page](https://github.com/upbox-org/bitweather/releases/latest) and download the latest `bitweather-<version>.apk`. Open the file on your phone and confirm the install.
- **Obtainium:** install [Obtainium](https://github.com/ImranR98/Obtainium) from its official source, add the repository URL `https://github.com/upbox-org/bitweather`, and let it download and install updates. Choose the `bitweather-*.apk` asset if it asks.

## First steps

1. Open the app and tap **Add widget**. When there is no such button or no widget appears: touch and hold the home screen, choose Widgets, then bitweather.
2. Tap **Choose place**, type your city, tap **Search** or press Enter and pick a result. Until then the app shows Berlin.
3. Only for people with Breezy Weather: **Settings**, then **Allow access**. From then on the weather and the place come from Breezy, and a tap on a forecast day opens that day there.

On the widget, a tap on the clock opens the alarm, the date the calendar, and the weather area or details opens **Settings**.

## Good to know

- On Android 8 to 11 the clock in the widget stands still while battery saver is on. To prevent that, open the battery optimisation list in the system settings and choose **Don't optimise** for bitweather.
- In battery saver, Android may delay weather updates. After 3 hours without an update the widget shows **stale**.
- Weather updates run every 30 minutes.
- Some sources in Breezy Weather, for example GeoSphere Austria, have fewer than 5 forecast days. With the default source, bitweather then takes the weather for this place from Open-Meteo; with **Breezy Weather only** it shows a message instead.

## Privacy

There is no account, no ads, no trackers and no Google services. The app asks for no location permission. In its permission list you will find one for alarms and reminders; the app uses it only to keep the widget clock right. Weather data and settings stay on the phone.

| What is sent | When | To |
|---|---|---|
| Place coordinates | On refresh when Open-Meteo is used | `api.open-meteo.com` |
| Typed city name and device language | When you tap **Search** or press Enter | `geocoding-api.open-meteo.com` |

As with every web request, the server also sees your IP address. With Breezy Weather as the only source, the app sends no weather requests; only the city search sends anything, and only when you tap **Search** or press Enter.

## Make your own icon pack

You can make an icon pack without technical knowledge, also with an AI chat. A pack is a folder with a `pack.json` file and PNG pictures: 26 weather icons (16x16) and 13 small metric icons (8x8). Follow the step-by-step guide with a copy-and-paste AI prompt: [docs/ICONPACK_HOWTO.md](docs/ICONPACK_HOWTO.md). Copy the folder to your phone and install it under **Icon pack** > **Choose folder…**. The exact rules are in [docs/ICONPACK_FORMAT.md](docs/ICONPACK_FORMAT.md).

## Build it yourself

You need JDK 17 or 21 and `ANDROID_HOME` set to an Android SDK with API 37 and build-tools 37.0.0.

```bash
git clone https://github.com/upbox-org/bitweather.git
cd bitweather
./gradlew assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk`. For the full check and other details, see [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

## Report a problem

Open an [issue](https://github.com/upbox-org/bitweather/issues/new/choose) and fill in the bug report form.

## Licence and credits

bitweather is free software licensed under the **GNU General Public License, version 3 or later** (`GPL-3.0-or-later`). See [LICENSE](LICENSE).

The bundled fonts are **Press Start 2P** by CodeMan38 / The Press Start 2P Project Authors, and **Micro 5** and **Jersey 15** by The Soft Type Project Authors. They come from [google/fonts](https://github.com/google/fonts) under the SIL Open Font License 1.1. Licence texts and test-only library notices are in [licenses/README.md](licenses/README.md). Inspired by [Breezy Weather](https://github.com/breezy-weather/breezy-weather). Built with the Android Open Source Project SDK, Kotlin and Gradle.
