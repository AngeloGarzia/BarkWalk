# Déploiement Bark & Walk sur un VPS OVH

Un seul domaine (ex. `app.mondomaine.fr`), front Angular et API Spring Boot sur la même origine.
Caddy termine le HTTPS, sert le front et reverse-proxy `/api` vers le backend.
PostgreSQL 17 reste sur le réseau Docker interne, sans port publié.

Le lancement local (`docker compose up -d` + `mvn spring-boot:run` + `npm start`) reste inchangé : le profil `dev` est toujours le défaut hors conteneur.

## 1. Commander le VPS et poser la clé SSH

1. Commander un VPS OVH Ubuntu 24.04, **2 vCPU / 4 Go RAM** minimum.
2. Ajouter votre clé SSH publique à la création (ou ensuite dans l’espace client).
3. Noter l’IPv4 (et l’IPv6 si disponible).

```bash
ssh ubuntu@IP_DU_VPS
```

## 2. DNS OVH

Dans la zone DNS OVH du domaine :

| Type | Nom | Cible |
|------|-----|--------|
| A | `app` | IPv4 du VPS |
| AAAA | `app` | IPv6 du VPS (si présent) |

Pas de proxy tiers au départ. Attendre la propagation (`dig +short app.mondomaine.fr`).

## Premier essai sans domaine

Pour un essai HTTPS avant d’avoir le nom de domaine, on peut utiliser un nom `sslip.io` dérivé de l’IPv4 du VPS :

```bash
APP_DOMAIN=203-0-113-10.sslip.io
APP_PUBLIC_URL=https://203-0-113-10.sslip.io
```

Remplacez les points de l’adresse IPv4 par des tirets (`<IP avec tirets>.sslip.io`). Let’s Encrypt peut alors émettre un certificat pour ce nom.

Ce mode sert uniquement à un premier essai. Il n’est pas utilisable pour un lancement public.

## 3. Durcissement Ubuntu

```bash
sudo adduser barkwalk
sudo usermod -aG sudo barkwalk
sudo mkdir -p /home/barkwalk/.ssh
sudo cp ~/.ssh/authorized_keys /home/barkwalk/.ssh/
sudo chown -R barkwalk:barkwalk /home/barkwalk/.ssh
sudo chmod 700 /home/barkwalk/.ssh
sudo chmod 600 /home/barkwalk/.ssh/authorized_keys
```

SSH par clé uniquement, root désactivé (`/etc/ssh/sshd_config`) :

```
PermitRootLogin no
PasswordAuthentication no
KbdInteractiveAuthentication no
```

```bash
sudo systemctl reload ssh
sudo apt-get update
sudo apt-get install -y ufw fail2ban unattended-upgrades
sudo ufw default deny incoming
sudo ufw default allow outgoing
sudo ufw allow 22/tcp
sudo ufw allow 80/tcp
sudo ufw allow 443/tcp
sudo ufw enable
sudo systemctl enable --now fail2ban unattended-upgrades

sudo fallocate -l 2G /swapfile
sudo chmod 600 /swapfile
sudo mkswap /swapfile
sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
```

Reconnectez-vous ensuite en `barkwalk@IP_DU_VPS`.

## 4. Docker, Compose et répertoire applicatif

```bash
sudo apt-get install -y ca-certificates curl
sudo install -m 0755 -d /etc/apt/keyrings
sudo curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
sudo chmod a+r /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu noble stable" | sudo tee /etc/apt/sources.list.d/docker.list
sudo apt-get update
sudo apt-get install -y docker-ce docker-ce-cli containerd.io docker-compose-plugin
sudo usermod -aG docker barkwalk
```

Déconnexion / reconnexion, puis :

```bash
sudo mkdir -p /srv/barkwalk/www /srv/barkwalk/backups /srv/barkwalk/deploy
sudo chown -R barkwalk:barkwalk /srv/barkwalk
# Copier le dossier deploy/ du dépôt vers /srv/barkwalk/deploy
cp deploy/.env.example /srv/barkwalk/deploy/.env
nano /srv/barkwalk/deploy/.env
```

Renseigner des secrets forts (32 caractères minimum pour JWT et signature média).
`SPRING_PROFILES_ACTIVE=prod` est forcé par Compose et par l’image Docker.

