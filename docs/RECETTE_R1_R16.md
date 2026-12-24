# Recette métier Bark & Walk — matrice R1 → R16

Date : 2026-11-26 — étapes 1–13 implémentées côté serveur.

| Règle | Implémentation | Test | Statut |
|-------|----------------|------|--------|
| R1 Essai gratuit 1× / STAFF | `BookingService.create` + `existsByUserIdAndTrialTrue` | `BookingServiceTest.create_rejectsSecondTrial`, `create_rejectsTrialOnIndepWalk` | OK |
| R2 Dossier chien validé | `DogDossierService.assertBookable` | `DogDossierServiceTest`, `BookingServiceTest` | OK |
| R3 Compatibilité + motif | `DogWalkCompatibilityService` | `DogWalkCompatibilityServiceTest` (size/energy/sociability) | OK |
| R4 Annulation 24 h | `BookingService.cancel` + `cancellationFreeHours` | `BookingServiceTest.cancel_marksCancelledFree*`, `cancel_marksCancelledLate*` | OK |
| R5 Annulation staff + refund | `BookingService.cancelByStaff` + `NotificationService` | `BookingServiceTest.cancelByStaff_refundsAndNotifies` | OK (email stub) |
| R6 Place non payée | `BookingService.expireUnpaidBookings` + jobs | `BookingServiceTest.expireUnpaidBookings_releasesPlace` | OK |
| R7 Liste d'attente | `WaitlistService` | `WaitlistServiceTest` | OK |
| R8 Pointage / org éligible | `AttendanceService` + `CommunityOrgService.onWalkCompleted` | `CommunityOrgServiceTest.onWalkCompleted_*` | OK |
| R9 Communautaire ack + membre | `BookingService.create` | `BookingServiceTest` community tests | OK |
| R10 Retrait org | `CommunityOrgService.evaluateRevocation` | `CommunityOrgServiceTest.evaluateRevocation_*` | OK |
| R11 Capacité com. | `WalkService.assertCapacityAllowed` + settings | `WalkServiceTest.create_community_rejectsCapacityAboveSetting` | OK |
| R12 Commission indep | `CommissionCalculator` + webhook paiement signé | `CommissionCalculatorTest`, `PaymentServiceTest`, `PaymentWebhookIT` | OK |
| R13 Avis + messagerie | `ReviewService`, `MessagingService` | `ReviewServiceTest`, `MessagingServiceTest` | OK |
| R14 Adhésion | `MembershipService.activateOnPayment` | `MembershipServiceTest` | OK |
| R15 Indépendants publish | `WalkerPublishEligibility` | `WalkerPublishEligibilityTest` | OK |
| R16 Docs expirés | `DogDossierService` + scheduler | `DogDossierServiceTest.refreshExpiry_*` | OK |

## Non couvert / partiel / ambigu

| Sujet | Détail |
|-------|--------|
| Catégorie chien 1/2 | Tranché : balades dédiées (`allows_danger_categories`, admin only) |
| Email | Brevo API (`BREVO_API_KEY`) ou SMTP Brevo |
| Stripe | Checkout Session créée côté serveur ; webhook signé (`constructEvent`) |
| `INDEP_GUIDED` en DB | V11 : CHECK mis à jour |
| Rappels J-30/J-7 docs | `DocumentReminderService` + Brevo |
| Rappel veille de balade | `WalkTomorrowReminderService` |
| Concurrence dernière place | Lock pessimiste présent ; pas de test multi-thread dédié |
| Photos profil/chien | Fait : 1–3 photos, URLs signées HMAC, magic bytes, V12 unicité différée |

## Recette prod (VPS OVH)

À jouer après le premier déploiement HTTPS (`docs/DEPLOIEMENT_OVH.md`).

| Contrôle | Attendu |
|----------|---------|
| `GET /api/cities?q=Lyon` | 200, villes seed Flyway |
| Login compte réel | JWT, pas de compte démo |
| Création de balade | pin + publication |
| Upload photo | JPEG/PNG, URL `/api/media` signée |
| Signature média falsifiée | 403 |
| `POST /api/payments/webhook` sans signature valide | 400 |
| Webhook sans `STRIPE_WEBHOOK_SECRET` | 503 |
| `/actuator/health` depuis Internet | 404 (Caddy) |
| `/swagger-ui.html` et `/v3/api-docs` | 404 (Caddy) |
| Port 5432 public | fermé |
| `manifest.webmanifest` + `ngsw-worker.js` | 200, `Cache-Control: no-cache` |
| Restauration `deploy/restore.md` | login + photo OK après restore |

## Recette paiement

À jouer en mode test Stripe (`sk_test_`, voir `docs/PAIEMENT_STRIPE.md`) avec un compte dont l’e-mail est vérifié. Aucune carte réelle.

| Contrôle | Attendu |
|----------|---------|
| Réservation `PENDING_PAYMENT` → bouton **Payer** | `POST /api/bookings/{id}/checkout` puis redirection vers la page Stripe hébergée |
| Double clic sur **Payer** | un seul appel, bouton désactivé |
| Carte `4242 4242 4242 4242` | retour `/paiement/succes?booking=` ; « Paiement reçu » seulement après confirmation webhook ; réservation `CONFIRMED` |
| Carte refusée | rester sur Stripe ou retour ; réservation toujours `PENDING_PAYMENT` |
| Authentification 3-D Secure | challenge Stripe puis même confirmation webhook |
| Annuler sur Stripe | `/paiement/annule?booking=` ; Réessayer ou revenir à la balade |
| Montant | identique au prix enregistré sur la réservation ; le client n’envoie ni montant ni URL |
| Webhook rejoué | un seul paiement |
| Session expirée / délai `pending_payment_minutes` | réservation `CANCELLED_FREE`, place libérée, liste d’attente proposée |
| Adhésion depuis le profil → **Payer** | Checkout `mode=payment` ; adhésion `ACTIVE` après webhook |
| `POST /api/payments/webhook` sans signature valide | 400 |

