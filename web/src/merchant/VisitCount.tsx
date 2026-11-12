import { useCallback, useEffect, useState } from 'react';
import { merchantErrorMessage, MerchantMessages, visitCountLabel } from './merchantMessages';
import type { CountResult, MerchantSource } from './merchantSource';

interface VisitCountProps {
  readonly source: MerchantSource;
  readonly restaurantId: string;
}

interface LoadedCount {
  readonly attempt: number;
  readonly result: CountResult;
}

/** The restaurant's visit count, from an aggregate query, with a retry when it fails. */
export function VisitCount({ source, restaurantId }: VisitCountProps) {
  const [attempt, setAttempt] = useState(0);
  const [loaded, setLoaded] = useState<LoadedCount | null>(null);

  useEffect(() => {
    let current = true;
    void source.countVisits(restaurantId).then((result) => {
      if (current) setLoaded({ attempt, result });
    });
    return () => {
      current = false;
    };
  }, [source, restaurantId, attempt]);

  const retry = useCallback(() => setAttempt((value) => value + 1), []);

  // A retry shows loading again until its own count is back.
  if (!loaded || loaded.attempt !== attempt) {
    return (
      <p className="visits" role="status">
        {MerchantMessages.VISITS_LOADING}
      </p>
    );
  }
  if (!loaded.result.ok) {
    return (
      <div className="visits">
        <p role="alert" className="error">
          {merchantErrorMessage('count', loaded.result.code)}
        </p>
        <button type="button" onClick={retry}>
          {MerchantMessages.VISITS_RETRY}
        </button>
      </div>
    );
  }
  return (
    <p className="visits" data-testid="visit-count">
      {visitCountLabel(loaded.result.count)}
    </p>
  );
}
