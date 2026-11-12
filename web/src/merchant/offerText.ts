/** Offer line length enforced by `validRestaurantFields` in firestore.rules, as on the Android dashboard. */
export const MAX_OFFER_TEXT_LENGTH = 200;

const LINE_BREAK = /[\n\r\v\f\u0085\u2028\u2029]/;

export type OfferTextCheck =
  | { readonly ok: true; readonly text: string }
  | { readonly ok: false; readonly reason: 'lineBreak' | 'tooLong' };

/**
 * The offer line to save, trimmed, or why it is refused. An empty line is allowed:
 * the offer then has no text. The length is counted in UTF-16 code units, like the
 * Android dashboard.
 */
export function validateOfferText(raw: string): OfferTextCheck {
  if (LINE_BREAK.test(raw)) return { ok: false, reason: 'lineBreak' };
  const text = raw.trim();
  if (text.length > MAX_OFFER_TEXT_LENGTH) return { ok: false, reason: 'tooLong' };
  return { ok: true, text };
}
