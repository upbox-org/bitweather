# bitweather

A standalone Android weather app with a pixel-art home-screen widget.

![Weather widget with clock, date, current weather, details and a five-day forecast](docs/images/hero.png)

## What it does

- Draws the whole widget as one pixel bitmap: clock, date, current weather, an optional detail row and a 3 to 5 day forecast. Text stays on a pixel grid and icons are scaled without smoothing.
- Works in any launcher. The widget is resizable (default 4x2) and updates its clock every minute while the screen is on. It sets no wakeup alarms.
- Shows weather from Breezy Weather on the same phone or from Open-Meteo. The last good result stays cached when a refresh fails and is marked stale after 3 hours.
- Lets you set the rows and the detail values: feels like, humidity, wind, precipitation, pressure and UV index. It also sets 3 to 5 forecast days, text size, date and time formats, wind unit, pressure unit and temperature unit.
- Offers three built-in pixel fonts (Press Start 2P, Micro 5, Jersey 15), six text colour presets or any `#RRGGBB` colour, icon colour original or same as text, and Off, Shadow or Outline decoration for text and icons. The default is Outline. Custom font files are not supported yet.
- Includes three built-in icon packs (colour, white mono, dark mono) and installs icon packs from a folder on the phone. A pack is only PNG images and a JSON file, never code.
- Opens your alarm clock, calendar or the app settings from taps on the widget. A forecast column opens that day in Breezy Weather when it is installed and access is granted.
- Speaks English and German and labels the widget and every tap area for screen readers. An optional read-only data provider shares cached data with other apps ([details](docs/PROVIDER.md)).

![Three pixel fonts shown in the widget](docs/images/fonts.png)

*Three pixel fonts: Press Start 2P (default), Micro 5 and Jersey 15.*

![Three built-in icon packs shown in the widget](docs/images/icon-packs.png)

*Built-in icon packs: default, white mono and dark mono.*

![Weather settings screen](docs/images/settings.png)

*Weather settings: source mode, place search and coordinates.*

The picture backgrounds are drawn by [scripts/build_readme_images.py](scripts/build_readme_images.py) (GPL-3.0-or-later, same as the app). The app pictures come from committed screenshots and the widget renderer tests.

## Installation

Android 8.0 or newer is required. There is no Google Play listing.

- **GitHub Releases:** open the [Releases page](https://github.com/upbox-org/bitweather/releases/latest) and download the latest `bitweather-<version>.apk`. Open the file on your phone and confirm the install.
- **Obtainium:** install [Obtainium](https://github.com/ImranR98/Obtainium) from its official source, add the repository URL `https://github.com/upbox-org/bitweather`, and let it download and install updates. Choose the `bitweather-*.apk` asset if it asks.

## First steps

1. Open the app and tap **Pin bitweather widget** to place the widget. If your launcher does not offer the pin button, add the widget from the launcher's widget list.
2. Open **Weather settings & debug** and choose **Source mode**:
   - **Auto** tries Breezy Weather first and falls back to Open-Meteo.
   - **Breezy only** reads weather from the Breezy Weather app on the same phone. Install Breezy Weather, tap **Grant Breezy access** and allow "Read Breezy Weather data".
   - **Open-Meteo only** uses a place. Type a city under **Search for a city** and pick a result, or use **Advanced: raw coordinates and display name**. The default place is Berlin.
3. Pick the temperature unit and tap **Refresh now** to fetch weather at once. Refresh also runs in the background every 30 minutes.

Taps on the widget:

- **Clock:** opens your alarm clock. **Clock tap target** can point it to another installed app instead.
- **Date:** opens your calendar at the current time. **Date tap target** can point it to another installed app instead.
- **Weather icon, place and temperature, and detail row:** open the app settings.
- **Forecast column:** opens that day in Breezy Weather when it is installed and access is granted. Without Breezy Weather, a message says so and the settings open.

## Privacy

- No accounts, no ads, no analytics and no trackers. No Google Play Services. The app asks for no location permission, and Android backup is off.
- **Breezy Weather:** weather is read on the phone through Breezy Weather's data provider. The app sends nothing to Breezy servers.
- **Open-Meteo weather:** on a refresh, the app sends the place coordinates (the last Breezy place or your saved place) and a fixed user agent to `api.open-meteo.com`. No name, account or device ID is sent. Refreshes run every 30 minutes, at boot, when the first widget is added, when Breezy reports new data, after a source mode change and when you tap **Refresh now**. Open-Meteo is contacted only when it is the chosen source or Breezy fails.
- **Open-Meteo city search:** only when you tap **Search**, the typed city name and the device language are sent to `geocoding-api.open-meteo.com`. No API key is used.
- Weather data and settings stay in app storage on the phone. The optional data provider for other apps is read-only and needs your grant of the **Read bitweather weather data** permission.

## Make your own icon pack

You can make an icon pack without technical knowledge, also with the help of an AI chat. A pack is a folder with `pack.json`, 26 weather icons (16x16) and 13 metric icons (8x8) as PNG files. The step-by-step guide with a copy-and-paste AI prompt is [docs/ICONPACK_HOWTO.md](docs/ICONPACK_HOWTO.md). Copy the finished folder to the phone and install it under **Icon pack** > **Choose folder…**. The exact rules are in [docs/ICONPACK_FORMAT.md](docs/ICONPACK_FORMAT.md).

## Build it yourself

You need JDK 17 or 21 and an Android SDK with API 37 and build-tools 37.0.0. From the repository root:

```bash
source scripts/env.sh
bash scripts/check.sh
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Tool versions, release signing, tests and the repository layout are in [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

## Licence and credits

bitweather is free software licensed under the **GNU General Public License, version 3 or later** (`GPL-3.0-or-later`). See [LICENSE](LICENSE).

The bundled fonts are **Press Start 2P** by CodeMan38 / The Press Start 2P Project Authors, and **Micro 5** and **Jersey 15** by The Soft Type Project Authors. They come from [google/fonts](https://github.com/google/fonts) under the SIL Open Font License 1.1. Licence texts and test-only library notices are in [licenses/README.md](licenses/README.md). Inspired by [Breezy Weather](https://github.com/breezy-weather/breezy-weather). Built with the Android Open Source Project SDK, Kotlin and Gradle.
