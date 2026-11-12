/**
 * User-facing text of the shared dashboard screens, in French, kept in one place
 * so other languages can be added later.
 */
export const Messages = {
  APP_NAME: 'Driver Break',
  LOADING: 'Chargement…',
  RETRY: 'Réessayer',
  SIGN_IN_TITLE: 'Connexion',
  SIGN_IN_EMAIL: 'Adresse e-mail',
  SIGN_IN_PASSWORD: 'Mot de passe',
  SIGN_IN_SUBMIT: 'Se connecter',
  SIGN_IN_SUBMITTING: 'Connexion…',
  SIGN_OUT: 'Se déconnecter',
  SIGN_OUT_FAILED: 'La déconnexion a échoué. Réessayez.',
  NO_WEB_ACCESS_TITLE: 'Accès réservé',
  NO_WEB_ACCESS:
    "Ce tableau de bord est réservé aux restaurateurs et à l'administrateur. Utilisez l'application Android.",
  PROFILE_ERROR_TITLE: 'Profil indisponible',
  ADMIN_TITLE: 'Administration',
  MERCHANT_TITLE: 'Espace restaurateur',
} as const;

const authMessages: Readonly<Record<string, string>> = {
  'auth/invalid-credential': 'E-mail ou mot de passe incorrect. Vérifiez-les et réessayez.',
  'auth/invalid-login-credentials': 'E-mail ou mot de passe incorrect. Vérifiez-les et réessayez.',
  'auth/wrong-password': 'E-mail ou mot de passe incorrect. Vérifiez-les et réessayez.',
  'auth/user-not-found': 'E-mail ou mot de passe incorrect. Vérifiez-les et réessayez.',
  'auth/invalid-email': "L'adresse e-mail n'est pas valide. Vérifiez-la et réessayez.",
  'auth/missing-email': 'Saisissez votre adresse e-mail.',
  'auth/missing-password': 'Saisissez votre mot de passe.',
  'auth/user-disabled': "Ce compte est désactivé. Contactez l'administrateur.",
  'auth/too-many-requests': 'Trop de tentatives. Patientez quelques minutes, puis réessayez.',
  'auth/network-request-failed':
    'Connexion au serveur impossible. Vérifiez votre connexion Internet et réessayez.',
};

const DEFAULT_SIGN_IN_ERROR = 'La connexion a échoué. Réessayez dans quelques instants.';

/** The French message for a failed sign-in, from its Firebase Auth error code. */
export function signInErrorMessage(code: string): string {
  return authMessages[code] ?? DEFAULT_SIGN_IN_ERROR;
}

/** The French message for a profile that could not be read, from its Firestore error code. */
export function profileErrorMessage(code: string): string {
  switch (code) {
    case 'unavailable':
    case 'deadline-exceeded':
      return 'Impossible de joindre le serveur pour lire votre profil. Vérifiez votre connexion Internet et réessayez.';
    case 'permission-denied':
      return "Votre profil n'est pas accessible avec ce compte. Déconnectez-vous, puis reconnectez-vous.";
    default:
      return 'Impossible de lire votre profil. Réessayez dans quelques instants.';
  }
}
