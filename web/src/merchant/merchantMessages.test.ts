import { merchantErrorMessage, visitCountLabel } from './merchantMessages';

describe('visitCountLabel', () => {
  it.each([
    [0, '0 visite'],
    [1, '1 visite'],
    [2, '2 visites'],
  ])('labels %i', (count, label) => {
    expect(visitCountLabel(count)).toBe(label);
  });
});

describe('merchantErrorMessage', () => {
  it.each(['read', 'write', 'count'] as const)('tells the %s failure apart from offline and denied', (action) => {
    const offline = merchantErrorMessage(action, 'unavailable');
    const denied = merchantErrorMessage(action, 'permission-denied');
    const other = merchantErrorMessage(action, 'unknown');

    expect(offline).toContain('Vérifiez votre connexion Internet');
    expect(merchantErrorMessage(action, 'deadline-exceeded')).toBe(offline);
    expect(new Set([offline, denied, other]).size).toBe(3);
  });

  it('says an offline write is not confirmed', () => {
    expect(merchantErrorMessage('write', 'deadline-exceeded')).toContain("la modification n'est pas confirmée");
  });
});
