import { useId, useState, type FormEvent, type KeyboardEvent } from 'react';
import { merchantErrorMessage, MerchantMessages } from './merchantMessages';
import type { MerchantRestaurant, MerchantSource } from './merchantSource';
import { MAX_OFFER_TEXT_LENGTH, validateOfferText } from './offerText';
import { VisitCount } from './VisitCount';

interface RestaurantCardProps {
  readonly source: MerchantSource;
  readonly restaurant: MerchantRestaurant;
}

/** One restaurant: its validation state, today's offer switch and line, and its visit count. */
export function RestaurantCard({ source, restaurant }: RestaurantCardProps) {
  const titleId = useId();
  const hintId = useId();
  // The value asked for while the switch write is on its way, then null again.
  const [pendingActive, setPendingActive] = useState<boolean | null>(null);
  const [switchError, setSwitchError] = useState<string | null>(null);
  // Null while the merchant has not edited the line: the saved text is shown, and follows the server.
  const [draft, setDraft] = useState<string | null>(null);
  const [savingText, setSavingText] = useState(false);
  const [textError, setTextError] = useState<string | null>(null);
  const [textSaved, setTextSaved] = useState(false);

  const offerActive = pendingActive ?? restaurant.offerActive;
  const shownText = draft ?? restaurant.offerText;
  const check = validateOfferText(shownText);
  const textChanged = check.ok && check.text !== restaurant.offerText;
  const validationMessage = check.ok
    ? null
    : check.reason === 'lineBreak'
      ? MerchantMessages.OFFER_LINE_BREAK
      : MerchantMessages.OFFER_TOO_LONG;

  const handleSwitch = async (active: boolean) => {
    if (pendingActive !== null) return;
    setPendingActive(active);
    setSwitchError(null);
    const result = await source.setOfferActive(restaurant.id, active);
    // The listener already shows the local value. A refused write is rolled back by Firestore.
    // Offline, the write stays queued after the timeout: the switch can keep the new value while
    // the message says it is not confirmed, and the listener follows once the server answers.
    setPendingActive(null);
    if (!result.ok) setSwitchError(merchantErrorMessage('write', result.code));
  };

  const saveText = async () => {
    // Refused before any write: the same limits as firestore.rules.
    if (savingText || !check.ok || !textChanged) return;
    setSavingText(true);
    setTextError(null);
    setTextSaved(false);
    const result = await source.setOfferText(restaurant.id, check.text);
    setSavingText(false);
    if (result.ok) {
      setDraft(null);
      setTextSaved(true);
    } else {
      setTextError(merchantErrorMessage('write', result.code));
    }
  };

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    void saveText();
  };

  // One line: Enter saves instead of adding a line break.
  const handleKeyDown = (event: KeyboardEvent<HTMLTextAreaElement>) => {
    if (event.key === 'Enter' && !event.nativeEvent.isComposing) {
      event.preventDefault();
      void saveText();
    }
  };

  const switchStatus = !offerActive
    ? MerchantMessages.OFFER_HIDDEN
    : restaurant.validated
      ? MerchantMessages.OFFER_VISIBLE
      : MerchantMessages.OFFER_ON_PENDING;

  return (
    <article className="restaurant" aria-labelledby={titleId}>
      <h2 id={titleId}>{restaurant.name}</h2>
      <p className="address">{restaurant.address}</p>
      {!restaurant.validated && (
        <p className="pending">
          <span className="badge">{MerchantMessages.PENDING}</span> {MerchantMessages.PENDING_DETAIL}
        </p>
      )}

      <div className="offer-switch">
        <label>
          <input
            type="checkbox"
            role="switch"
            checked={offerActive}
            disabled={pendingActive !== null}
            onChange={(event) => void handleSwitch(event.target.checked)}
          />
          {MerchantMessages.OFFER_SWITCH}
        </label>
        <p className="muted" aria-live="polite">
          {pendingActive !== null ? MerchantMessages.SAVING : switchStatus}
        </p>
        {switchError && (
          <p role="alert" className="error">
            {switchError}
          </p>
        )}
      </div>

      <form className="form offer-form" onSubmit={handleSubmit} noValidate>
        <label>
          {MerchantMessages.OFFER_LABEL}
          <textarea
            rows={1}
            value={shownText}
            readOnly={savingText}
            aria-invalid={!check.ok}
            aria-describedby={hintId}
            onKeyDown={handleKeyDown}
            onChange={(event) => {
              setDraft(event.target.value);
              setTextSaved(false);
              setTextError(null);
            }}
          />
        </label>
        <p id={hintId} className="muted">
          {MerchantMessages.OFFER_HINT}{' '}
          <span data-testid="offer-length">
            {shownText.trim().length}/{MAX_OFFER_TEXT_LENGTH}
          </span>
        </p>
        {validationMessage && (
          <p role="alert" className="error">
            {validationMessage}
          </p>
        )}
        {textError && (
          <p role="alert" className="error">
            {textError}
          </p>
        )}
        {textSaved && (
          <p role="status" className="success">
            {MerchantMessages.OFFER_SAVED}
          </p>
        )}
        <button type="submit" disabled={savingText || !textChanged}>
          {savingText ? MerchantMessages.SAVING : MerchantMessages.OFFER_SAVE}
        </button>
      </form>

      <VisitCount source={source} restaurantId={restaurant.id} />
    </article>
  );
}
