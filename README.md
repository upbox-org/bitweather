# <img src="docs/images/app-icon.png" width="64" height="64" alt=""> bitweather

A free and open-source Android home-screen widget with clock and weather in pixel-art style. The app that comes with it is only there to set up the widget.

![Weather widget on a real phone at 14:06 with date Thu, 31 Dec, Berlin 8 degrees, detail row and five day forecast in font Jersey 15](docs/images/phone-widget.png)

*On a real phone, with the font Jersey 15. The small dots are stars in the wallpaper.*

## What it does

- Shows the clock, the date, the current weather, a row of details and a forecast for 3 to 5 days in one widget.
- Takes the weather from Breezy Weather if you use it, otherwise from Open-Meteo. You need no account.
- A tap on the clock opens your alarm, a tap on the date your calendar. A tap on the weather opens Breezy Weather at the right place or day. Without Breezy Weather, or with the source set to **Open-Meteo only**, it opens the weather map of Open-Meteo in your browser.
- Speaks English and German and works with screen readers.

## Make it yours

You change all of this in **Settings**. A live preview shows how the widget will look.

### Fonts and colours

<p><img src="docs/images/phone-press-start-2p.png" width="410" alt="Weather widget in font Press Start 2P at 18:38 with date Wed, 30 Dec, Berlin 8 degrees, detail row and five day forecast"> <img src="docs/images/phone-micro5.png" width="410" alt="Weather widget in font Micro 5 at 18:38 with date Wed, 30 Dec, Berlin 8 degrees, detail row and five day forecast"></p>

*Press Start 2P and Micro 5. The first picture shows Jersey 15.*

There are nine pixel fonts: Press Start 2P, Micro 5, Jersey 15, Pixeloid Sans, ProggyClean, Monocraft, Scientifica, Tiny5 and Ark Pixel 10. You can pick any text colour and add an outline or a shadow, so the text stays readable on your wallpaper.

### Text size and date

<p><img src="docs/images/phone-large.png" width="410" alt="Weather widget with Text size Large at 14:06 with date Thu, 31 Dec, Berlin 8 degrees, detail row and five day forecast in font Jersey 15"> <img src="docs/images/phone-date.png" width="410" alt="Weather widget with the long date Thursday, 31.12.2026 at 14:07, Berlin 8 degrees, detail row and five day forecast in font Jersey 15"></p>

*Text size Large, and the long date.*

**Text size** has three steps: Compact, Standard and Large. The date has six formats. With **Custom** you write your own, for example `dddd, dd. mmm`.

### Icon packs

![Light, one colour and Dark, one colour icon packs in two weather widgets on drawn dawn and day skies](docs/images/styles.png)

*The packs "Light, one colour" and "Dark, one colour". The pictures above show the colour pack.*

