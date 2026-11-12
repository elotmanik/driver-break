import { MAX_OFFER_TEXT_LENGTH, validateOfferText } from './offerText';

describe('validateOfferText', () => {
  it('accepts an empty line', () => {
    expect(validateOfferText('')).toEqual({ ok: true, text: '' });
    expect(validateOfferText('   ')).toEqual({ ok: true, text: '' });
  });

  it('trims the line', () => {
    expect(validateOfferText('  Café offert  ')).toEqual({ ok: true, text: 'Café offert' });
  });

  it(`accepts exactly ${MAX_OFFER_TEXT_LENGTH} characters, after trimming`, () => {
    const line = 'a'.repeat(MAX_OFFER_TEXT_LENGTH);
    expect(validateOfferText(` ${line} `)).toEqual({ ok: true, text: line });
  });

  it(`refuses ${MAX_OFFER_TEXT_LENGTH + 1} characters`, () => {
    expect(validateOfferText('a'.repeat(MAX_OFFER_TEXT_LENGTH + 1))).toEqual({ ok: false, reason: 'tooLong' });
  });

  it('counts UTF-16 code units, like the Android dashboard', () => {
    expect(validateOfferText('😀'.repeat(100))).toEqual({ ok: true, text: '😀'.repeat(100) });
    expect(validateOfferText(`${'😀'.repeat(100)}a`)).toEqual({ ok: false, reason: 'tooLong' });
  });

  it.each(['a\nb', 'a\r\nb', 'a\rb', 'a\u2028b', 'a\u2029b', 'a\u0085b', 'offre\n'])(
    'refuses a line break in %j',
    (raw) => {
      expect(validateOfferText(raw)).toEqual({ ok: false, reason: 'lineBreak' });
    },
  );
});
