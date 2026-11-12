import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { FakeAuthSource, FakeProfileSource } from './test/fakes';
import { renderRoutes } from './test/renderRoutes';

const NO_WEB_ACCESS =
  "Ce tableau de bord est réservé aux restaurateurs et à l'administrateur. Utilisez l'application Android.";

const admin = { uid: 'admin-1', email: 'admin@example.com' };
const merchant = { uid: 'merchant-1', email: 'merchant@example.com' };
const driver = { uid: 'driver-1', email: 'driver@example.com' };

const path = () => screen.getByTestId('path').textContent;
const heading = (name: string) => screen.findByRole('heading', { level: 1, name });

function profiles() {
  return new FakeProfileSource()
    .setRole(admin.uid, 'admin')
    .setRole(merchant.uid, 'merchant')
    .setRole(driver.uid, 'driver');
}

describe('signed-out visitors', () => {
  it.each(['/', '/admin', '/admin/restaurants', '/merchant', '/merchant/visits', '/unknown'])(
    'are sent from %s to /sign-in',
    async (start) => {
      renderRoutes(start, new FakeAuthSource(null), profiles());

      expect(await heading('Connexion')).toBeInTheDocument();
      expect(path()).toBe('/sign-in');
    },
  );

  it('see a loading state, not a page, until Auth has restored the session', () => {
    renderRoutes('/admin', new FakeAuthSource(), profiles());

    expect(screen.getByRole('status')).toHaveTextContent('Chargement…');
    expect(screen.queryByRole('heading')).not.toBeInTheDocument();
    expect(path()).toBe('/admin');
  });
});

