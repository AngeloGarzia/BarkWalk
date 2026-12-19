# Restauration Bark & Walk

Procédure testée sur la stack `deploy/docker-compose.prod.yml`.
Remplacer les noms de fichiers par ceux du jour à restaurer.

## Prérequis

- Être dans `/srv/barkwalk` (ou `deploy/` en local).
- Avoir `deploy/.env` et la stack démarrée au moins une fois (volumes créés).
- Fichiers : `barkwalk-db-YYYYMMDDTHHMMSSZ.dump` et `barkwalk-uploads-YYYYMMDDTHHMMSSZ.tar.gz`.

## 1. Arrêter l’API (Caddy peut rester)

```bash
cd /srv/barkwalk
docker compose --env-file deploy/.env -f deploy/docker-compose.prod.yml stop backend
```

## 2. Restaurer PostgreSQL

```bash
docker compose --env-file deploy/.env -f deploy/docker-compose.prod.yml exec -T postgres \
  pg_restore -U "$DB_USER" -d "$DB_NAME" --clean --if-exists --no-owner \
  < /srv/barkwalk/backups/barkwalk-db-YYYYMMDDTHHMMSSZ.dump
```

Si le dump est déjà dans le conteneur :

```bash
docker compose --env-file deploy/.env -f deploy/docker-compose.prod.yml cp \
  /srv/barkwalk/backups/barkwalk-db-YYYYMMDDTHHMMSSZ.dump postgres:/tmp/restore.dump
docker compose --env-file deploy/.env -f deploy/docker-compose.prod.yml exec -T postgres \
  pg_restore -U "$DB_USER" -d "$DB_NAME" --clean --if-exists --no-owner /tmp/restore.dump
```

## 3. Restaurer les uploads

```bash
UPLOADS_VOLUME="barkwalk-prod_barkwalk_uploads"
docker run --rm \
  -v "${UPLOADS_VOLUME}:/data/uploads" \
  -v /srv/barkwalk/backups:/backup \
  alpine:3.21 \
  sh -c 'rm -rf /data/uploads/* /data/uploads/.[!.]* && tar -xzf /backup/barkwalk-uploads-YYYYMMDDTHHMMSSZ.tar.gz -C /data/uploads'
```

## 4. Relancer et vérifier

```bash
docker compose --env-file deploy/.env -f deploy/docker-compose.prod.yml up -d backend
curl -fsS "https://${APP_DOMAIN}/api/cities?q=Lyon"
```

Contrôler ensuite : login, une photo `/api/media/...` signée, une balade existante.

## Cron quotidien (3h du matin)

```cron
0 3 * * * /srv/barkwalk/deploy/backup.sh >> /srv/barkwalk/backups/backup.log 2>&1
```