Variables obligatoires en profil `prod` (liste de `SecretStartupValidator`) :

| Variable | Rôle | Si elle manque |
|----------|------|----------------|
| `JWT_SECRET` | Signature des jetons de session, 32 caractères minimum | Le backend refuse de démarrer |
| `STORAGE_SIGNING_SECRET` | Signature HMAC des URLs média et des vignettes, 32 caractères minimum | Le backend refuse de démarrer |
| `STRIPE_API_KEY` | Clé secrète Stripe (`sk_live_` ou `sk_test_`) | Le backend refuse de démarrer |
| `STRIPE_WEBHOOK_SECRET` | Secret du webhook Stripe (`whsec_`) | Le backend refuse de démarrer |
| `DB_PASSWORD` | Mot de passe PostgreSQL | Le backend refuse de démarrer |
| `WIKIMEDIA_CONTACT_EMAIL` | Contact exigé par Wikimedia dans le User-Agent | Le backend refuse de démarrer |
| `BREVO_API_KEY` ou `MAIL_PASSWORD` | Envoi d’e-mails lorsque `MAIL_ENABLED` est vrai (défaut) | Le backend refuse de démarrer |

Un secret encore égal à une valeur de développement (`change-me`, `xxx`, etc.) est aussi refusé en prod.

## 5. Premier déploiement et vérifications

Le workflow GitHub `deploy.yml` (tag `v*` ou lancement manuel) :

1. vérifie backend + front ;
2. pousse l’image `ghcr.io/<owner>/barkwalk-backend:<sha>` ;
3. copie le build Angular vers `/srv/barkwalk/www` ;
4. sauvegarde bloquante (`deploy/backup.sh`), puis `docker compose pull && up -d`, healthcheck, rollback d’image si KO.

Le rollback d’image **ne défait pas** une migration Flyway déjà appliquée. Dans ce cas, restaurer la sauvegarde prise juste avant le `up -d` ([`deploy/restore.md`](../deploy/restore.md)).

Premier démarrage manuel possible :

```bash
cd /srv/barkwalk
docker compose --env-file deploy/.env -f deploy/docker-compose.prod.yml pull
docker compose --env-file deploy/.env -f deploy/docker-compose.prod.yml up -d
```

Contrôles :

```bash
curl -fsS https://app.mondomaine.fr/api/cities?q=Lyon
curl -I https://app.mondomaine.fr/actuator/health   # 404 attendu
curl -I https://app.mondomaine.fr/swagger-ui.html    # 404 attendu
```

Puis dans le navigateur : login d’un compte créé (aucun compte démo en prod), création de balade, upload photo, ouverture d’une URL `/api/media/...?exp=&sig=`.

Créer le premier admin hors seed, par exemple via inscription puis promotion SQL contrôlée.

## 6. Stripe Checkout et webhook

Le détail (compte test, cartes, `stripe listen`) est dans [`docs/PAIEMENT_STRIPE.md`](PAIEMENT_STRIPE.md).

Dans `deploy/.env` :

- `STRIPE_API_KEY` : `sk_test_...` en recette, `sk_live_...` en production
- `STRIPE_WEBHOOK_SECRET` : `whsec_...` du webhook de **ce** mode (test ou live)
- `STRIPE_CHECKOUT_EXPIRES_MINUTES` : 30 minimum (exigence Stripe)
- `APP_PUBLIC_URL` : origine des pages `/paiement/succes` et `/paiement/annule`

Dans le dashboard Stripe :

- URL : `https://app.mondomaine.fr/api/payments/webhook`
- événements : `checkout.session.completed`, `checkout.session.expired`, `payment_intent.succeeded`
- coller le secret `whsec_...` dans `STRIPE_WEBHOOK_SECRET`

Sans secret configuré l’API répond **503**. Une signature invalide répond **400**.
La session Checkout est créée côté serveur (`POST /api/bookings/{id}/checkout` ou `POST /api/memberships/checkout`) et porte `metadata.booking_id` ou `metadata.membership_id`.
Le retour navigateur ne confirme jamais un paiement : seul le webhook le fait.

## 7. E-mails Brevo

Remplacer Mailhog par Brevo :

