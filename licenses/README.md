# Third-party licences

## Press Start 2P (placeholder font)

- Source: <https://github.com/google/fonts/tree/main/ofl/pressstart2p>
- File used: `PressStart2P-Regular.ttf` (in the app as
  `app/src/main/assets/fonts/press_start_2p.ttf`)
- Licence: SIL Open Font License, Version 1.1
- Licence text: `app/src/main/assets/fonts/PressStart2P-OFL.txt` next to the
  font file, identical copy [`PressStart2P-OFL.txt`](PressStart2P-OFL.txt),
  copied unchanged from the upstream `OFL.txt`.

The font is a third-party work distributed under the OFL 1.1; it is not covered
by the project's GPL-3.0-or-later licence. Pixelify Sans (used in 0.2.0) was
removed in 0.3.0 because its outlines failed the pixel-grid check. Silkscreen
and VT323 were evaluated for the 0.5.0 fixed font list and rejected because
they also failed the pixel-grid check (grid unit 1); they are not bundled.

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

Development-only scripts under `scripts/` use OSI-licensed tools installed
user-locally under `~/tools/fonttools-venv` (fontTools 4.69.1, MIT;
freetype-py 2.5.1, BSD-3-Clause, wrapping FreeType; Pillow 13.0.0, HPND;
Pillow for the existing placeholder icon generator). They are not packaged in
the APK.
