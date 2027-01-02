# Tabbalia

[English](README.md) · Français

Application Android de rappels de médicaments, pensée pour les personnes âgées : de gros boutons, un seul appui pour confirmer une prise, aucun compte.

> Tabbalia aide à ne pas oublier. Elle ne remplace pas l'avis d'un médecin ou d'un pharmacien.

## Installer l'application

Téléchargez l'APK depuis les [versions publiées](https://github.com/khalil-tabbal/tabbalia/releases), puis suivez [docs/install.fr.md](docs/install.fr.md). Il faut Android 8 ou plus récent.

## Construire l'application

Il faut un JDK 21 et le SDK Android (API 37.2).

```bash
./gradlew detekt lintDebug testDebugUnitTest assembleDebug
```

L'APK se trouve ensuite dans `app/build/outputs/apk/debug/`.

## Essayer l'alarme

`scripts/alarm-trial.sh` vérifie l'alarme sur un téléphone simulé, sous Android 8, 12 et 16 : écran verrouillé, application fermée et veille prolongée (Doze), redémarrage sans saisir le code, mise à jour, changement de fuseau, et une heure sans réponse. `scripts/family-trial.sh` y vérifie ensuite le suivi familial, avec le vrai serveur. La CI lance les deux à chaque pull request. Ne pas les utiliser sur un vrai téléphone : ils en changent l'heure et le code.

## Serveur familial

[server/](server/README.fr.md) contient le serveur facultatif qui permet à une famille de suivre les prises de chacun, chiffrées de téléphone à téléphone. Sans lui, l'application fonctionne seule.

## Sécurité

[SECURITY.md](SECURITY.md) (en anglais) explique comment vérifier un téléchargement, signaler une faille en privé, et ce que l'application fait de vos données.

## Contribuer

1. Chaque fonctionnalité a son ticket.
2. Une branche et une pull request par ticket, avec `Closes #numéro`.
3. Le code, les commentaires et les tests sont en anglais. Les textes vus par l'utilisateur sont en français, dans `app/src/main/res/values`.
4. Un changement visible ajoute sa ligne dans [CHANGELOG.md](CHANGELOG.md), sous « Non publié » (Ajouté, Modifié, Obsolète, Supprimé, Corrigé ou Sécurité). Un changement qui casse l'existant commence par « **Incompatible :** ».
5. Les commits et le titre de la pull request sont en anglais et suivent [Conventional Commits 1.0.0](https://www.conventionalcommits.org/fr/v1.0.0/). La CI vérifie leur format avec commitlint.
6. Dans `.github/workflows`, chaque action est figée sur un commit, avec sa version en commentaire. La CI y cherche les failles avec [zizmor](https://docs.zizmor.sh/) ; pour le lancer soi-même : `uvx zizmor .github`.
7. [detekt](https://detekt.dev/) cherche les erreurs dans le code Kotlin. Les exceptions vont dans `detekt.yml`, avec leur raison.
8. `./gradlew koverHtmlReportDebug` montre le code qu'aucun test n'exécute, dans `app/build/reports/kover/`. La CI garde le même rapport. Le service et l'écran de l'alarme sont vérifiés par l'essai d'alarme.
9. [Renovate](https://docs.renovatebot.com/) propose les mises à jour des bibliothèques et des actions, selon `renovate.json`. Une personne les relit et les fusionne.
10. [MobSF](https://github.com/MobSF/Mobile-Security-Framework-MobSF) analyse l'application dans la CI, et un test fige la liste des autorisations Android.
11. La CI (detekt, lint, tests, construction de l'APK) doit être verte avant de fusionner.

Exemples de commits :

```text
feat(alarm): let the user pick a music file
fix(history): show doses taken after midnight on the right day
docs: explain how to build the app
```

Les types courants sont `feat` (nouveauté), `fix` (correction), `docs`, `test`, `refactor`, `ci` et `build`. Un `!` avant les deux-points signale un changement incompatible.

## Publier une version

1. Dans `CHANGELOG.md`, renommer « Non publié » avec le numéro et la date (`## [X.Y.Z] - AAAA-MM-JJ`), adapter les liens du bas, puis remettre une section « Non publié » vide au-dessus.
2. Poser le tag `vX.Y.Z` : il construit l'APK signé et crée un brouillon de version, avec le texte du journal comme annonce.

La clé de signature se trouve dans l'environnement `release` du dépôt, que le propriétaire valide à la main : voir [docs/signing-key.fr.md](docs/signing-key.fr.md).

## Licence

Copyright © 2026-2027 Khalil Tabbal. Le code est sous [licence publique générale GNU, version 3](LICENSE) (`GPL-3.0-only`) : vous pouvez l'utiliser, le modifier et le partager, et une version modifiée que vous distribuez doit rester sous la même licence.

Les musiques et la police gardent leurs propres licences, indiquées dans [`app/src/main/assets/licenses`](app/src/main/assets/licenses).
