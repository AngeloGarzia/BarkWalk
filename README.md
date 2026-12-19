# Bark & Walk V1

Application full-stack : **Angular 21 PWA** + **Spring Boot 4.2** + **PostgreSQL**, multi-villes France (nom ou code postal).

## Structure

```
BarkWalk/
├── pom.xml
├── docker-compose.yml      # Postgres + MinIO + Mailhog
├── backend/                # API Spring Boot (JWT, CRUD métier)
├── frontend/               # Angular (auth, catalogue, chiens, admin…)
├── .nvmrc                  # Node 24.12.0 (CI + local)
└── .env.example
```

## Stack

| Couche | Techno |
|--------|--------|
| Backend | Spring Boot **4.2.0**, Java **21** |
| Starters | WebMVC, JPA, Security, Validation, Actuator, Flyway, Mail, Cache, OAuth2 client |
| Extra | JWT (jjwt), Stripe, AWS S3 SDK, Bucket4j, springdoc 3.2.1 |
| DB | PostgreSQL 17 + Flyway |
| Front | Angular **21**, MapLibre, date-fns, Node **24.12** |
| Infra locale | MinIO (docs), Mailhog (emails) |
| CI | GitHub Actions : `mvn verify` (JaCoCo + Checkstyle + SpotBugs) + `npm run test:ci` + CodeQL + SonarCloud |

## Démarrage

```bash
docker compose up -d
# Profil dev explicite : seed démo et secrets de développement.
# SPRING_PROFILES_ACTIVE=dev   (PowerShell : $env:SPRING_PROFILES_ACTIVE="dev")
mvn -pl backend spring-boot:run
cd frontend && npm start
```

Node : utiliser la version de `.nvmrc` (`nvm use` / `fnm use`) avant `npm ci`.

> Postgres est exposé sur le port **5434** (5432/5433 souvent déjà pris sur cette machine).

- Front : http://localhost:4200  
- API / Swagger : http://localhost:8080/swagger-ui.html  
- Mailhog : http://localhost:8025  
- MinIO console : http://localhost:9001 (`barkwalk` / `barkwalksecret`)

### Comptes démo (mot de passe `Admin123!`)

| Email | Rôles |
|-------|--------|
| `admin@barkwalk.fr` | ADMIN |
| `alice@example.com` | MEMBER + organisateur communautaire |
| `walker@barkwalk.fr` | WALKER_STAFF |

## Sécurité

- JWT access (15 min) + refresh opaque (hash SHA-256 en base)
- RBAC cumulable : USER, MEMBER, COMMUNITY_ORG, WALKER_STAFF, WALKER_INDEP, ADMIN
- Rate limit Bucket4j sur login / register / magic-link
- Documents via URLs signées (stub MinIO)
- Webhooks Stripe idempotents (`webhook_events`)
- Audit log admin

## RGPD

Pages publiques (sans connexion), contenu et placeholders dans `frontend/src/app/features/legal/` :

- `/legal/confidentialite` — politique de confidentialité
- `/legal/mentions-legales`
- `/legal/cgu`

Renseigner les champs `[RAISON_SOCIALE]`, etc. de `legal.config.ts` avant mise en ligne. La date de dernière mise à jour est `LEGAL_CONFIG.lastUpdated`.

À l’inscription, `acceptTerms` est obligatoire ; le backend enregistre `users.terms_accepted_at` et `users.terms_version` (`barkwalk.legal.terms-version`, défaut `2026-12`).

Export : `GET /api/me/export` (compte connecté, uniquement ses données, fichier `barkwalk-mes-donnees.json`, 3 exports / heure). Bouton « Télécharger mes données » sur le profil.

Suppression de compte : `DELETE /api/me/account` (anonymisation `barkwalk_anonymize_user` + fichiers). Refusée s’il reste une réservation confirmée à venir, une balade publiée à venir, ou une balade `IN_PROGRESS` (organisateur ou encadrant).

