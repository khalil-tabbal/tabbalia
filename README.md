# Tabbalia

English · [Français](README.fr.md)

An Android medicine reminder designed for older people: big buttons, one tap to confirm a dose, no account. The app is in French for now.

> Tabbalia helps you remember. It does not replace the advice of a doctor or pharmacist.

## Install the app

Download the APK from the [releases](https://github.com/khalil-tabbal/tabbalia/releases), then follow [docs/install.md](docs/install.md). It works on Android 8 and later.

## Build the app

You need JDK 21 and the Android SDK (API 37.2).

```bash
./gradlew detekt lintDebug testDebugUnitTest assembleDebug
```

The APK is then in `app/build/outputs/apk/debug/`.

## Try the alarm

`scripts/alarm-trial.sh` checks the alarm on a simulated phone running Android 8, 12 and 16: locked screen with the app closed and the phone in Doze, reboot without entering the PIN, app update, time zone change, and an hour without an answer. `scripts/family-trial.sh` then checks family tracking there, with the real server. CI runs both on every pull request. Do not use them on a real phone: they change the clock and the PIN.

## Family server

[server/](server/README.md) holds the optional server that lets a family follow each other's doses, encrypted from phone to phone. Without it, the app works alone.

## Security

[SECURITY.md](SECURITY.md) explains how to check a download, how to report a vulnerability, and what the app does with your data.

## Contribute

1. Every feature has its own issue. Issues are in French.
2. One branch and one pull request per issue, with `Closes #number`.
3. Code, comments and tests are in English. Texts shown to users are in French and live in `app/src/main/res/values`.
4. A visible change adds a line to [CHANGELOG.md](CHANGELOG.md), which is in French, under "Non publié" (Ajouté, Modifié, Obsolète, Supprimé, Corrigé or Sécurité). A breaking change starts with "**Incompatible :**".
5. Commits and pull request titles are in English and follow [Conventional Commits 1.0.0](https://www.conventionalcommits.org/en/v1.0.0/). CI checks their format with commitlint.
6. In `.github/workflows`, every action is pinned to a commit, with its version in a comment. CI looks for vulnerabilities there with [zizmor](https://docs.zizmor.sh/); to run it yourself: `uvx zizmor .github`.
7. [detekt](https://detekt.dev/) looks for mistakes in the Kotlin code. Exceptions go in `detekt.yml`, with their reason.
8. `./gradlew koverHtmlReportDebug` shows the code that no test runs, in `app/build/reports/kover/`. CI keeps the same report. The alarm service and screen are checked by the alarm trial instead.
9. [Renovate](https://docs.renovatebot.com/) suggests library and action updates, following `renovate.json`. A person reviews and merges them.
10. [MobSF](https://github.com/MobSF/Mobile-Security-Framework-MobSF) analyses the app in CI, and a test freezes the list of Android permissions.
11. CI (detekt, lint, tests, APK build) must be green before merging.

Commit examples:

```text
feat(alarm): let the user pick a music file
fix(history): show doses taken after midnight on the right day
docs: explain how to build the app
```

Common types are `feat`, `fix`, `docs`, `test`, `refactor`, `ci` and `build`. A `!` before the colon marks a breaking change.

## Publish a version

1. In `CHANGELOG.md`, rename "Non publié" with the number and date (`## [X.Y.Z] - YYYY-MM-DD`), update the links at the bottom, then add an empty "Non publié" section above.
2. Push the `vX.Y.Z` tag: it builds the signed APK and drafts a release with the changelog text.

The signing key lives in the `release` environment of the repository, which the owner approves by hand: see [docs/signing-key.md](docs/signing-key.md).

## Licence

Copyright © 2026-2027 Khalil Tabbal. The code is under the [GNU General Public License, version 3](LICENSE) (`GPL-3.0-only`): you may use, change and share it, and a modified version that you distribute must stay under the same licence.

The music and the font keep their own licences, listed in [`app/src/main/assets/licenses`](app/src/main/assets/licenses).
