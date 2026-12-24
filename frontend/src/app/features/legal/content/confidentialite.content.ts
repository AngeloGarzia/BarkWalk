import { LegalDocument } from './legal-document';

// Politique de confidentialité — gabarit à compléter via legal.config.ts.
export const CONFIDENTIALITE_CONTENT: LegalDocument = {
  title: 'Politique de confidentialité',
  intro:
    'Cette politique décrit les données personnelles traitées par [RAISON_SOCIALE] dans le cadre du service Bark & Walk accessible sur [DOMAINE].',
  sections: [
    {
      heading: 'Responsable de traitement',
      paragraphs: [
        'Le responsable de traitement est [RAISON_SOCIALE], [FORME_JURIDIQUE], dont le siège est situé [ADRESSE].',
        'Pour toute question relative à vos données personnelles, écrivez à [EMAIL_RGPD].',
      ],
    },
    {
      heading: 'Données collectées, finalités, bases légales et durées',
      paragraphs: [
        'Nous collectons uniquement les données nécessaires au fonctionnement du service. Les durées ci-dessous s’appliquent tant que le compte est actif, sauf mention contraire. Les paramètres de rétention de l’application précisent ensuite les purges automatiques.',
      ],
      items: [
        'Compte et profil : e-mail, mot de passe haché, prénom, nom, pseudo, téléphone, ville, bio, rôles. Finalité : créer et gérer le compte, permettre la connexion. Base légale : exécution du contrat (CGU). Durée : vie du compte, puis anonymisation à la suppression ou après inactivité prolongée.',
        'Chiens : nom, race, âge, taille, traits, photos, documents (vaccins, justificatifs) et dates d’expiration. Finalité : vérifier l’éligibilité aux balades et la sécurité du groupe. Base légale : exécution du contrat et intérêt légitime de sécurité. Durée : vie du chien rattaché au compte ; documents purgés après anonymisation du propriétaire selon le délai paramétré.',
        'Réservations et paiements : balade, chien, statut, montants, identifiants Stripe, adhésion. Finalité : réserver, facturer, rembourser selon les règles R4 et R5. Base légale : exécution du contrat et obligation légale comptable. Durée : durée nécessaire à la gestion de la réservation et aux obligations comptables.',
        'Messages : contenu, date, fil de conversation, pièces jointes éventuelles. Finalité : permettre les échanges liés aux balades. Base légale : exécution du contrat. Durée : jusqu’à la purge paramétrée (en principe 730 jours).',
        'Avis : note, commentaire, auteur et balade concernée. Finalité : informer les membres sur le déroulement des balades. Base légale : intérêt légitime et exécution du contrat. Durée : durée de publication de l’avis, puis anonymisation avec le compte.',
        'Photos de balade : image, légende, date, auteur de l’envoi, type galerie ou promotion. Finalité : illustrer une balade ou présenter l’activité. Base légale : consentement (accord des personnes reconnaissables) et intérêt légitime de présentation du service. Durée : tant que la photo est publiée, ou jusqu’à suppression, signalement abouti ou anonymisation du compte.',
        'Données techniques : journaux d’accès, adresse IP, identifiants de session, jetons d’authentification. Finalité : sécurité, prévention des abus, diagnostic. Base légale : intérêt légitime. Durée : journaux d’accès au plus 6 mois ; jetons selon leur durée de validité.',
      ],
    },
    {
      heading: 'Destinataires',
      items: [
        'Les encadrants et organisateurs, pour les informations nécessaires au déroulement de leurs balades (identité d’usage, chiens inscrits, coordonnées utiles le jour J).',
        'Les autres membres, pour les éléments de profil rendus visibles dans l’application (pseudo, photos, avis, photos de balade).',
        'OVHcloud, hébergeur du service et des sauvegardes.',
        'Stripe, pour les paiements et remboursements.',
        'Brevo, pour l’envoi des e-mails transactionnels.',
        'Wikimedia Commons, pour la recherche d’images : le texte saisi et l’adresse IP du serveur sont transmis.',
        'dogapi.dog, pour le catalogue de races ; aucune donnée personnelle n’est transmise.',
        '[FOURNISSEUR_CARTES], pour l’affichage des cartes et des points de rendez-vous.',
      ],
    },
    {
      heading: 'Transferts hors Union européenne',
      paragraphs: [
        'Certains sous-traitants (notamment Stripe et, selon la configuration, Brevo ou le fournisseur de cartes) peuvent traiter des données hors de l’Union européenne. Dans ce cas, le transfert s’appuie sur une décision d’adéquation ou sur des clauses contractuelles types de la Commission européenne, complétées le cas échéant par des mesures supplémentaires.',
      ],
    },
    {
      heading: 'Vos droits et contact',
      paragraphs: [
        'Vous disposez des droits d’accès, de rectification, d’effacement, de limitation, d’opposition, de portabilité, et du droit de retirer un consentement lorsque le traitement repose sur celui-ci.',
        'Vous pouvez exercer ces droits depuis votre profil (export et suppression de compte) ou en écrivant à [EMAIL_RGPD]. Vous pouvez aussi introduire une réclamation auprès de la CNIL (www.cnil.fr).',
      ],
    },
    {
      heading: 'Suppression de compte',
      paragraphs: [
        'Vous pouvez demander la suppression de votre compte depuis l’écran profil. La suppression anonymise les données d’identification, retire les fichiers associés et conserve les écritures nécessaires (réservations, paiements) sous forme anonymisée. La suppression est refusée s’il reste une réservation confirmée à venir, une balade publiée à venir dont vous êtes organisateur ou encadrant, ou une balade en cours.',
      ],
    },
    {
      heading: 'Stockage local du navigateur',
      paragraphs: [
        'L’application enregistre dans le stockage local du navigateur les jetons de session nécessaires à la connexion. Aucun cookie publicitaire n’est déposé. Aucune mesure d’audience tierce n’est utilisée.',
      ],
    },
    {
      heading: 'Modifications',
      paragraphs: [
        'Cette politique peut être mise à jour. La date de dernière mise à jour figure en tête de page. En cas de changement substantiel, une information est présentée dans l’application ou par e-mail.',
      ],
    },
  ],
};
