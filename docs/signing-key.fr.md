# La clé qui signe l'application

[English](signing-key.md) · Français

Android n'accepte une mise à jour que si elle est signée avec la même clé que la version installée. **Si la clé est perdue, plus aucune mise à jour n'est possible. Si elle est volée, quelqu'un peut publier une fausse mise à jour.** Ne l'envoyez jamais à personne, et ne la mettez jamais dans le dépôt.

## 1. Créer la clé

Dans un dossier hors du dépôt, avec un JDK 21 :

```bash
keytool -genkeypair -keystore tabbalia.keystore -storetype PKCS12 -alias tabbalia -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Tabbalia"
```

`keytool` demande un mot de passe : prenez-le long et unique, créé par un gestionnaire de mots de passe.

Notez ensuite l'empreinte SHA-256 du certificat, qui n'est pas secrète :

```bash
keytool -list -v -keystore tabbalia.keystore -alias tabbalia | grep -E 'SHA ?256:'
```

## 2. En garder deux copies

Le fichier `tabbalia.keystore` est déjà chiffré par le mot de passe. Rangez-le à deux endroits différents, par exemple une clé USB et un gestionnaire de mots de passe. Gardez le mot de passe à part de la clé USB.

Relancez la deuxième commande sur chaque copie : l'empreinte doit être la même.

## 3. Créer l'étape à valider à la main

Dans le dépôt GitHub, ouvrez **Settings**, **Environments**, puis **New environment**, et nommez-le `release`.

1. Cochez **Required reviewers** et ajoutez-vous.
2. Dans **Deployment branches and tags**, choisissez **Selected branches and tags** et ajoutez la règle de tag `v*`.

## 4. Confier la clé à cette étape

Toujours dans l'environnement `release`, ajoutez quatre secrets avec **Add environment secret** :

| Nom | Valeur |
| --- | --- |
| `KEYSTORE_BASE64` | envoyé par la commande ci-dessous |
| `KEYSTORE_PASSWORD` | le mot de passe |
| `KEY_ALIAS` | `tabbalia` |
| `KEY_PASSWORD` | le même mot de passe |

Envoyez la clé avec [`gh`](https://cli.github.com/), depuis le dossier où elle se trouve. Copier le texte à la main peut ajouter un caractère, comme le « % » que zsh affiche à la fin :

```bash
base64 -w0 tabbalia.keystore | gh secret set KEYSTORE_BASE64 --env release --repo khalil-tabbal/tabbalia
```

Ne les ajoutez pas dans les secrets du dépôt : toute la CI pourrait alors les lire.

À chaque version, GitHub attend votre accord avant de donner la clé à la CI.
