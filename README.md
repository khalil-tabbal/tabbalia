# Tabbalia

Application Android de rappels de médicaments, pensée pour les personnes âgées : de gros boutons, un seul appui pour confirmer une prise, aucun compte.

> Tabbalia aide à ne pas oublier. Elle ne remplace pas l'avis d'un médecin ou d'un pharmacien.

## Construire l'application

Il faut un JDK 21 et le SDK Android (API 37.2).

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
```

L'APK se trouve ensuite dans `app/build/outputs/apk/debug/`.

## Essayer l'alarme

`scripts/essai-alarme.sh` vérifie l'alarme sur un téléphone simulé : écran verrouillé, application fermée, puis après un redémarrage sans saisir le code. La CI le lance à chaque pull request. Ne pas l'utiliser sur un vrai téléphone : il en change l'heure et le code.

## Contribuer

1. Chaque fonctionnalité a son ticket.
2. Une branche et une pull request par ticket, avec `Closes #numéro`.
3. Un changement visible ajoute sa ligne dans [CHANGELOG.md](CHANGELOG.md), sous « Non publié » (Ajouté, Modifié, Obsolète, Supprimé, Corrigé ou Sécurité). Un changement qui casse l'existant commence par « **Incompatible :** ».
4. La CI (lint, tests, construction de l'APK) doit être verte avant de fusionner.

## Publier une version

1. Dans `CHANGELOG.md`, renommer « Non publié » avec le numéro et la date (`## [X.Y.Z] - AAAA-MM-JJ`), adapter les liens du bas, puis remettre une section « Non publié » vide au-dessus.
2. Poser le tag `vX.Y.Z` : il construit l'APK signé et crée un brouillon de version, avec le texte du journal comme annonce.

Les secrets à définir dans le dépôt : `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