- `BREVO_API_KEY` (prioritaire), ou SMTP `MAIL_HOST` / `MAIL_USERNAME` / `MAIL_PASSWORD`
- `MAIL_FROM=noreply@mondomaine.fr`
- SPF / DKIM / DMARC chez OVH

Tester une inscription ou un magic-link et vérifier la réception.

## 8. Sauvegardes et restauration

```bash
chmod +x /srv/barkwalk/deploy/backup.sh
sudo crontab -e
```

```cron
0 3 * * * /srv/barkwalk/deploy/backup.sh >> /srv/barkwalk/backups/backup.log 2>&1
```

Installer `age` sur le VPS (`sudo apt-get install -y age`). Générer la paire **hors du serveur** :

```bash
age-keygen -o barkwalk-backup.agekey
```

La première ligne du fichier (`# public key: age1...`) est `BACKUP_AGE_RECIPIENT` dans `deploy/.env`.
La clé privée (`AGE-SECRET-KEY-...`) reste hors du VPS, hors du dépôt, et hors des sauvegardes.
Le script chiffre le dump et l’archive, puis efface les fichiers en clair. Rotation et rclone ne portent que sur `*.age`.

Les données déjà supprimées par un utilisateur restent dans les sauvegardes jusqu’à 14 jours (durée de rotation).

Lancer une sauvegarde manuelle, puis suivre [`deploy/restore.md`](../deploy/restore.md) pour un test de restauration
(`age -d -i cle.txt`).
Optionnel : `BACKUP_RCLONE_REMOTE` vers un stockage S3-compatible.

Le workflow de déploiement exécute `deploy/backup.sh` **avant** `docker compose up -d`. Un échec de sauvegarde bloque la mise en production, afin de disposer d’un point de restauration avant toute migration Flyway.

## 9. Journaux Docker (limite 6 mois)

Une fois par mois, vérifier la taille des journaux puis effectuer un prune ciblé (images et conteneurs inutilisés, sans volumes) :

```bash
docker system df
sudo du -sh /var/lib/docker/containers/*/*-json.log
docker system prune -f
docker system df
```

Ne pas utiliser `docker system prune --volumes` : cela supprimerait les données PostgreSQL et les uploads. Les plafonds `max-size` / `max-file` de Compose limitent déjà chaque journal ; cette passe mensuelle évite l’accumulation au-delà de 6 mois.

## 10. Checklist RGPD minimale

- Mentions légales et politique de confidentialité publiées.
- Hébergeur : OVH, France (VPS) ; sous-traitants listés (Stripe, Brevo).
- Durées de conservation : comptes, messages, photos, journaux.
- Journaux d’accès Caddy / Docker : conservation au plus 6 mois. Les adresses IP servent uniquement à la sécurité (abus, incident).
- Les jetons d’invitation, de vérification d’e-mail, de réinitialisation et de lien magique ne doivent jamais apparaître dans les journaux. Caddy remplace le paramètre `token` par `REDACTED` et n’enregistre pas les en-têtes `Cookie`, `Authorization` ni `Referer`.
- Droit d’accès / suppression déjà prévu côté application (`PrivacyService`).
- Sauvegardes chiffrées (`age`), rotation 14 jours. Les suppressions de compte restent dans ces copies jusqu’à expiration.
- HTTPS obligatoire, cookies / jetons JWT hors localStorage si évolution ultérieure.

## Secrets GitHub Actions

| Secret | Rôle |
|--------|------|
| `SSH_HOST` | IP ou hostname du VPS |
| `SSH_USER` | utilisateur SSH (`barkwalk`) |
| `SSH_KEY` | clé privée OpenSSH |
| `GHCR_TOKEN` | lecture du package GHCR si l’image est privée |

`GITHUB_TOKEN` pousse l’image vers GHCR (permission `packages: write`).

## Test local de la stack prod

```bash
cd frontend && npm run build
# copier dist/frontend/browser vers deploy/www
cp deploy/.env.example deploy/.env   # secrets de test forts, APP_DOMAIN=localhost
# dans deploy/.env : CADDYFILE=./Caddyfile.local FRONT_DIST=./www HTTP_PORT=8088 HTTPS_PORT=8443
docker compose --env-file deploy/.env -f deploy/docker-compose.prod.yml up -d --build
curl -k https://localhost:8443/api/cities?q=Lyon
```
