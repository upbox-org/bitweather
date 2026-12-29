# Release guide (for the maintainer)

Repository: <https://github.com/upbox-org/bitweather>. Pushing a `v*` tag runs
the release workflow and creates a **draft** GitHub release; publishing is a
manual step. Never commit the keystore, its base64 or the passwords
(`.gitignore` ignores `*.jks` and `*.keystore`).

## 1. Create the release key (once)

Run this on your own machine, outside the repository:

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

`keytool` asks twice for the keystore password. Use a strong password of at
least 20 characters and keep it in KeePassXC. PKCS12 keystores have no separate
key password: the key uses the same password as the keystore. If both are not
the same, the Gradle signing check fails. Keep the file backed up; every future
update must be signed with this key, otherwise Android refuses to install it
over an existing bitweather install.

## 2. Store the key safely

Put the keystore in KeePassXC (attach `bitweather-release.jks`) and keep an
encrypted backup. Create the base64 text once:

```bash
base64 -w0 bitweather-release.jks > bitweather-release.jks.b64
```

Attach `bitweather-release.jks.b64` to the same KeePassXC entry or regenerate
it from the attached keystore.

Before deleting any loose copies, verify the KeePassXC backup: export the
attached `bitweather-release.jks` from KeePassXC to a **new** file named
`bitweather-release-restored.jks`. Compare both files byte for byte first;
both SHA-256 hashes must be identical:

```bash
sha256sum bitweather-release.jks bitweather-release-restored.jks
```

Then compare the key details with the loose original (enter the keystore
password at each `keytool` prompt):

```bash
keytool -list -v -keystore bitweather-release.jks -alias bitweather \
  | grep -E 'Alias name:|Entry type:|SHA256:' > original-fp.txt
keytool -list -v -keystore bitweather-release-restored.jks -alias bitweather \
  | grep -E 'Alias name:|Entry type:|SHA256:' > restored-fp.txt
diff -u original-fp.txt restored-fp.txt
```

Both files must have the same SHA-256 file hash, the same
`Alias name: bitweather`, the same `Entry type: PrivateKeyEntry` and the same
`SHA256:` certificate fingerprint line; `diff` must print nothing and exit 0.
Only after this check passes **and** the four secrets are set, delete the loose
files:

```bash
rm -f bitweather-release.jks bitweather-release.jks.b64 \
  bitweather-release-restored.jks original-fp.txt restored-fp.txt
```

Keep `bitweather-release.jks` attached in KeePassXC.

## 3. Set the four GitHub Actions secrets

With the GitHub CLI:

```bash
REPO=upbox-org/bitweather
gh auth login
gh secret set BITWEATHER_KEYSTORE_BASE64 --repo "$REPO" < bitweather-release.jks.b64
gh secret set BITWEATHER_KEYSTORE_PASSWORD --repo "$REPO"
gh secret set BITWEATHER_KEY_ALIAS --repo "$REPO"          # enter: bitweather
gh secret set BITWEATHER_KEY_PASSWORD --repo "$REPO"       # same value as BITWEATHER_KEYSTORE_PASSWORD (PKCS12)
gh secret list --repo "$REPO"                              # check the four names only
```

Send secret values on standard input (as shown for the base64 file, or let
`gh secret set` prompt for the value). Never pass a secret value as a command
argument, where it would show up in the process list. Without `gh`, use the
repository web page: **Settings** → **Secrets and variables** → **Actions** →
**New repository secret**. Add the four names:

| Name | Value |
| --- | --- |
| `BITWEATHER_KEYSTORE_BASE64` | full contents of `bitweather-release.jks.b64` |
| `BITWEATHER_KEYSTORE_PASSWORD` | keystore password |
| `BITWEATHER_KEY_ALIAS` | `bitweather` |
| `BITWEATHER_KEY_PASSWORD` | same value as `BITWEATHER_KEYSTORE_PASSWORD` (PKCS12) |

- `BITWEATHER_KEYSTORE_PASSWORD` and `BITWEATHER_KEY_PASSWORD` must contain
  the same value for a PKCS12 keystore.
- Never paste secret values into issues, chats or the repository.

Local release builds use the same four environment variables:
`export` them before `./gradlew --no-daemon assembleRelease`. A missing or
wrong value fails with a clear error and never falls back to debug signing.
The workflow runs `./gradlew --no-daemon lint testDebugUnitTest` without the
secrets first, then `./gradlew --no-daemon assembleRelease` with the four
secrets.

## 4. Change version and changelog

- Update `versionName` and `versionCode` in `app/build.gradle.kts` (currently
  `0.9.0` / `12`). `versionCode` must be higher than in the previous `v*` tag.
- Add a `## [<version>] - YYYY-MM-DD` section to `CHANGELOG.md`; it must be
  non-empty because the workflow uses it as the release notes. Replace
  `unreleased` in the heading with the release date before tagging; the release
  workflow rejects a tag while the section is still marked `unreleased`.
- Commit and push to `main`. Run `bash scripts/check.sh` locally if you want
  the full quality gate before tagging.

## 5. Tag the release

```bash
VERSION=0.9.0        # must equal versionName and have the form vX.Y.Z
git checkout main
git pull --ff-only
git status           # must be clean
git tag -a "v${VERSION}" -m "bitweather ${VERSION}"
git push origin "v${VERSION}"
```

The tag must be `v<versionName>`. The workflow checks the tag against
`versionName`, the dated `CHANGELOG.md` section and `versionCode` against the
previous `v*` tag, then runs lint, unit tests and `assembleRelease` with the
four secrets. It names the APK `bitweather-<version>.apk`, extracts the
matching `CHANGELOG.md` section and creates a draft GitHub release. If something
fails, fix it and bump the version for a new tag; do not reuse a published
tag/version.

## 6. Check the draft

Open the repository's **Releases** page and review the draft: title
`bitweather <version>`, asset `bitweather-<version>.apk`, and release notes
from `CHANGELOG.md`. Before publishing, check the downloaded APK with Android
build-tools on your `PATH`:

```bash
aapt2 dump badging bitweather-0.9.0.apk | grep -E "^package:|^application-debuggable"
apksigner verify --print-certs bitweather-0.9.0.apk
```

The package must be `org.upbox.weatherwidget`, `versionName` and `versionCode`
must match `app/build.gradle.kts`, `application-debuggable` must not appear,
and the `apksigner` certificate SHA-256 digest must equal the certificate
fingerprint shown by `keytool`. Draft releases are not visible to Obtainium.
If something is wrong, fix it and bump the version for a new tag; do not
publish a broken draft.

## 7. Publish the release

Publish the draft manually on the Releases page. Keep the published tag; do
not move, force-push or recreate it. Future versions must use a higher
`versionCode` and a new tag.

## 8. Add to Obtainium and install on the phone

1. Install Obtainium from its official source and grant notification
   permission.
2. Tap **Add App**, paste `https://github.com/upbox-org/bitweather`, and add it.
3. In the app's settings keep drafts/pre-releases excluded, set the APK asset
   filter to `^bitweather-[0-9]+\.[0-9]+\.[0-9]+\.apk$` (or select the
   `bitweather-*.apk` asset), and optionally enable APK signature verification.
4. **If a debug build is installed on the phone, uninstall it first.** Android
   refuses to install the release APK over a differently signed debug build.
   Uninstalling removes app data, so the debug build's settings and placed
   widget are lost; reconfigure settings and add the widget again after the
   first release install.
5. Tap refresh/check for updates in Obtainium and install the published
   release. Future updates signed with the same key install over it and keep
   settings and widgets.