Four icon packs are included, and you can [make your own](#make-your-own-icon-pack), also with larger weather drawings in format v2.

### Weather source, rows and units

<img src="docs/images/settings.png" width="360" alt="Settings screen with the live preview on top, weather source, Breezy Weather access, place for Open-Meteo and search for a city">

*Settings with the live preview on top.*

You also choose the weather source and the place, hide rows, pick the values in the detail row, and change units and the time format.

## Installation

Android 8.0 or newer is required. There is no Google Play listing.

- **GitHub Releases:** open the [Releases page](https://github.com/upbox-org/bitweather/releases/latest) and download the latest `bitweather-<version>.apk`. Open the file on your phone and confirm the install.
- **Obtainium:** install [Obtainium](https://github.com/ImranR98/Obtainium) from its official source, add the repository URL `https://github.com/upbox-org/bitweather`, and let it download and install updates. Choose the `bitweather-*.apk` asset if it asks.

SHA-256 fingerprint of the signing certificate: 06:2B:A0:8E:03:C8:E4:E9:FE:51:38:3B:99:70:01:09:C9:26:DF:BF:3F:64:94:B8:2A:0D:1C:F9:6D:FF:FE:5E

## First steps

1. Open the app and tap **Add widget**. When there is no such button or no widget appears: touch and hold the home screen, choose Widgets, then bitweather.
2. Tap **Choose place**, type your city, tap **Search** or press Enter and pick a result. Until then the app shows Berlin.
3. Only for people with Breezy Weather: **Settings**, then **Allow access**. From then on the weather and the place come from Breezy, and a tap on a forecast day opens that day there.

On the widget, a tap on the clock opens the alarm and a tap on the date the calendar. A tap on the weather opens your weather source. To change the widget, touch and hold it. Depending on your launcher, drag it to **Widget settings** or let go and tap the pencil. You can also open bitweather from the app list.

## Good to know

- On Android 8 to 11 the clock in the widget stands still while battery saver is on. To prevent that, open the battery optimisation list in the system settings and choose **Don't optimise** for bitweather.
- In battery saver, Android may delay weather updates. After 3 hours without an update the widget shows **stale**.
- Weather updates run every 30 minutes, and once right after an update of the app.
- With the default source, bitweather takes the weather from Open-Meteo whenever Breezy Weather has no usable weather for the place. This happens for example with GeoSphere Austria, which has fewer than 5 forecast days. With **Breezy Weather only** it shows a message instead.

## Privacy

There is no account, no ads, no trackers and no Google services. The app asks for no location permission. In its permission list you will find one for alarms and reminders; the app uses it only to keep the widget clock right. Weather data and settings stay on the phone.

| What is sent | When | To |
|---|---|---|
| Place coordinates | On refresh when Open-Meteo is used | `api.open-meteo.com` |
| Typed city name and device language | When you tap **Search** or press Enter | `geocoding-api.open-meteo.com` |
| Weather map section and chosen day | When you tap the weather without Breezy Weather or with the source **Open-Meteo only** | `maps.open-meteo.com` and the servers that page uses |

As with every web request, the server also sees your IP address. With Breezy Weather as the only source, the app sends no weather requests; only the city search sends anything, and only when you tap **Search** or press Enter.

## Make your own icon pack

You can make an icon pack without technical knowledge, also with an AI chat. A pack is a folder with a `pack.json` file and PNG pictures: 26 weather icons (16x16), 13 small metric icons (8x8) and optionally 26 larger weather icons in format v2. Follow the step-by-step guide with a copy-and-paste AI prompt: [docs/ICONPACK_HOWTO.md](docs/ICONPACK_HOWTO.md). Copy the folder to your phone and install it under **Icon pack** > **Choose folder…**. The exact rules are in [docs/ICONPACK_FORMAT.md](docs/ICONPACK_FORMAT.md).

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

The bundled fonts are **Press Start 2P** by CodeMan38 / The Press Start 2P Project Authors, **Micro 5** and **Jersey 15** by The Soft Type Project Authors, **Pixeloid Sans** by GGBotNet, **ProggyClean** by Tristan Grimmer, **Monocraft** by Idrees Hassan, **Scientifica** by Akshay Oppiliappan, **Tiny5** by The Tiny5 Project Authors and **Ark Pixel 10** by TakWolf. Press Start 2P, Micro 5 and Jersey 15 come from [google/fonts](https://github.com/google/fonts); the others come from their authors' official releases. All are under the SIL Open Font License 1.1, except ProggyClean under the MIT License. The built-in pixel icon pack is based on pixel icons by Syed Sarib under CC BY 4.0, modified; its moon shape traces a Lucide icon derived from Feather (MIT). The built-in colour pack is based on art by Riclmbr under CC0 1.0. Licence texts and test-only library notices are in [licenses/README.md](licenses/README.md). Inspired by [Breezy Weather](https://github.com/breezy-weather/breezy-weather). Built with the Android Open Source Project SDK, Kotlin and Gradle.
