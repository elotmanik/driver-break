import { act, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router';
import AdminRoutes from './AdminRoutes';
import { FakeAdminSource, restaurant } from './fakeAdminSource';

const marie = { name: 'Marie Martin', email: 'marie@example.com' };
const paul = { name: 'Paul Durand', email: 'paul@example.com' };

function CurrentPath() {
  return <div data-testid="path">{useLocation().pathname}</div>;
}

function renderAdmin(source: FakeAdminSource, path = '/admin') {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="admin/*" element={<AdminRoutes source={source} />} />
      </Routes>
      <CurrentPath />
    </MemoryRouter>,
  );
}

function sourceWithOwners(): FakeAdminSource {
  const source = new FakeAdminSource();
  source.owners.set('marie', { ok: true, owner: marie });
  source.owners.set('paul', { ok: true, owner: paul });
  return source;
}

const rows = () => screen.getAllByRole('article');
const rowNames = () => rows().map((row) => within(row).getByRole('heading', { level: 3 }).textContent);
const row = (name: string) => screen.getByRole('article', { name });
const filter = (name: RegExp) => screen.getByRole('button', { name });

describe('the admin restaurant list', () => {
  it('shows a loading state until the first list arrives', () => {
    renderAdmin(sourceWithOwners());

    expect(screen.getByRole('heading', { level: 1, name: 'Administration' })).toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent('Chargement…');
    expect(screen.queryByRole('article')).not.toBeInTheDocument();
  });

  it('shows every restaurant, pending ones first', () => {
    const source = sourceWithOwners();
    renderAdmin(source);

    act(() =>
      source.emit([
        restaurant({ id: 'v1', name: 'Validé ancien', validated: true, createdAt: new Date('2026-01-01') }),
        restaurant({ id: 'p2', name: 'En attente récent', createdAt: new Date('2026-04-01') }),
        restaurant({ id: 'p1', name: 'En attente ancien', createdAt: new Date('2026-02-01') }),
      ]),
    );

    expect(rowNames()).toEqual(['En attente ancien', 'En attente récent', 'Validé ancien']);
    expect(filter(/^Tous/)).toHaveAttribute('aria-pressed', 'true');
    expect(filter(/^Tous/)).toHaveTextContent('Tous (3)');
    expect(filter(/^En attente/)).toHaveTextContent('En attente (2)');
    expect(filter(/^Validés/)).toHaveTextContent('Validés (1)');
  });

  it('filters pending and validated restaurants', async () => {
    const source = sourceWithOwners();
    renderAdmin(source);
    act(() =>
      source.emit([
        restaurant({ id: 'p', name: 'Pending' }),
        restaurant({ id: 'v', name: 'Validated', validated: true }),
      ]),
    );

    await userEvent.click(filter(/^Validés/));

    expect(rowNames()).toEqual(['Validated']);
    expect(filter(/^Validés/)).toHaveAttribute('aria-pressed', 'true');
    expect(filter(/^Tous/)).toHaveAttribute('aria-pressed', 'false');

    await userEvent.click(filter(/^En attente/));

    expect(rowNames()).toEqual(['Pending']);
  });

  it('shows the empty state of each filter', async () => {
    const source = sourceWithOwners();
    renderAdmin(source);
    act(() => source.emit([restaurant({ id: 'v', validated: true })]));

    await userEvent.click(filter(/^En attente/));

    expect(screen.getByText("Aucun restaurant n'attend de validation.")).toBeInTheDocument();
    expect(screen.queryByRole('article')).not.toBeInTheDocument();
  });

  it('shows every field of a restaurant', () => {
    const source = sourceWithOwners();
    renderAdmin(source);

    act(() =>
      source.emit([
        restaurant({
          id: 'r',
          ownerUid: 'marie',
          name: 'Chez Marie',
          address: '12 rue des Lilas, 75011 Paris',
          parkingInfo: 'places devant le restaurant',
          offerText: 'Dessert offert',
          offerActive: false,
          createdAt: new Date('2026-03-15T12:00:00Z'),
        }),
      ]),
    );

    const card = row('Chez Marie');
    expect(card).toHaveTextContent('En attente');
    expect(card).toHaveTextContent('12 rue des Lilas, 75011 Paris');
    expect(card).toHaveTextContent('places devant le restaurant');
    expect(card).toHaveTextContent('Dessert offert');
    expect(card).toHaveTextContent("État de l'offreDésactivée");
    expect(card).toHaveTextContent('15 mars 2026');
  });

  it("shows the owner's name and email, reading each owner once", async () => {
    const source = sourceWithOwners();
    renderAdmin(source);

    act(() =>
      source.emit([
        restaurant({ id: 'a', name: 'A', ownerUid: 'marie' }),
        restaurant({ id: 'b', name: 'B', ownerUid: 'marie' }),
        restaurant({ id: 'c', name: 'C', ownerUid: 'paul' }),
      ]),
    );

    expect(await within(row('A')).findByText(/Marie Martin/)).toHaveTextContent('marie@example.com');
    expect(within(row('B')).getByText(/Marie Martin/)).toBeInTheDocument();
    expect(within(row('C')).getByText(/Paul Durand/)).toHaveTextContent('paul@example.com');
    expect([...source.ownerCalls].sort()).toEqual(['marie', 'paul']);

    // A live update with the same owners does not read them again.
    act(() => source.emit([restaurant({ id: 'a', name: 'A', ownerUid: 'marie', validated: true })]));
    expect([...source.ownerCalls].sort()).toEqual(['marie', 'paul']);
  });

  it('shows "Propriétaire inconnu" when the owner has no profile or no uid', async () => {
    const source = sourceWithOwners();
    source.owners.set('ghost', { ok: true, owner: null });
    renderAdmin(source);

    act(() =>
      source.emit([
        restaurant({ id: 'a', name: 'Sans profil', ownerUid: 'ghost' }),
        restaurant({ id: 'b', name: 'Sans uid', ownerUid: '' }),
      ]),
    );

    expect(await within(row('Sans profil')).findByText('Propriétaire inconnu')).toBeInTheDocument();
    expect(within(row('Sans uid')).getByText('Propriétaire inconnu')).toBeInTheDocument();
    expect(source.ownerCalls).toEqual(['ghost']);
  });

  it('shows the owner as loading, then as unavailable when the profile cannot be read', async () => {
    const source = sourceWithOwners();
    source.owners.set('broken', { ok: false, code: 'unavailable' });
    renderAdmin(source);

    act(() =>
      source.emit([
        restaurant({ id: 'a', name: 'Lent', ownerUid: 'slow' }),
        restaurant({ id: 'b', name: 'Illisible', ownerUid: 'broken' }),
      ]),
    );

    expect(within(row('Lent')).getByText('Chargement du propriétaire…')).toBeInTheDocument();
    expect(await within(row('Illisible')).findByText('Propriétaire indisponible pour le moment.')).toBeInTheDocument();
  });

  it('updates live when the listener reports a change', () => {
    const source = sourceWithOwners();
    renderAdmin(source);
    act(() => source.emit([restaurant({ id: 'r', name: 'Chez Test' })]));
    expect(within(row('Chez Test')).getByRole('button', { name: 'Valider' })).toBeInTheDocument();

    act(() =>
      source.emit([
        restaurant({ id: 'r', name: 'Chez Test', validated: true }),
        restaurant({ id: 'n', name: 'Nouveau' }),
      ]),
    );

    expect(rowNames()).toEqual(['Nouveau', 'Chez Test']);
    expect(within(row('Chez Test')).getByRole('button', { name: 'Retirer la validation' })).toBeInTheDocument();
  });

  it('warns that the list may be out of date when it comes from the cache', () => {
    const source = sourceWithOwners();
    renderAdmin(source);

    act(() => source.emit([restaurant({ id: 'r' })], true));

    expect(screen.getByRole('status')).toHaveTextContent("Hors ligne : la liste n'est peut-être pas à jour.");

    act(() => source.emit([restaurant({ id: 'r' })], false));

    expect(screen.queryByRole('status')).not.toBeInTheDocument();
  });

  it('shows a load error with the shared mapping, and listens again on retry', async () => {
    const source = sourceWithOwners();
    renderAdmin(source);

    act(() => source.fail('permission-denied'));

    expect(screen.getByRole('alert')).toHaveTextContent("Ce compte n'a pas accès à la liste des restaurants.");
    expect(screen.queryByRole('article')).not.toBeInTheDocument();
    const watches = source.watchCount;

    await userEvent.click(screen.getByRole('button', { name: 'Réessayer' }));

    expect(source.watchCount).toBe(watches + 1);
    expect(source.listenerCount).toBe(1);
    expect(screen.getByRole('status')).toHaveTextContent('Chargement…');
    act(() => source.emit([restaurant({ id: 'r', name: 'Retour' })]));
    expect(rowNames()).toEqual(['Retour']);
  });

  it('sends any other /admin path back to /admin', () => {
    renderAdmin(sourceWithOwners(), '/admin/restaurants');

    expect(screen.getByTestId('path')).toHaveTextContent(/^\/admin$/);
  });
});

