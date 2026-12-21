# Third-party licences

## Checked pixel fonts

All bundled fonts are third-party works distributed under the SIL Open Font
License 1.1; they are not covered by the project's GPL-3.0-or-later licence.
Each licence text is copied unchanged from the upstream `OFL.txt` into
`app/src/main/assets/fonts/` next to its font, with an identical copy here.

### Press Start 2P (default)

- Source: <https://github.com/google/fonts/tree/main/ofl/pressstart2p>
- File used: `PressStart2P-Regular.ttf` (in the app as
  `app/src/main/assets/fonts/press_start_2p.ttf`)
- Licence text: `app/src/main/assets/fonts/PressStart2P-OFL.txt` next to the
  font file, identical copy [`PressStart2P-OFL.txt`](PressStart2P-OFL.txt).
- `unitsPerEm = 1000`, `gridUnit = 125`, `nativePx = 8`, monospace.

### Micro 5

- Source: <https://github.com/google/fonts/tree/main/ofl/micro5>
- File used: `Micro5-Regular.ttf` (in the app as
  `app/src/main/assets/fonts/micro5.ttf`)
- Licence text: `app/src/main/assets/fonts/Micro5-OFL.txt` next to the font
  file, identical copy [`Micro5-OFL.txt`](Micro5-OFL.txt).
- `unitsPerEm = 1650`, `gridUnit = 150`, `nativePx = 11`, proportional.

### Jersey 15

- Source: <https://github.com/google/fonts/tree/main/ofl/jersey15>
- File used: `Jersey15-Regular.ttf` (in the app as
  `app/src/main/assets/fonts/jersey15.ttf`)
- Licence text: `app/src/main/assets/fonts/Jersey15-OFL.txt` next to the font
  file, identical copy [`Jersey15-OFL.txt`](Jersey15-OFL.txt).
- `unitsPerEm = 1350`, `gridUnit = 50`, `nativePx = 27`, proportional.

Pixelify Sans (used in 0.2.0) was removed in 0.3.0 because its outlines failed
the pixel-grid check. Silkscreen and VT323 were evaluated for the 0.5.0 fixed
font list and rejected because they also failed the pixel-grid check (grid unit
1); they are not bundled. Micro 5 and Jersey 15 were added to the fixed list in
0.7.0 after passing both the grid and render checks.

## Robolectric (test dependency only)

- Source: <https://github.com/robolectric/robolectric>
- Version: 4.16 (`testImplementation` in `app/build.gradle.kts`; not packaged
  into the APK)
- Licence: MIT License, with portions under Apache License 2.0
- Licence text: [`Robolectric-LICENSE.txt`](Robolectric-LICENSE.txt), copied
  from the upstream `LICENSE` file at tag `robolectric-4.16`.

## Roborazzi (test dependency only)

- Source: <https://github.com/takahirom/roborazzi>
- Version: 1.82.0 (`testImplementation` in `app/build.gradle.kts`; not packaged
  into the APK)
- Licence: Apache License 2.0
- Licence text: [`Roborazzi-LICENSE.txt`](Roborazzi-LICENSE.txt)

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
