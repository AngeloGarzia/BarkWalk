# Paiement Stripe Checkout

Bark & Walk encaisse les réservations payantes et les adhésions via **Stripe Checkout** (page hébergée par Stripe). Le navigateur ne charge aucun script Stripe. Le montant, la devise (EUR) et les URL de retour sont fixés côté serveur.

Les virements aux encadrants (Stripe Connect), les remboursements automatiques et les factures ne font **pas** partie de ce dispositif.

## 1. Compte en mode test

1. Créer un compte sur [https://dashboard.stripe.com/register](https://dashboard.stripe.com/register).
2. Rester en **mode test** (interrupteur « Mode test » du dashboard).
3. Aucune activation d’entreprise n’est requise pour tester.

## 2. Clés

Dans **Développeurs → Clés API** (mode test) :

| Variable | Valeur attendue | Rôle |
|----------|-----------------|------|
| `STRIPE_API_KEY` | `sk_test_...` | clé secrète serveur, création et expiration des sessions |
| `STRIPE_WEBHOOK_SECRET` | `whsec_...` | vérification de signature du webhook |
| `STRIPE_CHECKOUT_EXPIRES_MINUTES` | `30` ou plus | durée de vie de la session Checkout |
| `APP_PUBLIC_URL` | `http://localhost:4200` en local | base des URL `/paiement/succes` et `/paiement/annule` |

Ne jamais committer ces valeurs. Ne jamais journaliser `STRIPE_API_KEY` ni `STRIPE_WEBHOOK_SECRET`.
La clé publique `pk_test_...` n’est pas utilisée : le front redirige vers l’URL Checkout renvoyée par l’API.

En profil `prod`, le démarrage est refusé si `STRIPE_API_KEY` ne commence pas par `sk_live_` ou `sk_test_`, ou si le secret webhook ne commence pas par `whsec_`.

## 3. Webhook

URL : `https://<domaine>/api/payments/webhook`

Événements à activer :

- `checkout.session.completed` (confirmé seulement si `payment_status=paid`)
- `checkout.session.expired`
- `payment_intent.succeeded`

Le serveur vérifie la signature, ignore les doublons (`webhook_events`) et refuse de confirmer si le montant ou la devise ne correspondent pas à la base. Un événement inconnu répond **200** sans effet.

## 4. Test local avec Stripe CLI

```bash
stripe login
stripe listen --forward-to localhost:8080/api/payments/webhook
```

La CLI affiche un secret `whsec_...` : le placer dans `STRIPE_WEBHOOK_SECRET` du processus backend, avec `STRIPE_API_KEY=sk_test_...`.

Parcours :

1. Réserver une balade payante (statut `PENDING_PAYMENT`).
2. Cliquer **Payer** : `POST /api/bookings/{id}/checkout` renvoie `{ "url": "..." }`.
3. Payer sur la page Stripe, revenir sur `/paiement/succes`.
4. La page interroge l’état de la réservation ; elle n’appelle pas le webhook.

Adhésion : **Payer** sur le profil (`POST /api/memberships/checkout`). Le code actuel facture une période locale (`intervalUnit` MONTH/YEAR) en paiement unique `mode=payment`, pas un abonnement Stripe récurrent.

## 5. Cartes de test

| Cas | Numéro | Expiration | CVC |
|-----|--------|------------|-----|
| Paiement accepté | `4242 4242 4242 4242` | une date future | 3 chiffres |
| Carte refusée | `4000 0000 0000 0002` | une date future | 3 chiffres |
| Authentification 3-D Secure | `4000 0025 0000 3155` | une date future | 3 chiffres |

Utiliser n’importe quel nom et code postal. Ces numéros ne fonctionnent qu’en mode test.

## 6. Passage en mode réel

1. Activer le compte Stripe (identité, IBAN, informations d’entreprise).
2. Passer le dashboard en mode **live**.
3. Récupérer les **nouvelles** clés `sk_live_...` (et éventuellement `pk_live_...`, toujours inutilisée ici).
4. Créer un **nouveau** webhook live vers `https://<domaine>/api/payments/webhook` avec les trois événements ci-dessus.
5. Mettre `STRIPE_API_KEY`, `STRIPE_WEBHOOK_SECRET` et redémarrer le backend.
6. Vérifier qu’un paiement réel de faible montant confirme bien la réservation, puis le traiter selon la politique club (les remboursements automatiques ne sont pas branchés).

Un secret `whsec_` de mode test ne valide pas les événements live, et inversement.

## 7. Ce qui n’est pas fait

- Virements / Stripe Connect vers les encadrants indépendants.
- Remboursements automatiques à l’annulation (le code local marque encore un stub `stub-full-refund`).
- Factures, reçus Stripe personnalisés, portail client.
- Abonnement Stripe récurrent pour l’adhésion.
- Prélèvement de la commission au moment du paiement (la commission est seulement enregistrée en base pour les balades `INDEP_GUIDED`).
