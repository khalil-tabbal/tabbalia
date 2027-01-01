# The key that signs the app

English · [Français](signing-key.fr.md)

Android only accepts an update signed with the same key as the installed version. **If the key is lost, no update is possible any more. If it is stolen, someone can publish a fake update.** Never send it to anyone, and never put it in the repository.

## 1. Create the key

In a folder outside the repository, with JDK 21:

```bash
keytool -genkeypair -keystore tabbalia.keystore -storetype PKCS12 -alias tabbalia -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Tabbalia"
```

`keytool` asks for a password: choose a long and unique one, made by a password manager.

Then write down the SHA-256 fingerprint of the certificate, which is not secret:

```bash
keytool -list -v -keystore tabbalia.keystore -alias tabbalia | grep -E 'SHA ?256:'
```

## 2. Keep two copies

The password already encrypts `tabbalia.keystore`. Store it in two different places, such as a USB stick and a password manager. Keep the password away from the USB stick.

Run the second command again on each copy: the fingerprint must be the same.

## 3. Create the step to approve by hand

In the GitHub repository, open **Settings**, **Environments**, then **New environment**, and name it `release`.

1. Tick **Required reviewers** and add yourself.
2. Under **Deployment branches and tags**, choose **Selected branches and tags** and add the tag rule `v*`.

## 4. Give the key to that step

Still in the `release` environment, add four secrets with **Add environment secret**:

| Name | Value |
| --- | --- |
| `KEYSTORE_BASE64` | sent by the command below |
| `KEYSTORE_PASSWORD` | the password |
| `KEY_ALIAS` | `tabbalia` |
| `KEY_PASSWORD` | the same password |

Send the key with [`gh`](https://cli.github.com/), from the folder that holds it. Copying the text by hand can add a character, such as the `%` that zsh prints at the end:

```bash
base64 -w0 tabbalia.keystore | gh secret set KEYSTORE_BASE64 --env release --repo khalil-tabbal/tabbalia
```

Do not add them as repository secrets: every CI job could then read them.

For each version, GitHub waits for your approval before giving the key to CI.
