# <img src="docs/images/app-icon.png" width="64" height="64" alt=""> bitweather

An Android weather app with a pixel-art home-screen widget.

![Weather widget with clock, date, Berlin and forecast](docs/images/phone-widget.png)

*On a real phone, font Jersey 15. The small dots are stars in the wallpaper.*

## What it does

- Clock, date, current weather, detail row and a 3 to 5 day forecast in one widget, with any text colour and Shadow or Outline.
- Weather from Breezy Weather if you use it, otherwise Open-Meteo.
- Tap the clock, date or forecast day to open the alarm, calendar or Breezy Weather.
- English and German, with screen reader labels.

## Make it yours

### Fonts

<p><img src="docs/images/phone-press-start-2p.png" width="410" alt="Widget in Press Start 2P"> <img src="docs/images/phone-micro5.png" width="410" alt="Widget in Micro 5"></p>

*Press Start 2P (left), Micro 5 (right).*

**Font** has Press Start 2P, Micro 5 and Jersey 15.

### Text size and date

<p><img src="docs/images/phone-large.png" width="410" alt="Widget in Large text"> <img src="docs/images/phone-date.png" width="410" alt="Widget with long date"></p>

*Large text (left), long date (right).*

**Text size** has Compact, Standard and Large: Compact is smaller, Large uses free space and small icons follow it. **Date format** has six choices, including **Custom** for your own pattern.

### Icon packs

![Light and Dark one colour icon packs](docs/images/styles.png)

*Light, one colour (left), Dark, one colour (right).*

**Icon pack** has Colour (first picture), Light, one colour and Dark, one colour; **Choose folder…** installs your own.

### Settings

<img src="docs/images/settings.png" width="360" alt="Settings with live preview">

*Settings: live preview, source and place.*

**Settings** holds **Source**, **Place for Open-Meteo**, **Rows**, colours, units, **Tapping the widget** and live preview.

## Installation

Android 8.0 or newer is required. No Google Play listing.

- **GitHub Releases:** open the [Releases page](https://github.com/upbox-org/bitweather/releases/latest) and download `bitweather-<version>.apk`. Open it on your phone and confirm.
- **Obtainium:** install [Obtainium](https://github.com/ImranR98/Obtainium) from its official source, add `https://github.com/upbox-org/bitweather`, and let it install updates. Choose `bitweather-*.apk` if asked.

## First steps

1. Open the app and tap **Add widget**. If no button or widget appears, hold the home screen, choose Widgets, then bitweather.
2. Tap **Choose place**, type your city, tap **Search** or press Enter and pick a result. Until then the app shows Berlin.
3. Only with Breezy Weather: in **Settings** under **Breezy Weather access**, tap **Allow access**. Weather and place then come from Breezy, and a forecast day opens there.

On the widget, the clock opens the alarm, the date the calendar, the weather area or details **Settings**.

## Good to know

- On Android 8 to 11 the clock stands still in battery saver. To prevent that, choose **Don't optimise** for bitweather in battery optimisation.
- In battery saver, Android may delay weather updates. After 3 hours without one the widget shows **stale**.
- Weather updates run every 30 minutes and reload right after an app update.
- If Breezy Weather has no usable weather for a place, such as fewer than 5 forecast days with GeoSphere Austria, **Automatic: Breezy Weather, otherwise Open-Meteo** uses Open-Meteo; **Breezy Weather only** shows a message instead.

## Privacy

There is no account, no ads, no trackers and no Google services. The app asks for no location permission. Its permission list has one alarms and reminders entry, only for the widget clock. Weather data and settings stay on the phone.

| What is sent | When | To |
|---|---|---|
| Place coordinates | On refresh when Open-Meteo is used | `api.open-meteo.com` |
| Typed city name and device language | When you tap **Search** or press Enter | `geocoding-api.open-meteo.com` |

As with every web request, the server sees your IP address. With **Breezy Weather only**, the app sends no weather requests; only the city search sends anything, when you tap **Search** or press Enter.

## Make your own icon pack

You can make an icon pack without technical knowledge, also with an AI chat. A pack is a folder with `pack.json` and PNG pictures: 26 weather icons (16x16) and 13 small metric icons (8x8). Follow the guide with a copy-and-paste AI prompt: [docs/ICONPACK_HOWTO.md](docs/ICONPACK_HOWTO.md). Copy it to your phone and install it under **Icon pack** > **Choose folder…**. Exact rules: [docs/ICONPACK_FORMAT.md](docs/ICONPACK_FORMAT.md).

## Build it yourself

You need JDK 17 or 21 and `ANDROID_HOME` for an Android SDK with API 37 and build-tools 37.0.0.

```bash
git clone https://github.com/upbox-org/bitweather.git
cd bitweather
./gradlew assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`. See [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) for the full check.

## Report a problem

Open an [issue](https://github.com/upbox-org/bitweather/issues/new/choose) and fill in the bug report form.

## Licence and credits

bitweather is free software under the **GNU General Public License, version 3 or later** (`GPL-3.0-or-later`). See [LICENSE](LICENSE).

Bundled fonts are **Press Start 2P** by CodeMan38 / The Press Start 2P Project Authors, and **Micro 5** and **Jersey 15** by The Soft Type Project Authors, from [google/fonts](https://github.com/google/fonts) under the SIL Open Font License 1.1. Licence texts and test-only notices are in [licenses/README.md](licenses/README.md). Inspired by [Breezy Weather](https://github.com/breezy-weather/breezy-weather). Built with Android Open Source Project SDK, Kotlin and Gradle.
