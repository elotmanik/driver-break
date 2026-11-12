import { MAX_OFFER_TEXT_LENGTH } from './offerText';

/** User-facing text of the merchant dashboard, in French. */
export const MerchantMessages = {
  NO_RESTAURANT: "Inscrivez votre restaurant depuis l'application Android.",
  RESTAURANTS_ERROR_TITLE: 'Restaurants indisponibles',
  PENDING: 'En attente de validation',
  PENDING_DETAIL: "Les chauffeurs ne voient pas encore ce restaurant. L'administrateur doit d'abord le valider.",
  OFFER_SWITCH: "Activer l'offre du jour",
  OFFER_VISIBLE: 'Offre du jour visible par les chauffeurs',
  OFFER_ON_PENDING: 'Offre du jour activée, visible dès la validation du restaurant',
  OFFER_HIDDEN: 'Offre du jour masquée',
  OFFER_LABEL: "Texte de l'offre",
  OFFER_HINT: `Une seule ligne de ${MAX_OFFER_TEXT_LENGTH} caractères au plus, affichée aux chauffeurs quand l'offre est activée. Elle peut rester vide.`,
  OFFER_SAVE: "Enregistrer l'offre",
  OFFER_SAVED: 'Offre enregistrée.',
  OFFER_TOO_LONG: `L'offre doit tenir en ${MAX_OFFER_TEXT_LENGTH} caractères. Raccourcissez-la et réessayez.`,
  OFFER_LINE_BREAK: "L'offre doit tenir sur une seule ligne. Retirez les retours à la ligne et réessayez.",
  SAVING: 'Enregistrement…',
  VISITS_LOADING: 'Comptage des visites…',
  VISITS_RETRY: 'Réessayer le comptage',
} as const;

const numberFormat = new Intl.NumberFormat('fr-FR');

/** "0 visite", "1 visite", "12 visites": in French, 0 and 1 take the singular. */
export function visitCountLabel(count: number): string {
  return `${numberFormat.format(count)} ${count > 1 ? 'visites' : 'visite'}`;
}

/** What failed: reading the restaurants, saving a change, or counting the visits. */
export type MerchantAction = 'read' | 'write' | 'count';

const defaultMessages: Readonly<Record<MerchantAction, string>> = {
  read: 'Impossible de lire vos restaurants. Réessayez dans quelques instants.',
  write: "La modification n'a pas été enregistrée. Réessayez dans quelques instants.",
  count: 'Impossible de compter les visites. Réessayez dans quelques instants.',
};

const deniedMessages: Readonly<Record<MerchantAction, string>> = {
  read: "Vos restaurants ne sont pas accessibles avec ce compte. Déconnectez-vous, puis reconnectez-vous.",
  write: "Cette modification a été refusée. Rechargez la page, puis réessayez.",
  count: "Les visites de ce restaurant ne sont pas accessibles avec ce compte. Rechargez la page, puis réessayez.",
};

/** The French message for a failed read, write or count, from its Firebase error code. */
export function merchantErrorMessage(action: MerchantAction, code: string): string {
  switch (code) {
    case 'unavailable':
    case 'deadline-exceeded':
      return action === 'write'
        ? "Impossible de joindre le serveur : la modification n'est pas confirmée. Vérifiez votre connexion Internet et réessayez."
        : 'Impossible de joindre le serveur. Vérifiez votre connexion Internet et réessayez.';
    case 'permission-denied':
      return deniedMessages[action];
    case 'not-found':
      return action === 'write' ? "Ce restaurant n'existe plus. Rechargez la page." : defaultMessages[action];
    default:
      return defaultMessages[action];
  }
}
