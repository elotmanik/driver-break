import { profileErrorMessage, signInErrorMessage } from './messages';

describe('signInErrorMessage', () => {
  it.each(['auth/invalid-credential', 'auth/invalid-login-credentials', 'auth/wrong-password', 'auth/user-not-found'])(
    'gives the same message for %s, so it never tells which of the two was wrong',
    (code) => {
      expect(signInErrorMessage(code)).toBe('E-mail ou mot de passe incorrect. Vérifiez-les et réessayez.');
    },
  );

  it.each([
    ['auth/invalid-email', "L'adresse e-mail n'est pas valide. Vérifiez-la et réessayez."],
    ['auth/missing-password', 'Saisissez votre mot de passe.'],
    ['auth/too-many-requests', 'Trop de tentatives. Patientez quelques minutes, puis réessayez.'],
    ['auth/network-request-failed', 'Connexion au serveur impossible. Vérifiez votre connexion Internet et réessayez.'],
    ['auth/user-disabled', "Ce compte est désactivé. Contactez l'administrateur."],
  ])('maps %s to a French message', (code, message) => {
    expect(signInErrorMessage(code)).toBe(message);
  });

  it('falls back to a generic French message without technical details', () => {
    expect(signInErrorMessage('auth/internal-error')).toBe('La connexion a échoué. Réessayez dans quelques instants.');
  });
});

describe('profileErrorMessage', () => {
  it('tells the user to check the connection when the server is out of reach', () => {
    expect(profileErrorMessage('unavailable')).toContain('Vérifiez votre connexion Internet');
  });

  it('falls back to a generic French message', () => {
    expect(profileErrorMessage('internal')).toBe('Impossible de lire votre profil. Réessayez dans quelques instants.');
  });
});
