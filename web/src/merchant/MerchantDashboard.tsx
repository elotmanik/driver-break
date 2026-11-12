import { useCallback, useEffect, useState } from 'react';
import { ErrorState, LoadingState } from '../core/ui/StatusViews';
import { merchantErrorMessage, MerchantMessages } from './merchantMessages';
import type { MerchantSource, RestaurantsUpdate } from './merchantSource';
import { RestaurantCard } from './RestaurantCard';

interface MerchantDashboardProps {
  readonly source: MerchantSource;
  readonly ownerUid: string;
}

interface LoadedUpdate {
  readonly attempt: number;
  readonly update: RestaurantsUpdate;
}

/** `/merchant`: the signed-in merchant's restaurants, validated or not. */
export function MerchantDashboard({ source, ownerUid }: MerchantDashboardProps) {
  const [attempt, setAttempt] = useState(0);
  const [loaded, setLoaded] = useState<LoadedUpdate | null>(null);

  useEffect(
    () => source.watchRestaurants(ownerUid, (update) => setLoaded({ attempt, update })),
    [source, ownerUid, attempt],
  );

  const retry = useCallback(() => setAttempt((value) => value + 1), []);

  // A retry shows loading again until its own listener has answered.
  const update: RestaurantsUpdate = loaded && loaded.attempt === attempt ? loaded.update : { status: 'loading' };
  switch (update.status) {
    case 'loading':
      return <LoadingState />;
    case 'error':
      return (
        <ErrorState
          title={MerchantMessages.RESTAURANTS_ERROR_TITLE}
          message={merchantErrorMessage('read', update.code)}
          onRetry={retry}
        />
      );
    case 'ready':
      if (update.restaurants.length === 0) {
        return <p className="empty">{MerchantMessages.NO_RESTAURANT}</p>;
      }
      return (
        <div className="restaurants">
          {update.restaurants.map((restaurant) => (
            <RestaurantCard key={restaurant.id} source={source} restaurant={restaurant} />
          ))}
        </div>
      );
  }
}