Purge automatique : `RetentionPurgeJob` chaque jour à 03:15 (`barkwalk.jobs.retention.enabled`, variable `RETENTION_JOBS_ENABLED`). Paramètres dans `settings` :

| Clé | Défaut | Rôle |
|-----|--------|------|
| `retention_inactive_account_days` | 1095 | anonymise les comptes sans connexion depuis N jours, hors réservation à venir |
| `retention_messages_days` | 730 | supprime les messages plus anciens que N jours |
| `retention_dog_documents_days_after_delete` | 365 | documents restants des chiens d’un compte anonymisé depuis N jours |

Un e-mail d’avertissement part une fois, 30 jours avant l’anonymisation pour inactivité. Chaque passage écrit un `audit_log` `RETENTION_PURGE` (compteurs, sans données personnelles).

## API principales

| Domaine | Endpoints |
|---------|-----------|
| Auth | `POST /api/auth/register\|login\|refresh\|logout\|magic-link` |
| Villes | `GET /api/cities?q=`, `GET /api/cities/{id}/zones` |
| Profil | `GET\|PUT /api/me/profile`, `GET /api/me/export`, `DELETE /api/me/account` |
| Chiens | `CRUD /api/dogs`, submit, documents ; admin validate/refuse |
| Balades | `GET /api/walks`, `POST /api/walks` (staff/community) |
| Résas | `GET\|POST /api/bookings`, cancel (verrou pessimiste) |
| Adhésion | `GET /api/memberships/plans`, `/me` |
| Pointage / CR | `/api/attendance/*` |
| Messagerie | `/api/messaging/*` |
| Avis / signalements | `/api/reviews`, `/api/reports` |
| Encadrants | `/api/walkers/apply`, admin validate |
| Paiements | `POST /api/payments/webhook` |
| Admin | `/api/admin/dashboard`, settings, finance |

## Multi-villes

Recherche publique par **nom** ou **code postal** (`GET /api/cities?q=69001` ou `q=Lyon`).  
Seed : Lyon (plusieurs CP), Paris, Marseille, Toulouse, Bordeaux, Nantes, etc.

## Qualité

Checkstyle, SpotBugs (+ FindSecBugs), CodeQL et SonarCloud : voir [`docs/QUALITY.md`](docs/QUALITY.md).

```bash
mvn -pl backend -am verify   # inclut checkstyle:check + spotbugs:check
```

## Déploiement

Production : un VPS OVH, Docker Compose, Caddy, voir [`docs/DEPLOIEMENT_OVH.md`](docs/DEPLOIEMENT_OVH.md).

- Image backend : `backend/Dockerfile` (`SPRING_PROFILES_ACTIVE=prod`)
- Stack : `deploy/docker-compose.prod.yml` + `deploy/Caddyfile`
- Secrets : `deploy/.env` (modèle [`deploy/.env.example`](deploy/.env.example)), jamais commités
- CI/CD : tag `v*` → [`.github/workflows/deploy.yml`](.github/workflows/deploy.yml)

En production, toujours `SPRING_PROFILES_ACTIVE=prod`. Le profil par défaut `dev` sert au lancement local, mais le validateur de secrets exige un profil `dev`, `local` ou `test` explicite dès qu’un secret est faible ou que le seed démo est demandé.

## Avant déploiement

- Les uploads prod restent sur le volume Docker `/data/uploads` (contrat `/api/media` signé HMAC). Un stockage S3/MinIO pourra remplacer le disque plus tard.
- Renseigner un vrai secret `STORAGE_SIGNING_SECRET` (voir `.env.example`) — la valeur de `application.yml` n’est que pour le local.
- Passer les rôles DB `barkwalk_app` / `_migrator` / `_readonly` en `LOGIN` avec mots de passe hors dépôt (`ALTER ROLE … LOGIN PASSWORD`), puis pointer le datasource app dessus.
