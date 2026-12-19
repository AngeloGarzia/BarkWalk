import { LegalDocument } from './legal-document';

// Mentions légales — gabarit à compléter via legal.config.ts.
export const MENTIONS_LEGALES_CONTENT: LegalDocument = {
  title: 'Mentions légales',
  intro: 'Informations relatives à l’éditeur et à l’hébergement du site [DOMAINE].',
  sections: [
    {
      heading: 'Éditeur',
      paragraphs: [
        'Le site et l’application Bark & Walk sont édités par [RAISON_SOCIALE], [FORME_JURIDIQUE] au capital de [CAPITAL], dont le siège est situé [ADRESSE].',
        'Immatriculation : [RCS]. SIRET : [SIRET].',
        'Contact : [EMAIL_CONTACT] — [TELEPHONE].',
      ],
    },
    {
      heading: 'Directeur de la publication',
      paragraphs: ['Le directeur de la publication est [DIRECTEUR_PUBLICATION].'],
    },
    {
      heading: 'Hébergeur',
      paragraphs: [
        'Le service est hébergé par OVH SAS, 2 rue Kellermann, 59100 Roubaix, France.',
        'Site : www.ovhcloud.com.',
      ],
    },
    {
      heading: 'Contact',
      paragraphs: [
        'Pour une question relative au service : [EMAIL_CONTACT].',
        'Pour une question relative aux données personnelles : [EMAIL_RGPD].',
      ],
    },
  ],
};
