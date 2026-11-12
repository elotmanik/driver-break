import { act, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router';
import { AuthProvider } from '../core/auth/AuthProvider';
import { FakeAuthSource } from '../test/fakes';
import { FakeMerchantSource, restaurant } from './fakeMerchantSource';
import { MerchantDashboard } from './MerchantDashboard';
import MerchantRoutes from './MerchantRoutes';

const OWNER = 'merchant-1';
const NO_RESTAURANT = "Inscrivez votre restaurant depuis l'application Android.";

function renderDashboard(source: FakeMerchantSource) {
  return render(<MerchantDashboard source={source} ownerUid={OWNER} />);
}

const card = (name: string) => screen.getByRole('article', { name });
const offerSwitch = (name: string) => within(card(name)).getByRole('switch', { name: "Activer l'offre du jour" });
const offerField = (name: string) => within(card(name)).getByRole('textbox', { name: "Texte de l'offre" });
const saveButton = (name: string) => within(card(name)).getByRole('button', { name: "Enregistrer l'offre" });

describe('restaurant list', () => {
  it('loads until the source answers, for the signed-in owner only', () => {
    const source = new FakeMerchantSource();
    renderDashboard(source);

    expect(screen.getByRole('status')).toHaveTextContent('Chargement…');
    expect(source.watchCalls).toEqual([OWNER]);
  });

  it('shows name and address, and the waiting mark only on a pending restaurant', () => {
    const source = new FakeMerchantSource();
    renderDashboard(source);

    act(() =>
      source.emitRestaurants([
        restaurant({ id: 'r1', name: 'Chez Marco', address: '3 rue Marco, Paris', validated: true }),
        restaurant({ id: 'r2', name: 'Le Nouveau', address: '9 avenue Neuve, Lyon', validated: false }),
      ]),
    );

    expect(within(card('Chez Marco')).getByText('3 rue Marco, Paris')).toBeInTheDocument();
    expect(within(card('Chez Marco')).queryByText('En attente de validation')).not.toBeInTheDocument();
    expect(within(card('Le Nouveau')).getByText('9 avenue Neuve, Lyon')).toBeInTheDocument();
    expect(within(card('Le Nouveau')).getByText('En attente de validation')).toBeInTheDocument();
    expect(within(card('Le Nouveau')).getByText(/Les chauffeurs ne voient pas encore ce restaurant/)).toBeInTheDocument();
  });

  it('tells a merchant with no restaurant to use the Android app', () => {
    const source = new FakeMerchantSource();
    renderDashboard(source);

    act(() => source.emitRestaurants([]));

    expect(screen.getByText(NO_RESTAURANT)).toBeInTheDocument();
    expect(screen.queryByRole('article')).not.toBeInTheDocument();
  });

  it('shows a read error with a retry that listens again', async () => {
    const source = new FakeMerchantSource();
    renderDashboard(source);
    act(() => source.emit({ status: 'error', code: 'unavailable' }));

    expect(screen.getByRole('alert')).toHaveTextContent(
      'Impossible de joindre le serveur. Vérifiez votre connexion Internet et réessayez.',
    );

    expect(source.listenerCount).toBe(0);

    // The failed listener has stopped: only the retry's new listener gets the restaurants.
    source.emitRestaurants([restaurant({ id: 'r1', name: 'Chez Marco' })]);
    expect(screen.queryByRole('article')).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Réessayer' }));

    expect(card('Chez Marco')).toBeInTheDocument();
    expect(source.watchCalls).toEqual([OWNER, OWNER]);
    expect(source.listenerCount).toBe(1);
  });

  it('stops listening when it leaves the page', () => {
    const source = new FakeMerchantSource();
    const { unmount } = renderDashboard(source);

    unmount();

    expect(source.listenerCount).toBe(0);
  });
});

describe('offer switch', () => {
  it('writes only offerActive, and is disabled while saving', async () => {
    const source = new FakeMerchantSource();
    source.holdWrites = true;
    renderDashboard(source);
    act(() => source.emitRestaurants([restaurant({ id: 'r1', name: 'Chez Marco', offerActive: true })]));
    expect(within(card('Chez Marco')).getByText('Offre du jour visible par les chauffeurs')).toBeInTheDocument();

    await userEvent.click(offerSwitch('Chez Marco'));

    expect(source.offerActiveCalls).toEqual([{ restaurantId: 'r1', active: false }]);
    expect(source.offerTextCalls).toEqual([]);
    expect(offerSwitch('Chez Marco')).not.toBeChecked();
    expect(offerSwitch('Chez Marco')).toBeDisabled();
    expect(within(card('Chez Marco')).getByText('Enregistrement…')).toBeInTheDocument();

    await act(async () => {
      source.emitRestaurants([restaurant({ id: 'r1', name: 'Chez Marco', offerActive: false })]);
      source.resolveWrite({ ok: true });
    });

    expect(offerSwitch('Chez Marco')).not.toBeChecked();
    expect(offerSwitch('Chez Marco')).toBeEnabled();
    expect(within(card('Chez Marco')).getByText('Offre du jour masquée')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('goes back to the saved value with an error when the write fails', async () => {
    const source = new FakeMerchantSource();
    source.writeResult = { ok: false, code: 'permission-denied' };
    renderDashboard(source);
    act(() => source.emitRestaurants([restaurant({ id: 'r1', name: 'Chez Marco', offerActive: false })]));

    await userEvent.click(offerSwitch('Chez Marco'));

    expect(offerSwitch('Chez Marco')).not.toBeChecked();
    expect(offerSwitch('Chez Marco')).toBeEnabled();
    expect(within(card('Chez Marco')).getByRole('alert')).toHaveTextContent(
      'Cette modification a été refusée. Rechargez la page, puis réessayez.',
    );
  });

  it('says an active offer of a pending restaurant shows once it is validated', () => {
    const source = new FakeMerchantSource();
    renderDashboard(source);
    act(() => source.emitRestaurants([restaurant({ id: 'r1', name: 'Le Nouveau', validated: false, offerActive: true })]));

    expect(
      within(card('Le Nouveau')).getByText('Offre du jour activée, visible dès la validation du restaurant'),
    ).toBeInTheDocument();
  });
});

describe('offer line', () => {
  function setUp(offerText = 'Café offert') {
    const source = new FakeMerchantSource();
    renderDashboard(source);
    act(() => source.emitRestaurants([restaurant({ id: 'r1', name: 'Chez Marco', offerText })]));
    return source;
  }

  async function replaceText(text: string) {
    await userEvent.clear(offerField('Chez Marco'));
    if (text) {
      await userEvent.click(offerField('Chez Marco'));
      await userEvent.paste(text);
    }
  }

  it('can only be saved once changed', async () => {
    setUp();

    expect(offerField('Chez Marco')).toHaveValue('Café offert');
    expect(saveButton('Chez Marco')).toBeDisabled();

    await replaceText('  Café offert  ');

    expect(saveButton('Chez Marco')).toBeDisabled();
  });

  it('saves only offerText, trimmed, and says it is saved', async () => {
    const source = setUp();
    source.holdWrites = true;

    await replaceText('  Menu à 9 euros ');
    await userEvent.click(saveButton('Chez Marco'));

    expect(source.offerTextCalls).toEqual([{ restaurantId: 'r1', offerText: 'Menu à 9 euros' }]);
    expect(source.offerActiveCalls).toEqual([]);
    expect(within(card('Chez Marco')).getByRole('button', { name: 'Enregistrement…' })).toBeDisabled();
    expect(offerField('Chez Marco')).toHaveAttribute('readonly');

    await act(async () => {
      source.emitRestaurants([restaurant({ id: 'r1', name: 'Chez Marco', offerText: 'Menu à 9 euros' })]);
      source.resolveWrite({ ok: true });
    });

    expect(within(card('Chez Marco')).getByRole('status')).toHaveTextContent('Offre enregistrée.');
    expect(offerField('Chez Marco')).toHaveValue('Menu à 9 euros');
    expect(saveButton('Chez Marco')).toBeDisabled();
  });

  it('saves an empty line', async () => {
    const source = setUp();

    await replaceText('');
    await userEvent.click(saveButton('Chez Marco'));

    expect(source.offerTextCalls).toEqual([{ restaurantId: 'r1', offerText: '' }]);
  });

  it('saves with Enter instead of adding a line break', async () => {
    const source = setUp();

    await replaceText('Dessert offert');
    await userEvent.type(offerField('Chez Marco'), '{Enter}');

    expect(source.offerTextCalls).toEqual([{ restaurantId: 'r1', offerText: 'Dessert offert' }]);
  });

  it('refuses a line over 200 characters before saving', async () => {
    const source = setUp();

    await replaceText('a'.repeat(201));

    expect(within(card('Chez Marco')).getByRole('alert')).toHaveTextContent(
      "L'offre doit tenir en 200 caractères. Raccourcissez-la et réessayez.",
    );
    expect(offerField('Chez Marco')).toHaveAttribute('aria-invalid', 'true');
    expect(within(card('Chez Marco')).getByTestId('offer-length')).toHaveTextContent('201/200');
    expect(saveButton('Chez Marco')).toBeDisabled();
    await userEvent.type(offerField('Chez Marco'), '{Enter}');
    expect(source.offerTextCalls).toEqual([]);
  });

  it('accepts exactly 200 characters', async () => {
    const source = setUp();

    await replaceText('a'.repeat(200));
    await userEvent.click(saveButton('Chez Marco'));

    expect(source.offerTextCalls).toEqual([{ restaurantId: 'r1', offerText: 'a'.repeat(200) }]);
  });

  it('refuses a pasted line break before saving', async () => {
    const source = setUp();

    await replaceText('Café\noffert');

    expect(within(card('Chez Marco')).getByRole('alert')).toHaveTextContent(
      "L'offre doit tenir sur une seule ligne. Retirez les retours à la ligne et réessayez.",
    );
    expect(saveButton('Chez Marco')).toBeDisabled();
    await userEvent.type(offerField('Chez Marco'), '{Enter}');
    expect(source.offerTextCalls).toEqual([]);
  });

  it('keeps the draft and shows the error when saving fails', async () => {
    const source = setUp();
    source.writeResult = { ok: false, code: 'deadline-exceeded' };

    await replaceText('Menu à 9 euros');
    await userEvent.click(saveButton('Chez Marco'));

    expect(within(card('Chez Marco')).getByRole('alert')).toHaveTextContent(
      "Impossible de joindre le serveur : la modification n'est pas confirmée.",
    );
    expect(offerField('Chez Marco')).toHaveValue('Menu à 9 euros');
    expect(saveButton('Chez Marco')).toBeEnabled();
  });

  it('follows the server while not edited, and keeps an edit in progress', async () => {
    const source = setUp('Café offert');

    act(() => source.emitRestaurants([restaurant({ id: 'r1', name: 'Chez Marco', offerText: 'Thé offert' })]));
    expect(offerField('Chez Marco')).toHaveValue('Thé offert');

    await replaceText('Mon brouillon');
    act(() => source.emitRestaurants([restaurant({ id: 'r1', name: 'Chez Marco', offerText: 'Autre' })]));
    expect(offerField('Chez Marco')).toHaveValue('Mon brouillon');
  });
});

describe('visit count', () => {
  it('counts the visits of each restaurant on its own', async () => {
    const source = new FakeMerchantSource();
    source.counts.set('r1', { ok: true, count: 3 });
    source.counts.set('r2', { ok: true, count: 1 });
    renderDashboard(source);

    act(() =>
      source.emitRestaurants([
        restaurant({ id: 'r1', name: 'Chez Marco' }),
        restaurant({ id: 'r2', name: 'Le Nouveau', validated: false }),
      ]),
    );

    expect(await within(card('Chez Marco')).findByText('3 visites')).toBeInTheDocument();
    expect(await within(card('Le Nouveau')).findByText('1 visite')).toBeInTheDocument();
    expect(source.countCalls.sort()).toEqual(['r1', 'r2']);
  });

  it('shows loading until the count is back', async () => {
    const source = new FakeMerchantSource();
    source.holdCounts = true;
    renderDashboard(source);
    act(() => source.emitRestaurants([restaurant({ id: 'r1', name: 'Chez Marco' })]));

    expect(within(card('Chez Marco')).getByRole('status')).toHaveTextContent('Comptage des visites…');

    await act(async () => source.resolveCount({ ok: true, count: 0 }));

    expect(within(card('Chez Marco')).getByTestId('visit-count')).toHaveTextContent('0 visite');
  });

  it('shows a count error with a retry', async () => {
    const source = new FakeMerchantSource();
    source.counts.set('r1', { ok: false, code: 'permission-denied' });
    renderDashboard(source);
    act(() => source.emitRestaurants([restaurant({ id: 'r1', name: 'Chez Marco' })]));

    expect(await within(card('Chez Marco')).findByRole('alert')).toHaveTextContent(
      "Les visites de ce restaurant ne sont pas accessibles avec ce compte.",
    );

    source.counts.set('r1', { ok: true, count: 5 });
    await userEvent.click(within(card('Chez Marco')).getByRole('button', { name: 'Réessayer le comptage' }));

    expect(await within(card('Chez Marco')).findByText('5 visites')).toBeInTheDocument();
    expect(source.countCalls).toEqual(['r1', 'r1']);
  });
});

describe('MerchantRoutes', () => {
  function CurrentPath() {
    return <div data-testid="path">{useLocation().pathname}</div>;
  }

  it('shows the title and the dashboard of the signed-in merchant, and sends other paths back to it', async () => {
    const source = new FakeMerchantSource();
    render(
      <MemoryRouter initialEntries={['/merchant/visits']}>
        <AuthProvider source={new FakeAuthSource({ uid: OWNER, email: 'merchant@example.com' })}>
          <MerchantRoutesAt source={source} />
          <CurrentPath />
        </AuthProvider>
      </MemoryRouter>,
    );

    expect(await screen.findByRole('heading', { level: 1, name: 'Espace restaurateur' })).toBeInTheDocument();
    expect(screen.getByTestId('path')).toHaveTextContent('/merchant');
    expect(source.watchCalls).toEqual([OWNER]);
    act(() => source.emitRestaurants([]));
    expect(screen.getByText(NO_RESTAURANT)).toBeInTheDocument();
  });
});


function MerchantRoutesAt({ source }: { source: FakeMerchantSource }) {
  return (
    <Routes>
      <Route path="merchant/*" element={<MerchantRoutes source={source} />} />
    </Routes>
  );
}