## Recette RGPD

À jouer en local (ou recette) avec deux comptes de test distincts (`alice-rgpd@example.com` et `bob-rgpd@example.com`), sans données personnelles réelles.

| Contrôle | Attendu |
|----------|---------|
| Pages `/legal/confidentialite`, `/legal/mentions-legales`, `/legal/cgu` | accessibles sans connexion, titres visibles, date de mise à jour |
| Inscription sans case CGU / `acceptTerms` absent ou `false` | bouton désactivé côté UI ; API `POST /api/auth/register` → 400 |
| Inscription avec `acceptTerms: true` | compte créé, `users.terms_accepted_at` renseigné, `terms_version` = version courante |
| `GET /api/me/export` sans jeton | 401 |
| `GET /api/me/export` connecté Alice | `Content-Disposition: attachment; filename=barkwalk-mes-donnees.json` ; email et données d’Alice uniquement ; pas d’email Bob, pas de `passwordHash` ni refresh token |
| Profil → « Télécharger mes données » | téléchargement du JSON |
| Profil → « Supprimer mon compte » | compte anonymisé (`deleted+…@anonymized.invalid`), fichiers perso absents |
| Purge compte inactif simulé | voir ci-dessous : compte inactif anonymisé, compte actif conservé |

Purge d’un compte inactif simulé (horloge réelle, job quotidien, ou appel du service en test) :

```sql
UPDATE users
SET last_login_at = NOW() - INTERVAL '1100 days'
WHERE email = 'alice-rgpd@example.com';
```

Laisser `RETENTION_JOBS_ENABLED=true`. Après le job (cron `0 15 3 * * *`) ou `RetentionPurgeIT` :

- `alice-rgpd@example.com` est anonymisée (inactivité ≥ 1095 jours, pas de réservation à venir) ;
- un compte dont `last_login_at` est récent n’est pas touché ;
- une entrée `audit_log` d’action `RETENTION_PURGE` existe, sans email ni nom.

Tests automatisés associés : `AuthServiceTest` (refus sans acceptation), `PersonalDataExportIT` (isolement des comptes), `AccountDeletionIT` (suppression), `RetentionPurgeIT` (inactivité 1100 jours, messages au seuil).

## Recette relecture invitations, documents et vignettes

| Contrôle | Attendu |
|----------|---------|
| Recherche d’images authentifiée | chaque vignette est une URL `/api/web-images/thumb?url=…&exp=…&sig=…` valable 30 minutes |
| `GET /api/web-images/thumb` sans `exp` ou sans `sig` | 403, aucun téléchargement Wikimedia |
| Signature de vignette modifiée, expirée, ou signature média réutilisée | 403, aucun téléchargement Wikimedia |
| URL de vignette valide | 200 ; un second appel identique est servi depuis le cache |
| Vignette Wikimedia de plus de 2 Mo | rejetée sans lire au-delà de 2 Mo |
| Plus de 60 vignettes / minute depuis la même IP | 429 |
| Invitation admin d’un compte existant | le lien de connexion expire après 24 heures ; l’e-mail indique 24 heures |
| Invitation de création de compte | le jeton expire après 7 jours |
| Journaux Caddy d’une page `/auth/verify?token=`, `/auth/reset?token=`, `/auth/invite?token=` ou `/auth/magic?token=` | le paramètre `token` vaut `REDACTED` ; `Referer` absent |
| Pages de vérification, réinitialisation et invitation | en-tête `Referrer-Policy: no-referrer` |
| PDF de dossier chien | `Content-Disposition: attachment; filename="justificatif.pdf"` et `X-Content-Type-Options: nosniff` ; le bouton affiche **Télécharger** |
| `GET /api/media/…?w=777` | largeur ramenée à 1024 |
| `GET /api/media/…?w=-5` | largeur ignorée, image d’origine |
| Plus de 300 `GET /api/media/**` / minute depuis la même IP | 429 |
| Webhook Stripe rejoué avec le même PaymentIntent sur une réservation `CONFIRMED` | aucun remboursement |
| Second PaymentIntent sur une réservation déjà `CONFIRMED` | un remboursement `duplicate_payment` et une ligne d’audit `PAYMENT_AUTO_REFUND` |
| Événement du second paiement rejoué | pas de second remboursement |

## Commande de vérification

```powershell
cd backend
mvn "-Dtest=DogDossierServiceTest,DogWalkCompatibilityServiceTest,BookingServiceTest,WaitlistServiceTest,PaymentServiceTest,CommissionCalculatorTest,MembershipServiceTest,CommunityOrgServiceTest,ReviewServiceTest,MessagingServiceTest,WalkerPublishEligibilityTest,WalkServiceTest,BusinessJobsSchedulerTest,BusinessSettingsServiceTest,PrivacyServiceTest" test
```
