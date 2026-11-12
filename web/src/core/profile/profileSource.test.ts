import { parseRole } from './profileSource';

describe('parseRole', () => {
  it.each(['admin', 'merchant', 'driver'])('accepts %s', (role) => {
    expect(parseRole(role)).toBe(role);
  });

  it.each([undefined, null, '', 'Admin', 'owner', 1])('rejects %s', (value) => {
    expect(parseRole(value)).toBeNull();
  });
});
