# Security

## Report a vulnerability

Please do not open a public issue. Use [Report a vulnerability](https://github.com/khalil-tabbal/tabbalia/security/advisories/new) instead: only the maintainer can read it. Reports in English or French are welcome.

Only the latest version gets fixes.

## Check a download

Each release lists the SHA-256 fingerprint of its APK. Compare it with the file you downloaded:

```bash
sha256sum tabbalia-X.Y.Z.apk
```

Every release is signed with the same key. With `apksigner`, from the Android SDK build tools, check that the certificate is ours:

```bash
apksigner verify --print-certs tabbalia-X.Y.Z.apk
```

Certificate SHA-256 digest:

```text
b98f93168da41cb4e354668b0b25993995ad917203a3723063b302379fe298f1
```

## What the app does with your data

- Without a family, doses, times and settings stay on the phone, and the app contacts nobody. It has the Internet permission for family tracking only.
- In a family, the other phones receive the doses of yesterday, today and the week ahead, encrypted from phone to phone. The server passes them on and cannot read them. [How it works, and its limits](docs/family-tracking.md).
- They are left out of Android cloud backups.
- To ring after a reboot, the app must read its data before the PIN is entered. This data is encrypted, but not tied to the PIN. We accept this because a missed alarm is worse. The keys of the family are kept with this data. **Protect the phone with a PIN, and remove a lost phone from the family.**
