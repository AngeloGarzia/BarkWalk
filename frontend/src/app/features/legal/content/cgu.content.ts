import { LegalDocument } from './legal-document';

// Conditions générales d'utilisation — gabarit à compléter via legal.config.ts.
export const CGU_CONTENT: LegalDocument = {
  title: 'Conditions générales d’utilisation',
  intro:
    'Les présentes CGU régissent l’accès et l’usage de Bark & Walk, édité par [RAISON_SOCIALE], sur [DOMAINE].',
  sections: [
    {
      heading: 'Accès réservé aux majeurs',
      paragraphs: [
        'Le service est réservé aux personnes âgées de 18 ans ou plus. En créant un compte, vous déclarez avoir plus de 18 ans et accepter les présentes CGU ainsi que la politique de confidentialité.',
      ],
    },
    {
      heading: 'Contenus et photos',
      paragraphs: [
        'Vous restez responsable des contenus que vous publiez (textes, avis, photos). Toute photo de balade ne peut être diffusée que si les personnes reconnaissables ont donné leur accord. Vous vous engagez à ne publier aucun contenu illicite, injurieux ou portant atteinte aux droits d’autrui.',
      ],
    },
    {
      heading: 'Avis',
      paragraphs: [
        'Les avis portent sur le déroulement d’une balade à laquelle vous avez participé. Ils doivent rester factuels et respectueux. L’éditeur peut masquer un avis signalé après examen humain.',
      ],
    },
    {
      heading: 'Coordonnées reçues pour une balade',
      paragraphs: [
        'Les coordonnées communiquées pour le déroulement d’une balade (téléphone, point de rendez-vous, informations sur les chiens) servent uniquement à organiser et assurer cette balade. Elles ne peuvent pas être réutilisées à d’autres fins, ni cédées à des tiers.',
      ],
    },
    {
      heading: 'Annulation et remboursement',
      paragraphs: [
        'Les annulations par le participant suivent la règle R4 du produit : gratuites jusqu’au délai paramétré avant le départ, puis tardives et comptabilisées, sans remboursement.',
        'Les annulations par le staff, l’organisateur ou l’administrateur suivent la règle R5 : statut gratuit pour le participant, remboursement intégral et notification.',
        'Le détail opérationnel est décrit dans l’application au moment de l’annulation.',
      ],
    },
    {
      heading: 'Adhésion',
      paragraphs: [
        'Certaines balades ou avantages nécessitent une adhésion. Les conditions, la durée et le prix de l’adhésion sont indiqués dans l’application avant paiement. L’adhésion est personnelle et ne peut pas être cédée.',
      ],
    },
    {
      heading: 'Suspension et recours',
      paragraphs: [
        'En cas de manquement aux présentes CGU, de signalement fondé ou de risque pour la sécurité, le compte peut être suspendu. La décision fait l’objet d’un examen humain. Vous pouvez demander un recours en écrivant à [EMAIL_CONTACT], en précisant l’identifiant du compte et les éléments utiles.',
      ],
    },
  ],
};
