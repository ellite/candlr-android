<div align="center">
  <img src="images/symbol.png" alt="Candlr Logo" width="120" />
  <h1>Candlr for Android</h1>
  <p>The native Android app for Candlr, the open-source, self-hosted birthday calendar.</p>

  [![Stars](https://img.shields.io/github/stars/ellite/candlr-android?style=flat-square)](https://github.com/ellite/candlr-android/stargazers)
  [![Latest Release](https://img.shields.io/github/v/release/ellite/candlr-android?style=flat-square)](https://github.com/ellite/candlr-android/releases/latest)
  [![Build](https://github.com/ellite/candlr-android/actions/workflows/release.yml/badge.svg)](https://github.com/ellite/candlr-android/actions/workflows/release.yml)
  [![License](https://img.shields.io/github/license/ellite/candlr-android?style=flat-square)](LICENSE.md)
  [![GitHub Sponsors](https://img.shields.io/github/sponsors/ellite?style=flat-square)](https://github.com/sponsors/ellite)
</div>

---

Candlr for Android keeps track of everyone's birthdays in one place, so you never miss one again. It is a native app written in Kotlin with Jetpack Compose and Material 3, not a wrapper around the website. Connect it to your own [Candlr](https://github.com/ellite/candlr) server, or use it standalone with everything stored on the device and no server needed.

## Table of Contents

- [Features](#features)
- [Getting the App](#getting-the-app)
- [Modes](#modes)
  - [Connected](#connected)
  - [Standalone](#standalone)
- [Screenshots](#screenshots)
- [Development](#development)
- [Contributing](#contributing)
- [Contributors](#contributors)
- [Third-party components](#third-party-components)
- [License](#license)

## Features

- **Birthdays, anniversaries and your own event types**: each card can hold several dates (a birthday and a wedding anniversary on the same card, for example). Add a photo from the picker or a pasted image URL, then pan, zoom and crop it before saving. Notes support Markdown. The year is optional.
- **Custom event types with any cadence**: every year, every month, every 37 days, every 4 weeks or every 5 years. Reminders, the calendar and the iCalendar export all follow it.
- **Dashboard, Events and Calendar**: Today, the last 7 days and the next 30 days at a glance, with search, sorting, a month calendar with day details, and bulk actions to delete cards or change their event type and reminders.
- **Device reminders**: the phone notifies you on the day itself, at the time you choose. Opt-in, and off by default.
- **Import and export**: CSV, JSON and vCard (`.vcf`) imports merge into what you already have, so importing the same file twice changes nothing. CSV, JSON and iCalendar (`.ics`) exports. Photos are not included, as on the web.
- **Sharing**: share a card with another user of your server, accept or decline cards shared with you, and share or subscribe to the calendar with a read-only link or an iCalendar feed (connected).
- **Account features** (connected): password changes, two-factor authentication with recovery codes, connected devices, notification channels with a test button, CardDAV address book sync and user management.
- **Sign-in as on the web** (connected): password login, registration where the server allows it, two-factor codes, password reset, and single sign-on through your system browser. The password is never stored, and credentials are encrypted with the Android Keystore.
- **Appearance**: Material 3 Expressive with the Candlr coral palette, light and dark themes, optional wallpaper colours and a themed launcher icon.
- **Languages**: English, German, Spanish, French, Italian and European Portuguese, chosen in the app, independently of the server account language.
- **Offline reading** (connected): the last confirmed data stays available under an offline banner, and changes need a connection.

## Getting the App

<a href="https://play.google.com/store/apps/details?id=com.candlr.android"><img src="https://play.google.com/intl/en_us/badges/static/images/badges/en_badge_web_generic.png" alt="Get it on Google Play" height="80"></a>
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.candlr.android%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fellite%2Fcandlr-android%22%2C%22author%22%3A%22ellite%22%2C%22name%22%3A%22Candlr%22%7D"><img src="images/badge_obtainium.png" alt="Get it on Obtainium" height="80"></a>

<sub>Google Play and the Google Play logo are trademarks of Google LLC.</sub>

Or get updates straight from GitHub with [Obtainium](https://github.com/ImranR98/Obtainium), or download the APK from the [latest release](https://github.com/ellite/candlr-android/releases/latest) and install it. The GitHub APK is signed with a different key than the Google Play version, so the two cannot update each other: pick one source.

Needs Android 8.0 (API 26) or newer. You can also build it yourself, see [Development](#development).

## Modes

On first launch you choose how to use the app. Switching later never overwrites what is on the device: standalone data and each server account's data are kept apart.

### Connected

You need a Candlr server (2.8.0 or newer) and its public address. Connecting is done in steps: the server address (and any custom headers, kept encrypted and sent only to that server), then the sign-in. Single sign-on opens the system browser and asks you to approve the code shown in the app.

The app gets its own revocable session, which you can revoke from the web settings. Server data is cached separately for each server and account, and cloud backup and device transfer are excluded for the app's private files.

### Standalone

Cards, event types and cropped photos live in the app's private storage. No account or server is needed, and nothing leaves the device. Moving to a server is done by exporting and importing.

## Screenshots

<img src="screenshots/candlr-dashboard-light.webp" alt="Dashboard" width="300">

<details>
<summary>View more screenshots</summary>

<img src="screenshots/candlr-dashboard-dark.webp" alt="Dashboard dark" width="300">

<img src="screenshots/candlr-events-light.webp" alt="Events light" width="300"> <img src="screenshots/candlr-events-dark.webp" alt="Events dark" width="300">

<img src="screenshots/candlr-card-light.webp" alt="Card light" width="300"> <img src="screenshots/candlr-card-dark.webp" alt="Card dark" width="300">

<img src="screenshots/candlr-calendar-light.webp" alt="Calendar light" width="300"> <img src="screenshots/candlr-calendar-dark.webp" alt="Calendar dark" width="300">

<img src="screenshots/candlr-welcome-light.webp" alt="Welcome light" width="300"> <img src="screenshots/candlr-welcome-dark.webp" alt="Welcome dark" width="300">

</details>

## Development

<details>
<summary>View instructions</summary>

### Requirements

- [Docker](https://docs.docker.com/get-docker/). The Android SDK, JDK and emulator all live in the build image.

### Build

Everything builds in a container, no local Android SDK needed:

```bash
docker build -t candlr-android-build -f dev/Dockerfile dev
dev/run.sh ./gradlew :core:test :app:assembleDebug :app:lintDebug
```

The debug APK is written to `app/build/outputs/apk/debug/`. Keep `.cache/android/debug.keystore`: it is the app's own development signing key, and losing it means a new build can only be installed over the old one after uninstalling it, which deletes its data.

The code is split in two modules: `core` is plain Kotlin (models, recurrence, transfers and iCalendar, with the JVM tests) and `app` is the Compose UI, private storage, HTTP sessions and reminders.

### Tests

The recurrence fixtures in `core/src/test/resources/calendar.tsv` were generated from Candlr's own Python date logic, so the app and the server agree. Regenerate them with `dev/calendar-fixtures.py` when the server's rules change.

### Releases

Pushing a version tag builds a signed APK and publishes it as a GitHub Release (`.github/workflows/release.yml`). The tag must match `versionName` in `app/build.gradle.kts`:

```bash
git tag v1.1.1 && git push origin v1.1.1
```

The workflow needs these repository secrets: `RELEASE_KEYSTORE_BASE64` (the keystore, base64), `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` and `RELEASE_KEY_PASSWORD`.

### Emulator and phone

To try it in a headless emulator (needs KVM), see `dev/emulator.sh`. To install the debug build on a phone with wireless debugging, once it has been paired with the build container, see `dev/phone.sh`.

</details>

## Contributing

Contributions are welcome, whether it's a bug report, a feature request, or a pull request.

- **Issues**: open an issue for bugs, questions, or feature ideas.
- **Pull Requests**: fork the repo, create a branch, and submit a PR. Please follow the existing code style.

Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/): `feat:`, `fix:`, `chore:`.

Translations live in `app/src/main/assets/i18n/*.json`, keyed by the English string. To add a language, copy one of the files and translate every value.

## Contributors

<a href="https://github.com/ellite/candlr-android/graphs/contributors">
  <img src="https://contrib.rocks/image?repo=ellite/candlr-android" />
</a>

## Third-party components

Kotlin, AndroidX, Jetpack Compose, Material 3 and Material Symbols icons: Apache 2.0. [Markwon](https://github.com/noties/Markwon) core and linkify: Apache 2.0, using CommonMark's BSD license. It renders Markdown as native text spans. No WebView is used for application screens.

## License

This project is licensed under the [GNU General Public License v3.0](LICENSE.md) - see the [LICENSE.md](LICENSE.md) file for details.
