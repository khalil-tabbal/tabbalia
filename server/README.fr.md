# Serveur Tabbalia

[English](README.md) · Français

Il transmet des messages chiffrés entre les téléphones d'une famille, sans pouvoir les lire : voir [le fonctionnement](../docs/family-tracking.md) (en anglais). Un petit serveur suffit pour de nombreuses familles.

## Installer

Il faut Docker avec Compose, un nom de domaine qui mène à la machine, et le port 443 ouvert. Aucun autre port n'est nécessaire.

```bash
mkdir tabbalia && cd tabbalia
curl -O https://raw.githubusercontent.com/khalil-tabbal/tabbalia/main/server/compose.yml
echo "TABBALIA_DOMAIN=tabbalia.example.org" > .env
docker compose up --detach --build
```

Le serveur obtient son certificat HTTPS auprès de Let's Encrypt à la première visite, puis le renouvelle seul. En cas de problème, `docker compose logs` en donne la raison.

### Le port 443 est déjà utilisé

Si un serveur web l'occupe déjà, laissez-lui le HTTPS et faites-lui transmettre les demandes à Tabbalia. Ajoutez dans `.env` :

```bash
TABBALIA_BEHIND_PROXY=true
TABBALIA_PORT=127.0.0.1:8080:8080
```

Il doit transmettre l'adresse du visiteur dans `X-Forwarded-For`, en dernier. Avec nginx :

```nginx
location / {
    proxy_pass http://127.0.0.1:8080;
    proxy_set_header X-Forwarded-For $remote_addr;
}
```

N'ouvrez jamais le port 8080 sur Internet : il n'a pas de HTTPS.

## Créer une famille

```bash
docker compose exec server /tabbalia-server new-family
```

Scannez le code avec le premier téléphone. Il sert une seule fois, pendant une heure. Les autres téléphones s'ajoutent ensuite depuis l'application. Personne ne peut créer de famille sans accès à cette machine.

## Mettre à jour

Les dépendances qui ont une faille connue sont remplacées dans le dépôt. Pour recevoir les mises à jour de sécurité, reconstruisez le serveur une fois par mois, et quand GitHub annonce une [nouvelle version](https://github.com/khalil-tabbal/tabbalia/releases) :

```bash
docker compose build --pull --no-cache && docker compose up --detach
```

Mettez aussi la machine à jour. Sous Debian ou Ubuntu, `unattended-upgrades` s'en charge chaque jour.

## Sauvegarder et restaurer

Le serveur sait quel téléphone appartient à quelle famille. Sans ces données, il faut associer de nouveau chaque téléphone ; les rappels et l'historique restent sur les téléphones.

```bash
docker compose exec -T server /tabbalia-server backup > tabbalia.db
```

Pour restaurer :

```bash
docker compose down
docker compose run --rm -T server restore < tabbalia.db
docker compose up --detach
```

Une sauvegarde fait revenir les téléphones retirés depuis : retirez-les de nouveau dans l'application. Si un téléphone ne donne ensuite plus de nouvelles, retirez-le et ajoutez-le de nouveau. Un mauvais fichier est refusé et ne change rien.

Gardez les sauvegardes pour vous : aucune prise n'y est lisible, mais elles montrent la composition des familles.

## Protection

- Un seul port est ouvert. Le conteneur n'a ni administrateur, ni terminal, ni droits système, et n'écrit que ses propres données.
- Après 20 demandes refusées en dix minutes, une adresse ne peut plus essayer d'invitation ni de jeton.
- Les jetons et les invitations sont aléatoires, sur 256 bits ; seule leur empreinte est gardée.
- Les invitations utilisées ou expirées sont effacées, ainsi que les messages de plus de 30 jours.
- Le journal du serveur ne contient ni adresse ni famille.

## Développer

Il faut Go 1.27.

```bash
go test ./...
../scripts/server-trial.sh   # le vrai conteneur, avec Docker
```
