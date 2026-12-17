# Release guide (for Dennis)

This guide covers creating the release signing key, storing it in KeePassXC,
configuring GitHub Actions secrets, tagging a release and adding bitweather to
Obtainium. The workflow only reacts to a pushed `v*` tag and creates a **draft**
GitHub release; publishing the draft is a separate manual step.

Repository: `https://github.com/upbox-org/bitweather` (`upbox-org/bitweather`).

## 1. Create the release keystore (once)

Run this on your own machine, **outside the repository** (never commit the
keystore; `.gitignore` also ignores `*.jks` and `*.keystore`):

```bash
keytool -genkeypair -v \
  -keystore bitweather-release.jks \
  -storetype PKCS12 \
  -alias bitweather \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -dname "CN=upbox-org, OU=bitweather, O=upbox-org, C=DE"
```

What each option does:

- `-genkeypair` — generates a private key and a self-signed X.509 certificate.
  Android uses this key pair to sign release APKs.
- `-v` — verbose output while the key is generated.
- `-keystore bitweather-release.jks` — output file for the keystore. Keep this
  file private and backed up; every future update must be signed with the same
  key, otherwise Android refuses to install the update over an existing app.
- `-storetype PKCS12` — modern standard keystore format (JKS is legacy).
  `keytool` will ask for a **keystore password** (used for
  `BITWEATHER_KEYSTORE_PASSWORD`).
- `-alias bitweather` — name of the key/certificate entry inside the keystore
  (used for `BITWEATHER_KEY_ALIAS`). Any simple alias works as long as the value
  stored in GitHub matches.
- `-keyalg RSA -keysize 4096` — RSA key algorithm and key size (4096 bits is a
  strong, widely supported choice for APK signing).
- `-validity 10000` — certificate validity in days (about 27 years). Google
  Play requires keys valid past 2033; a long validity also keeps local/Obtainium
  installs working without certificate churn.
- `-dname "CN=upbox-org, OU=bitweather, O=upbox-org, C=DE"` — the certificate's
  distinguished name (common name, organizational unit, organization, country).
  It is public metadata shown with the certificate; adjust the values if you
  prefer, but keep them stable for future keys.

`keytool` also asks for a **key password** for the `bitweather` key
(`BITWEATHER_KEY_PASSWORD`). You can use the same value as the keystore password
or a different one; if you use different values, record both separately.

Optional check why the password is not in the command: passing passwords on the
command line leaves them in shell history and process listings, so let
`keytool` prompt for them.

## 2. Store everything in KeePassXC

Create a KeePassXC entry, for example **bitweather release signing**:

- **Username:** `bitweather` (or your GitHub account name)
- **Password:** the keystore password (`BITWEATHER_KEYSTORE_PASSWORD`)
- **Notes / custom protected fields:**
  - `BITWEATHER_KEY_ALIAS` = `bitweather`
  - `BITWEATHER_KEY_PASSWORD` = the key password
  - reminder that the keystore is attached and that losing it prevents updating
    the installed app/signature
- **Attachments:** attach `bitweather-release.jks` (KeePassXC stores attachments
  encrypted inside the database). Also keep an encrypted backup of the
  database/keystore somewhere safe.

For the base64 secret, create a base64 text file from the keystore:

```bash
# Linux
base64 -w0 bitweather-release.jks > bitweather-release.jks.b64
# macOS: base64 -i bitweather-release.jks -o bitweather-release.jks.b64
```

You can attach `bitweather-release.jks.b64` to the same KeePassXC entry or
regenerate it from the attached `.jks` whenever needed. Delete loose copies with
`rm -f bitweather-release.jks.b64` after setting the secret. Do not commit or
paste the keystore or its passwords into issues, chats or the repository.

## 3. Set the four GitHub Actions secrets

Authenticate the GitHub CLI once (`gh auth login`) and run these commands inside
the repository checkout (or add `-R upbox-org/bitweather` to each):