describe('sign-in', () => {
  it('shows a French message on a wrong password and stays on /sign-in', async () => {
    const auth = new FakeAuthSource(null);
    auth.addAccount(admin.email, 'right-password', admin.uid);
    renderRoutes('/sign-in', auth, profiles());

    await userEvent.type(screen.getByLabelText('Adresse e-mail'), admin.email);
    await userEvent.type(screen.getByLabelText('Mot de passe'), 'wrong-password');
    await userEvent.click(screen.getByRole('button', { name: 'Se connecter' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'E-mail ou mot de passe incorrect. Vérifiez-les et réessayez.',
    );
    expect(path()).toBe('/sign-in');
    expect(screen.getByLabelText('Mot de passe')).toHaveValue('');
  });

  it('takes the user to the page of their role', async () => {
    const auth = new FakeAuthSource(null);
    auth.addAccount(merchant.email, 'password123', merchant.uid);
    renderRoutes('/sign-in', auth, profiles());

    await userEvent.type(screen.getByLabelText('Adresse e-mail'), ` ${merchant.email} `);
    await userEvent.type(screen.getByLabelText('Mot de passe'), 'password123');
    await userEvent.click(screen.getByRole('button', { name: 'Se connecter' }));

    expect(await heading('Espace restaurateur')).toBeInTheDocument();
    expect(path()).toBe('/merchant');
    expect(auth.signInCalls).toEqual([{ email: merchant.email, password: 'password123' }]);
  });

  it('sends a signed-in user from /sign-in to their page', async () => {
    renderRoutes('/sign-in', new FakeAuthSource(admin), profiles());

    expect(await heading('Administration')).toBeInTheDocument();
    expect(path()).toBe('/admin');
  });
});

describe('role redirect from /', () => {
  it('sends the admin to /admin', async () => {
    renderRoutes('/', new FakeAuthSource(admin), profiles());

    expect(await heading('Administration')).toBeInTheDocument();
    expect(path()).toBe('/admin');
  });

  it('sends a merchant to /merchant', async () => {
    renderRoutes('/', new FakeAuthSource(merchant), profiles());

    expect(await heading('Espace restaurateur')).toBeInTheDocument();
    expect(path()).toBe('/merchant');
  });

  it.each([
    ['a driver', driver, 'driver' as const],
    ['a user without a profile', { uid: 'no-profile', email: 'new@example.com' }, null],
  ])('tells %s to use the Android app, with sign-out', async (_, user, role) => {
    const auth = new FakeAuthSource(user);
    renderRoutes('/', auth, profiles().setRole(user.uid, role));

    expect(await screen.findByText(NO_WEB_ACCESS)).toBeInTheDocument();
    expect(path()).toBe('/');
    expect(screen.getByText(user.email)).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Se déconnecter' }));

    expect(await heading('Connexion')).toBeInTheDocument();
    expect(path()).toBe('/sign-in');
  });

  it('shows the profile error with a retry, never a page, when the profile cannot be read', async () => {
    const profileSource = profiles().setError(admin.uid, 'unavailable');
    renderRoutes('/', new FakeAuthSource(admin), profileSource);

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Impossible de joindre le serveur pour lire votre profil. Vérifiez votre connexion Internet et réessayez.',
    );
    expect(screen.queryByRole('heading', { name: 'Administration' })).not.toBeInTheDocument();

    profileSource.setRole(admin.uid, 'admin');
    await userEvent.click(screen.getByRole('button', { name: 'Réessayer' }));

    expect(await heading('Administration')).toBeInTheDocument();
    expect(profileSource.calls).toEqual([admin.uid, admin.uid]);
  });
});

describe('role guards', () => {
  it('keeps the admin out of /merchant', async () => {
    renderRoutes('/merchant/visits', new FakeAuthSource(admin), profiles());

    expect(await heading('Administration')).toBeInTheDocument();
    expect(path()).toBe('/admin');
  });

  it('keeps a merchant out of /admin', async () => {
    renderRoutes('/admin/restaurants', new FakeAuthSource(merchant), profiles());

    expect(await heading('Espace restaurateur')).toBeInTheDocument();
    expect(path()).toBe('/merchant');
  });

  it.each(['/admin', '/merchant'])('keeps a driver out of %s', async (start) => {
    renderRoutes(start, new FakeAuthSource(driver), profiles());

    expect(await screen.findByText(NO_WEB_ACCESS)).toBeInTheDocument();
    expect(path()).toBe('/');
  });

  it('shows loading, not the page, while the profile is read', () => {
    renderRoutes('/admin', new FakeAuthSource(admin), new FakeProfileSource());

    expect(screen.getByRole('status')).toHaveTextContent('Chargement…');
    expect(screen.queryByRole('heading', { name: 'Administration' })).not.toBeInTheDocument();
  });
});

describe('sign-out', () => {
  it('returns to /sign-in and never shows the previous user to the next one', async () => {
    const auth = new FakeAuthSource(admin);
    auth.addAccount(merchant.email, 'password123', merchant.uid);
    // The merchant's profile stays pending until the test answers it.
    const profileSource = new FakeProfileSource().setRole(admin.uid, 'admin');
    renderRoutes('/', auth, profileSource);
    expect(await heading('Administration')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Se déconnecter' }));

    expect(await heading('Connexion')).toBeInTheDocument();
    expect(path()).toBe('/sign-in');
    expect(screen.queryByText(admin.email)).not.toBeInTheDocument();
    expect(screen.getByLabelText('Adresse e-mail')).toHaveValue('');

    await userEvent.type(screen.getByLabelText('Adresse e-mail'), merchant.email);
    await userEvent.type(screen.getByLabelText('Mot de passe'), 'password123');
    await userEvent.click(screen.getByRole('button', { name: 'Se connecter' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Chargement…');
    expect(screen.getByText(merchant.email)).toBeInTheDocument();
    expect(screen.queryByText(admin.email)).not.toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Administration' })).not.toBeInTheDocument();

    act(() => profileSource.resolve(merchant.uid, { ok: true, role: 'merchant' }));

    expect(await heading('Espace restaurateur')).toBeInTheDocument();
    expect(path()).toBe('/merchant');
  });

  it('does not reuse the previous role when Auth switches straight to another user', async () => {
    const auth = new FakeAuthSource(admin);
    const profileSource = new FakeProfileSource().setRole(admin.uid, 'admin');
    renderRoutes('/admin', auth, profileSource);
    expect(await heading('Administration')).toBeInTheDocument();

    act(() => auth.emit(merchant));

    expect(screen.getByRole('status')).toHaveTextContent('Chargement…');
    expect(screen.queryByRole('heading', { name: 'Administration' })).not.toBeInTheDocument();

    act(() => profileSource.resolve(merchant.uid, { ok: true, role: 'merchant' }));

    expect(await heading('Espace restaurateur')).toBeInTheDocument();
    await waitFor(() => expect(path()).toBe('/merchant'));
  });

  it('keeps the user signed in and says so when sign-out fails', async () => {
    const auth = new FakeAuthSource(admin);
    auth.signOutResult = { ok: false, code: 'auth/network-request-failed' };
    renderRoutes('/admin', auth, profiles());
    expect(await heading('Administration')).toBeInTheDocument();

    await userEvent.click(screen.getByRole('button', { name: 'Se déconnecter' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('La déconnexion a échoué. Réessayez.');
    expect(path()).toBe('/admin');
    expect(screen.getByRole('button', { name: 'Se déconnecter' })).toBeEnabled();
  });
});