describe('validating a restaurant', () => {
  function renderOne(validated: boolean) {
    const source = sourceWithOwners();
    renderAdmin(source);
    act(() =>
      source.emit([
        restaurant({ id: 'r', name: 'Chez Test', validated }),
        restaurant({ id: 'other', name: 'Autre', validated: !validated }),
      ]),
    );
    return source;
  }

  it('only offers "Valider" on pending rows and "Retirer la validation" on validated rows', () => {
    renderOne(false);

    expect(within(row('Chez Test')).getByRole('button', { name: 'Valider' })).toBeEnabled();
    expect(within(row('Chez Test')).queryByRole('button', { name: 'Retirer la validation' })).not.toBeInTheDocument();
    expect(within(row('Autre')).getByRole('button', { name: 'Retirer la validation' })).toBeEnabled();
    expect(within(row('Autre')).queryByRole('button', { name: 'Valider' })).not.toBeInTheDocument();
  });

  it('asks for a confirmation before writing anything', async () => {
    const source = renderOne(false);

    await userEvent.click(within(row('Chez Test')).getByRole('button', { name: 'Valider' }));

    expect(row('Chez Test')).toHaveTextContent('Valider « Chez Test » ?');
    expect(within(row('Chez Test')).queryByRole('button', { name: 'Valider' })).not.toBeInTheDocument();
    expect(source.writeCalls).toEqual([]);

    await userEvent.click(within(row('Chez Test')).getByRole('button', { name: 'Annuler' }));

    expect(within(row('Chez Test')).getByRole('button', { name: 'Valider' })).toBeInTheDocument();
    expect(source.writeCalls).toEqual([]);
  });

  it('writes validated true on confirmation, disables the buttons while saving, then moves the row', async () => {
    const source = renderOne(false);
    await userEvent.click(within(row('Chez Test')).getByRole('button', { name: 'Valider' }));

    await userEvent.click(within(row('Chez Test')).getByRole('button', { name: 'Confirmer' }));

    expect(source.writeCalls).toEqual([{ id: 'r', validated: true }]);
    expect(within(row('Chez Test')).getByRole('button', { name: 'Enregistrement…' })).toBeDisabled();
    expect(within(row('Chez Test')).getByRole('button', { name: 'Annuler' })).toBeDisabled();

    await act(async () => source.answerWrite({ ok: true }));

    expect(row('Chez Test')).toHaveTextContent('Validé');
    expect(within(row('Chez Test')).getByRole('button', { name: 'Retirer la validation' })).toBeEnabled();
    expect(rowNames()).toEqual(['Autre', 'Chez Test']);
    await userEvent.click(filter(/^En attente/));
    expect(screen.getByText("Aucun restaurant n'attend de validation.")).toBeInTheDocument();
  });

  it('writes validated false when the validation is withdrawn', async () => {
    const source = renderOne(true);
    await userEvent.click(within(row('Chez Test')).getByRole('button', { name: 'Retirer la validation' }));

    expect(row('Chez Test')).toHaveTextContent('Retirer la validation de « Chez Test » ?');
    await userEvent.click(within(row('Chez Test')).getByRole('button', { name: 'Confirmer' }));
    await act(async () => source.answerWrite({ ok: true }));

    expect(source.writeCalls).toEqual([{ id: 'r', validated: false }]);
    expect(within(row('Chez Test')).getByRole('button', { name: 'Valider' })).toBeEnabled();
    await userEvent.click(filter(/^Validés/));
    expect(screen.getByText("Aucun restaurant n'est validé pour le moment.")).toBeInTheDocument();
  });

  it.each([
    ['permission-denied', "Ce compte n'a pas le droit de modifier ce restaurant."],
    ['unavailable', "Hors ligne : la modification n'a pas été enregistrée."],
  ])('shows the %s error on the row and keeps it unchanged', async (code, message) => {
    const source = renderOne(false);
    await userEvent.click(within(row('Chez Test')).getByRole('button', { name: 'Valider' }));
    await userEvent.click(within(row('Chez Test')).getByRole('button', { name: 'Confirmer' }));

    await act(async () => source.answerWrite({ ok: false, code }));

    expect(within(row('Chez Test')).getByRole('alert')).toHaveTextContent(message);
    expect(row('Chez Test')).toHaveTextContent('En attente');
    expect(within(row('Chez Test')).getByRole('button', { name: 'Valider' })).toBeEnabled();
    expect(within(row('Autre')).queryByRole('alert')).not.toBeInTheDocument();

    // Trying again clears the old error.
    await userEvent.click(within(row('Chez Test')).getByRole('button', { name: 'Valider' }));
    expect(within(row('Chez Test')).queryByRole('alert')).not.toBeInTheDocument();
  });
});
