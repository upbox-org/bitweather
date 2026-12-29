# bitweather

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

*Fonts and icon packs: Jersey 15 and Micro 5 on top, both icon packs below.*

<img src="docs/images/settings.png" width="360" alt="Weather settings screen with source mode, place search and coordinates">

*Weather settings: source mode, place search and coordinates.*

## Installation

Android 8.0 or newer is required. There is no Google Play listing.

- **GitHub Releases:** open the [Releases page](https://github.com/upbox-org/bitweather/releases/latest) and download the latest `bitweather-<version>.apk`. Open the file on your phone and confirm the install.
- **Obtainium:** install [Obtainium](https://github.com/ImranR98/Obtainium) from its official source, add the repository URL `https://github.com/upbox-org/bitweather`, and let it download and install updates. Choose the `bitweather-*.apk` asset if it asks.

## First steps

1. Open the app and tap **Pin bitweather widget** to place the widget. It is a normal Android widget for launchers that support widgets. If your launcher does not offer the pin button, add the widget from the launcher's widget list.
2. Open **Weather settings & debug** and choose **Source mode**:
   - **Auto** tries Breezy Weather first and falls back to Open-Meteo.
   - **Breezy only** reads weather from the Breezy Weather app on the same phone. Install Breezy Weather, tap **Grant Breezy access** and allow "Read Breezy Weather data".
   - **Open-Meteo only** uses a place. Type a city under **Search for a city** and pick a result, or use **Advanced: raw coordinates and display name**. The default place is Berlin.
3. Pick the temperature unit and tap **Refresh now** to fetch weather at once. Refresh also runs in the background every 30 minutes.

On Android 8 to 11 the clock in the widget stands still while battery saver is on. To prevent that, open the battery optimisation list in the system settings and choose **Don't optimise** for bitweather.

Taps on the widget:

- **Clock:** opens your alarm clock. **Clock tap target** can point it to another installed app instead.
- **Date:** opens your calendar at the current time. **Date tap target** can point it to another installed app instead.
- **Weather icon, place and temperature, and detail row:** open the app settings.
- **Forecast column:** opens that day in Breezy Weather when it is installed and access is granted. Without Breezy Weather, a message says so and the settings open.

## Privacy

There is no account, no ads, no trackers and no Google services. The app asks for no location permission. In its permission list you will find one for alarms and reminders; the app uses it only to keep the widget clock right. Weather data and settings stay on the phone.

| What is sent | When | To |
|---|---|---|
| Place coordinates | On refresh when Open-Meteo is used | `api.open-meteo.com` |
| Typed city name and device language | When you tap **Search** | `geocoding-api.open-meteo.com` |

As with every web request, the server also sees your IP address. With Breezy Weather as the only source, the app sends nothing.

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
