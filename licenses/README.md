# Third-party licences

## Pixelify Sans

- Source: <https://github.com/google/fonts/tree/main/ofl/pixelifysans>
- Upstream: <https://github.com/eifetx/Pixelify-Sans>
- Files used: `PixelifySans[wght].ttf` (in the app as
  `app/src/main/res/font/pixelify_sans.ttf`)
- Licence: SIL Open Font License, Version 1.1
- Licence text: [`PixelifySans-OFL.txt`](PixelifySans-OFL.txt), copied
  unchanged from the upstream `OFL.txt`.

The font is a third-party work distributed under the OFL 1.1; it is not covered
by the project's GPL-3.0-or-later licence.

## Robolectric (test dependency only)

- Source: <https://github.com/robolectric/robolectric>
- Version: 4.16 (`testImplementation` in `app/build.gradle.kts`; not packaged
  into the APK)
- Licence: MIT License, with portions under Apache License 2.0
- Licence text: [`Robolectric-LICENSE.txt`](Robolectric-LICENSE.txt), copied
  from the upstream `LICENSE` file at tag `robolectric-4.16`.

## Other test-only transitive dependencies

Robolectric and the Android Gradle plugin resolve their own open-source test
libraries (for example ASM, Guava, JUnit, kotlinx, AndroidX test/annotation
artifacts) from Maven Central/Google Maven. They are compile/test tooling
only and are not part of the distributed APK. The runtime dependencies are
limited to Kotlin stdlib, OkHttp, kotlinx.serialization and AndroidX
WorkManager, all Apache-2.0 licensed.