```bash
gh secret set BITWEATHER_KEYSTORE_BASE64 < bitweather-release.jks.b64
gh secret set BITWEATHER_KEYSTORE_PASSWORD
gh secret set BITWEATHER_KEY_ALIAS
gh secret set BITWEATHER_KEY_PASSWORD
```

What `gh secret set` does:

- It encrypts the value with the repository's public key and stores it as a
  GitHub Actions secret for `upbox-org/bitweather`; the value is not shown in
  workflow logs.
- `NAME < file` reads the base64 text file without echoing it.
- `gh secret set NAME` without a value prompts for the value interactively
  (input is hidden). Enter the keystore password, alias (`bitweather`) and key
  password when prompted.
- The four names must match the workflow and Gradle exactly:
  `BITWEATHER_KEYSTORE_BASE64`, `BITWEATHER_KEYSTORE_PASSWORD`,
  `BITWEATHER_KEY_ALIAS`, `BITWEATHER_KEY_PASSWORD`.
- Verify only the names with `gh secret list` (GitHub never reveals secret
  values). To replace a value, run the same `gh secret set` command again.

Local release builds use the same four environment variables. Export them in
your shell (for example with `export BITWEATHER_KEYSTORE_BASE64="$(base64 -w0 bitweather-release.jks)"`
and `export` for the other three) before running `./gradlew assembleRelease`.
Without all four variables a release build fails with a clear Gradle error; it
never falls back to the debug signing key. Debug builds and `scripts/check.sh`
do not need them.

## 4. Tag a release

Update `versionName`/`versionCode` in `app/build.gradle.kts` and add the matching
`## [<version>] - YYYY-MM-DD` section to `CHANGELOG.md` first. For 0.4.0 the
values are `versionName = "0.4.0"` and `versionCode = 4`.

```bash
git checkout main
git pull --ff-only
git status                      # must be clean
git tag -a v0.4.0 -m "bitweather 0.4.0"
git push origin v0.4.0
```

- An annotated tag (`-a`) records the release name/message; the tag name must
  start with `v` (`v0.4.0`) because `.github/workflows/release.yml` triggers
  only on pushed `v*` tags.
- Pushing the tag runs lint, unit tests and `assembleRelease`, copies the APK to
  `bitweather-0.4.0.apk`, extracts the `## [0.4.0]` section from `CHANGELOG.md`
  as release notes and creates a **draft** GitHub release with that APK attached.
- Open the repository's **Releases** page, review the draft notes and APK name,
  then publish the draft manually when satisfied. Do not force-push or recreate
  a published tag/version; bump the version for a new attempt.

## 5. Add the repository to Obtainium

Do this once on the Android phone after the first release is published (draft
releases are not visible to Obtainium):

1. Install Obtainium from its official source, open it and grant notification
   permission so it can report updates.
2. Tap **Add App** and paste the repository URL
   `https://github.com/upbox-org/bitweather`; Obtainium detects GitHub as the
   source. Tap **Add**.
3. In the app's settings, check the APK selection:
   - Keep releases/drafts filtered to published releases (do not include
     pre-releases/drafts).
   - Set the APK file name filter/regex to match
     `bitweather-<version>.apk`, for example
     `^bitweather-[0-9]+\.[0-9]+\.[0-9]+\.apk$` (or simply select the
     `bitweather-*.apk` asset). The workflow names the asset
     `bitweather-0.4.0.apk` so Obtainium can match it.
   - Optionally enable APK signature verification; updates must be signed with
     the same release keystore to install over an existing bitweather install.
4. Tap refresh/check for updates. Obtainium will download the APK from the
   published GitHub release and offer the installation.

## What the workflow does not do

- It does not publish the release automatically; it creates a draft.
- It does not run on branches, pull requests or manual dispatch; only a pushed
  `v*` tag triggers it.
- It does not store secrets in the repository; all signing material comes from
  the four GitHub Actions secrets above.
