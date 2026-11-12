/** User-facing text of the admin pages, in French, kept in one place like core/ui/messages.ts. */
export const AdminMessages = {
  RESTAURANTS_TITLE: 'Restaurants',
  FILTER_LABEL: 'Afficher',
  FILTER_ALL: 'Tous',
  FILTER_PENDING: 'En attente',
  FILTER_VALIDATED: 'Validés',
  STATUS_PENDING: 'En attente',
  STATUS_VALIDATED: 'Validé',
  EMPTY_ALL: "Aucun restaurant n'est inscrit pour le moment.",
  EMPTY_PENDING: "Aucun restaurant n'attend de validation.",
  EMPTY_VALIDATED: "Aucun restaurant n'est validé pour le moment.",
  OFFLINE:
    "Hors ligne : la liste n'est peut-être pas à jour. Vérifiez votre connexion Internet, elle se mettra à jour toute seule.",
  ADDRESS: 'Adresse',
  PARKING: 'Stationnement',
  OFFER: 'Offre',
  OFFER_STATUS: "État de l'offre",
  OFFER_ACTIVE: 'Active',
  OFFER_INACTIVE: 'Désactivée',
  CREATED_AT: 'Inscrit le',
  UNKNOWN_DATE: 'Date inconnue',
  OWNER: 'Propriétaire',
  OWNER_LOADING: 'Chargement du propriétaire…',
  OWNER_UNKNOWN: 'Propriétaire inconnu',
  OWNER_UNAVAILABLE: 'Propriétaire indisponible pour le moment.',
  NOT_PROVIDED: 'Non renseigné',
  VALIDATE: 'Valider',
  UNVALIDATE: 'Retirer la validation',
  CONFIRM: 'Confirmer',
  CANCEL: 'Annuler',
  SAVING: 'Enregistrement…',
  confirmValidate: (name: string) => `Valider « ${name} » ? Il sera visible des chauffeurs dès que son offre est active.`,
  confirmUnvalidate: (name: string) => `Retirer la validation de « ${name} » ? Il ne sera plus visible des chauffeurs.`,
} as const;

/** The French message for a restaurant list that could not be read, from its Firestore error code. */
export function loadErrorMessage(code: string): string {
  switch (code) {
    case 'unavailable':
    case 'deadline-exceeded':
      return 'Impossible de joindre le serveur pour lire les restaurants. Vérifiez votre connexion Internet et réessayez.';
    case 'permission-denied':
      return "Ce compte n'a pas accès à la liste des restaurants. Déconnectez-vous, puis reconnectez-vous avec le compte administrateur.";
    default:
      return 'Impossible de lire les restaurants. Réessayez dans quelques instants.';
  }
}

/** The French message for a validation change that was not saved, from its Firestore error code. */
export function writeErrorMessage(code: string): string {
  switch (code) {
    case 'unavailable':
    case 'deadline-exceeded':
      return "Hors ligne : la modification n'a pas été enregistrée. Vérifiez votre connexion Internet et réessayez.";
    case 'permission-denied':
      return "Ce compte n'a pas le droit de modifier ce restaurant. Déconnectez-vous, puis reconnectez-vous avec le compte administrateur.";
    case 'not-found':
      return "Ce restaurant n'existe plus. La liste a été mise à jour.";
    default:
      return "La modification n'a pas été enregistrée. Réessayez dans quelques instants.";
  }
}
