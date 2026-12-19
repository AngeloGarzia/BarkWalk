# Restauration Bark & Walk

Procédure testée sur la stack `deploy/docker-compose.prod.yml`.
Remplacer les noms de fichiers par ceux du jour à restaurer.

Les sauvegardes sont chiffrées (`*.dump.age`, `*.tar.gz.age`). La clé privée age
reste hors du serveur. Déchiffrer uniquement sur la machine de restauration.

## Prérequis

- Être dans `/srv/barkwalk` (ou `deploy/` en local).
- Avoir `deploy/.env` et la stack démarrée au moins une fois (volumes créés).
- Avoir `age` et la clé privée (fichier `cle.txt`, jamais copié sur le VPS en production).
- Fichiers : `barkwalk-db-YYYYMMDDTHHMMSSZ.dump.age` et `barkwalk-uploads-YYYYMMDDTHHMMSSZ.tar.gz.age`.

## 0. Déchiffrer

```bash
age -d -i cle.txt -o barkwalk-db-YYYYMMDDTHHMMSSZ.dump \
  /srv/barkwalk/backups/barkwalk-db-YYYYMMDDTHHMMSSZ.dump.age
age -d -i cle.txt -o barkwalk-uploads-YYYYMMDDTHHMMSSZ.tar.gz \
  /srv/barkwalk/backups/barkwalk-uploads-YYYYMMDDTHHMMSSZ.tar.gz.age
```

## 1. Arrêter l’API (Caddy peut rester)

```bash
cd /srv/barkwalk
docker compose --env-file deploy/.env -f deploy/docker-compose.prod.yml stop backend
```

## 2. Restaurer PostgreSQL

```bash
docker compose --env-file deploy/.env -f deploy/docker-compose.prod.yml exec -T postgres \
  pg_restore -U "$DB_USER" -d "$DB_NAME" --clean --if-exists --no-owner \
  < barkwalk-db-YYYYMMDDTHHMMSSZ.dump
```

Si le dump est déjà dans le conteneur :

```bash
docker compose --env-file deploy/.env -f deploy/docker-compose.prod.yml cp \
  barkwalk-db-YYYYMMDDTHHMMSSZ.dump postgres:/tmp/restore.dump
docker compose --env-file deploy/.env -f deploy/docker-compose.prod.yml exec -T postgres \
  pg_restore -U "$DB_USER" -d "$DB_NAME" --clean --if-exists --no-owner /tmp/restore.dump
```

## 3. Restaurer les uploads

```bash
UPLOADS_VOLUME="barkwalk-prod_barkwalk_uploads"
docker run --rm \
  -v "${UPLOADS_VOLUME}:/data/uploads" \
  -v "$PWD":/backup \
  alpine:3.21 \
  sh -c 'rm -rf /data/uploads/* /data/uploads/.[!.]* && tar -xzf /backup/barkwalk-uploads-YYYYMMDDTHHMMSSZ.tar.gz -C /data/uploads'
```

## 4. Relancer et vérifier

```bash
docker compose --env-file deploy/.env -f deploy/docker-compose.prod.yml up -d backend
curl -fsS "https://${APP_DOMAIN}/api/cities?q=Lyon"
```

Contrôler ensuite : login, une photo `/api/media/...` signée, une balade existante.

Effacer ensuite les fichiers déchiffrés du disque de restauration.

## Test de restauration complet

1. Lancer `deploy/backup.sh` et vérifier que seuls `*.dump.age` et `*.tar.gz.age` restent.
2. Copier la clé privée hors serveur, déchiffrer avec `age -d -i cle.txt`.
3. Restaurer base + uploads comme ci-dessus.
4. Vérifier login, média signé, balade.
5. Supprimer les fichiers en clair.

## Cron quotidien (3h du matin)

```cron
0 3 * * * /srv/barkwalk/deploy/backup.sh >> /srv/barkwalk/backups/backup.log 2>&1
```
