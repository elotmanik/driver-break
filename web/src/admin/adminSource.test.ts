import { filterRestaurants, sortRestaurants } from './adminSource';
import { restaurant } from './fakeAdminSource';

const ids = (list: ReadonlyArray<{ id: string }>) => list.map((item) => item.id);

describe('sortRestaurants', () => {
  it('puts every pending restaurant before the validated ones', () => {
    const sorted = sortRestaurants([
      restaurant({ id: 'validated-old', validated: true, createdAt: new Date('2026-01-01') }),
      restaurant({ id: 'pending-new', createdAt: new Date('2026-06-01') }),
      restaurant({ id: 'validated-new', validated: true, createdAt: new Date('2026-05-01') }),
      restaurant({ id: 'pending-old', createdAt: new Date('2026-02-01') }),
    ]);

    expect(ids(sorted)).toEqual(['pending-old', 'pending-new', 'validated-old', 'validated-new']);
  });

  it('puts a restaurant without a known date last in its group, then sorts by name', () => {
    const sorted = sortRestaurants([
      restaurant({ id: 'b', name: 'Bistrot', createdAt: null }),
      restaurant({ id: 'a', name: 'Auberge', createdAt: null }),
      restaurant({ id: 'dated', createdAt: new Date('2026-02-01') }),
    ]);

    expect(ids(sorted)).toEqual(['dated', 'a', 'b']);
  });

  it('does not change the list it is given', () => {
    const list = [restaurant({ id: 'v', validated: true }), restaurant({ id: 'p' })];

    sortRestaurants(list);

    expect(ids(list)).toEqual(['v', 'p']);
  });
});

describe('filterRestaurants', () => {
  const list = [restaurant({ id: 'p' }), restaurant({ id: 'v', validated: true })];

  it.each([
    ['all', ['p', 'v']],
    ['pending', ['p']],
    ['validated', ['v']],
  ] as const)('keeps %s restaurants', (filter, expected) => {
    expect(ids(filterRestaurants(list, filter))).toEqual(expected);
  });
});
