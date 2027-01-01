# Security

## Report a vulnerability

Please do not open a public issue. Use [Report a vulnerability](https://github.com/khalil-tabbal/tabbalia/security/advisories/new) instead: only the maintainer can read it. Reports in English or French are welcome.

Only the latest version gets fixes.

## Check a download

Each release lists the SHA-256 fingerprint of its APK. Compare it with the file you downloaded:

```bash
sha256sum tabbalia-X.Y.Z.apk
```

## What the app does with your data

- Doses, times and settings stay on the phone. The app has no Internet permission, so it cannot send them.
- They are left out of Android cloud backups.
- To ring after a reboot, the app must read its data before the PIN is entered. This data is encrypted, but not tied to the PIN. We accept this because a missed alarm is worse. **Protect the phone with a PIN.**
