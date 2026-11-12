import { parseRestaurant } from './firestoreMerchantSource';

const stored = {
  id: 'r1',
  ownerUid: 'merchant-1',
  name: 'Chez Marco',
  address: '3 rue Marco, Paris',
  parkingInfo: 'stationnement souvent disponible',
  offerText: 'Café offert',
  offerActive: true,
  validated: false,
};

describe('parseRestaurant', () => {
  it('keeps only what the dashboard shows', () => {
    expect(parseRestaurant('r1', stored)).toEqual({
      id: 'r1',
      name: 'Chez Marco',
      address: '3 rue Marco, Paris',
      validated: false,
      offerActive: true,
      offerText: 'Café offert',
    });
  });

  it.each(['name', 'address', 'validated', 'offerActive', 'offerText'])('rejects a missing %s', (field) => {
    const { [field as keyof typeof stored]: _removed, ...rest } = stored;
    void _removed;
    expect(parseRestaurant('r1', rest)).toBeNull();
  });

  it('rejects a field of the wrong type', () => {
    expect(parseRestaurant('r1', { ...stored, offerActive: 'yes' })).toBeNull();
  });
});
