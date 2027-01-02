# Journal des versions

Tous les changements visibles de Tabbalia sont notés ici, pour les personnes qui utilisent l'application.

Le format suit [Keep a Changelog 2.0.0](https://keepachangelog.com/en/2.0.0/), et les numéros suivent le [versionnage sémantique](https://semver.org/lang/fr/). Les versions 0.x sont des versions d'essai ; la première version publique sera la 1.0.0.

## [Non publié]

### Ajouté

- Famille, au choix : chaque proche voit les prises du jour des autres, et peut être prévenu d'un oubli. Il faut son propre serveur
- Usage « Suivre un proche » : aucune prise ni alarme, et les prises de vos proches dès l'accueil. La question est posée au premier lancement, et le choix se change dans les réglages
- Ajout d'un téléphone à la famille par un code à viser ou un lien, sans compte
- Ajout et suppression de prises pour chaque jour de la semaine, dans les réglages
- Bouton pour rétablir les horaires par défaut, sans toucher à l'historique, à la musique ni au pays
- Rappel en bas des réglages : Tabbalia ne remplace pas l'avis d'un médecin ou d'un pharmacien
- Licence GPL 3.0 : le code de Tabbalia est libre

### Modifié

- L'application demande l'accès à Internet, pour la famille seulement. Sans famille, elle ne contacte personne et rien ne quitte le téléphone

### Sécurité

- Les prises partagées avec la famille sont chiffrées de téléphone à téléphone : le serveur ne peut pas les lire

## [0.2.0] - 2027-01-01

### Ajouté

- Historique des prises par jour, par semaine et par mois
- Choix du pays, avec une question en cas de voyage
- Pensée positive à chaque rappel, et ajout de vos propres pensées
- Musique de l'alarme : Vivaldi, Chopin, Satie, la sonnerie simple ou un fichier du téléphone
- Liste des alarmes dans les réglages : à l'heure, en retard ou sans sonnerie
- Numéro de version au démarrage et en bas des réglages

### Modifié

- **Incompatible :** l'application a maintenant sa clé de signature définitive. Désinstallez la version 0.1.0 avant d'installer celle-ci ; ses réglages et son historique sont perdus
- L'alarme joue *L'Hiver* de Vivaldi au lieu de la sonnerie simple, sauf si vous choisissez un autre son

### Corrigé

- Heure du Maroc exacte, même sur un téléphone qui n'est pas à jour
- Bouton « Plus tard » coupé sur deux lignes sur un écran étroit au texte agrandi

## [0.1.0] - 2026-12-31

### Ajouté

- Accueil avec un gros bouton « J'ai pris mon médicament »
- Six rappels par défaut : 7h, 10h, 13h, 16h, 19h et 22h
- Alarme écran verrouillé et après un redémarrage du téléphone
- Nouveau rappel toutes les 10 minutes, puis prise notée « oubliée » après une heure
- Horaires réglables pour chaque jour de la semaine
- Écran de démarrage avec le logo Tabbalia

[Non publié]: https://github.com/khalil-tabbal/tabbalia/compare/v0.2.0...main
[0.2.0]: https://github.com/khalil-tabbal/tabbalia/compare/4f29d6523485435e42b09905dd31a17148287209...v0.2.0
[0.1.0]: https://github.com/khalil-tabbal/tabbalia/tree/4f29d6523485435e42b09905dd31a17148287209
