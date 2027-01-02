# Tabbalia server

English · [Français](README.fr.md)

Passes encrypted messages between the phones of a family. It cannot read them: see [how it works](../docs/family-tracking.md). One small server is enough for many families.

## Install

You need Docker with Compose, a domain name that points to the machine, and port 443 open. Nothing else has to be open.

```bash
mkdir tabbalia && cd tabbalia
curl -O https://raw.githubusercontent.com/khalil-tabbal/tabbalia/main/server/compose.yml
echo "TABBALIA_DOMAIN=tabbalia.example.org" > .env
docker compose up --detach --build
```

The server gets its HTTPS certificate from Let's Encrypt at the first visit, and renews it by itself. `docker compose logs` shows what went wrong, if anything did.

### Port 443 is already used

If a web server already runs there, let it handle HTTPS and pass requests to Tabbalia. Add to `.env`:

```bash
TABBALIA_BEHIND_PROXY=true
TABBALIA_PORT=127.0.0.1:8080:8080
```

It must forward the visitor's address in `X-Forwarded-For`, as the last one. With nginx:

```nginx
location / {
    proxy_pass http://127.0.0.1:8080;
    proxy_set_header X-Forwarded-For $remote_addr;
}
```

Never open port 8080 to the Internet: it has no HTTPS.

## Start a family

```bash
docker compose exec server /tabbalia-server new-family
```

Scan the code with the first phone. It works once, within an hour. The other phones are then added from the app. Nobody can start a family without access to this machine.

## Update

Dependencies with known vulnerabilities are replaced in the repository. To get security updates, rebuild the server once a month, and when GitHub announces a [new version](https://github.com/khalil-tabbal/tabbalia/releases):

```bash
docker compose build --pull --no-cache && docker compose up --detach
```

Update the machine itself too. On Debian or Ubuntu, `unattended-upgrades` does it every day.

## Back up and restore

The server holds who belongs to which family. Without it, every phone must be added again; reminders and history stay on the phones.

```bash
docker compose exec -T server /tabbalia-server backup > tabbalia.db
```

To restore:

```bash
docker compose down
docker compose run --rm -T server restore < tabbalia.db
docker compose up --detach
```

A backup brings back the phones removed since it was made: remove them again from the app. If a phone then shows no news for long, remove it and add it again. A bad file is refused and changes nothing.

Keep backups private: they hold no readable dose, but they show how families are made up.

## Protection

- Only one port is open. The container has no administrator, no shell, no system rights, and can only write its own data.
- After 20 refused requests in ten minutes, an address can no longer try invitations or tokens.
- Tokens and invitations are random and 256 bits long; only their fingerprint is stored.
- Used or expired invitations are erased, and so are messages older than 30 days.
- The server writes no address and no family in its logs.

## Develop

You need Go 1.27.

```bash
go test ./...
../scripts/server-trial.sh   # the real container, with Docker
```
