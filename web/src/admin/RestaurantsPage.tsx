import { useId, useMemo, useState } from 'react';
import { LoadingState } from '../core/ui/StatusViews';
import { Messages } from '../core/ui/messages';
import { AdminMessages, loadErrorMessage, writeErrorMessage } from './adminMessages';
import {
  filterRestaurants,
  sortRestaurants,
  type AdminRestaurant,
  type AdminSource,
  type OwnerResult,
  type RestaurantFilter,
} from './adminSource';
import { useOwners, useRestaurants } from './useAdminData';
import './admin.css';

const filters: ReadonlyArray<{ readonly value: RestaurantFilter; readonly label: string; readonly empty: string }> = [
  { value: 'all', label: AdminMessages.FILTER_ALL, empty: AdminMessages.EMPTY_ALL },
  { value: 'pending', label: AdminMessages.FILTER_PENDING, empty: AdminMessages.EMPTY_PENDING },
  { value: 'validated', label: AdminMessages.FILTER_VALIDATED, empty: AdminMessages.EMPTY_VALIDATED },
];

const dateFormat = new Intl.DateTimeFormat('fr-FR', { dateStyle: 'long' });

interface RestaurantsPageProps {
  readonly source: AdminSource;
}

/** `/admin`: every restaurant, pending ones first, with the button to validate or unvalidate each. */
export function RestaurantsPage({ source }: RestaurantsPageProps) {
  const state = useRestaurants(source);
  const [filter, setFilter] = useState<RestaurantFilter>('all');

  const restaurants = useMemo(() => (state.status === 'ready' ? sortRestaurants(state.restaurants) : []), [state]);
  const ownerUids = useMemo(
    () => restaurants.map((restaurant) => restaurant.ownerUid).filter((uid) => uid !== ''),
    [restaurants],
  );
  const owners = useOwners(source, ownerUids);

  return (
    <>
      <h1>{Messages.ADMIN_TITLE}</h1>
      <h2>{AdminMessages.RESTAURANTS_TITLE}</h2>
      {state.status === 'loading' && <LoadingState />}
      {state.status === 'error' && (
        <section className="admin-error">
          <p role="alert">{loadErrorMessage(state.code)}</p>
          <button type="button" onClick={state.retry}>
            {Messages.RETRY}
          </button>
        </section>
      )}
      {state.status === 'ready' && (
        <>
          {state.fromCache && (
            <p role="status" className="admin-offline">
              {AdminMessages.OFFLINE}
            </p>
          )}
          <FilterBar restaurants={restaurants} filter={filter} onChange={setFilter} />
          <RestaurantList
            restaurants={filterRestaurants(restaurants, filter)}
            empty={filters.find((option) => option.value === filter)?.empty ?? AdminMessages.EMPTY_ALL}
            owners={owners}
            source={source}
          />
        </>
      )}
    </>
  );
}

interface FilterBarProps {
  readonly restaurants: readonly AdminRestaurant[];
  readonly filter: RestaurantFilter;
  readonly onChange: (filter: RestaurantFilter) => void;
}

function FilterBar({ restaurants, filter, onChange }: FilterBarProps) {
  return (
    <div role="group" aria-label={AdminMessages.FILTER_LABEL} className="admin-filters">
      {filters.map((option) => (
        <button
          key={option.value}
          type="button"
          aria-pressed={filter === option.value}
          onClick={() => onChange(option.value)}
        >
          {option.label} ({filterRestaurants(restaurants, option.value).length})
        </button>
      ))}
    </div>
  );
}

interface RestaurantListProps {
  readonly restaurants: readonly AdminRestaurant[];
  readonly empty: string;
  readonly owners: ReadonlyMap<string, OwnerResult>;
  readonly source: AdminSource;
}

function RestaurantList({ restaurants, empty, owners, source }: RestaurantListProps) {
  if (restaurants.length === 0) return <p className="admin-empty">{empty}</p>;
  return (
    <ul className="admin-list">
      {restaurants.map((restaurant) => (
        <li key={restaurant.id}>
          <RestaurantRow
            restaurant={restaurant}
            // A restaurant without an owner uid can have no profile.
            owner={restaurant.ownerUid ? owners.get(restaurant.ownerUid) : { ok: true, owner: null }}
            source={source}
          />
        </li>
      ))}
    </ul>
  );
}

interface RestaurantRowProps {
  readonly restaurant: AdminRestaurant;
  /** Undefined while the owner's profile is being read. */
  readonly owner: OwnerResult | undefined;
  readonly source: AdminSource;
}

function RestaurantRow({ restaurant, owner, source }: RestaurantRowProps) {
  const headingId = useId();
  const [confirming, setConfirming] = useState(false);
  const [saving, setSaving] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const target = !restaurant.validated;
  const name = restaurant.name || AdminMessages.NOT_PROVIDED;

  const confirm = async () => {
    setSaving(true);
    setErrorMessage(null);
    const result = await source.setValidated(restaurant.id, target);
    // On success the listener moves the row; the buttons only need resetting.
    setSaving(false);
    setConfirming(false);
    if (!result.ok) setErrorMessage(writeErrorMessage(result.code));
  };

  return (
    <article aria-labelledby={headingId} className="admin-row">
      <header className="admin-row-header">
        <h3 id={headingId}>{name}</h3>
        <span className={restaurant.validated ? 'admin-badge admin-badge-validated' : 'admin-badge'}>
          {restaurant.validated ? AdminMessages.STATUS_VALIDATED : AdminMessages.STATUS_PENDING}
        </span>
      </header>
      <dl className="admin-fields">
        <Field label={AdminMessages.ADDRESS} value={restaurant.address} />
        <Field label={AdminMessages.PARKING} value={restaurant.parkingInfo} />
        <Field label={AdminMessages.OFFER} value={restaurant.offerText} />
        <Field
          label={AdminMessages.OFFER_STATUS}
          value={restaurant.offerActive ? AdminMessages.OFFER_ACTIVE : AdminMessages.OFFER_INACTIVE}
        />
        <Field
          label={AdminMessages.CREATED_AT}
          value={restaurant.createdAt ? dateFormat.format(restaurant.createdAt) : AdminMessages.UNKNOWN_DATE}
        />
        <div>
          <dt>{AdminMessages.OWNER}</dt>
          <OwnerDetails owner={owner} />
        </div>
      </dl>
      {errorMessage && (
        <p role="alert" className="error">
          {errorMessage}
        </p>
      )}
      {confirming ? (
        <div className="admin-confirm">
          <p>{target ? AdminMessages.confirmValidate(name) : AdminMessages.confirmUnvalidate(name)}</p>
          <button type="button" onClick={() => void confirm()} disabled={saving}>
            {saving ? AdminMessages.SAVING : AdminMessages.CONFIRM}
          </button>
          <button type="button" onClick={() => setConfirming(false)} disabled={saving}>
            {AdminMessages.CANCEL}
          </button>
        </div>
      ) : (
        <button
          type="button"
          onClick={() => {
            setErrorMessage(null);
            setConfirming(true);
          }}
        >
          {target ? AdminMessages.VALIDATE : AdminMessages.UNVALIDATE}
        </button>
      )}
    </article>
  );
}

function Field({ label, value }: { readonly label: string; readonly value: string }) {
  return (
    <div>
      <dt>{label}</dt>
      <dd>{value || AdminMessages.NOT_PROVIDED}</dd>
    </div>
  );
}

function OwnerDetails({ owner }: { readonly owner: OwnerResult | undefined }) {
  if (!owner) return <dd>{AdminMessages.OWNER_LOADING}</dd>;
  if (!owner.ok) return <dd>{AdminMessages.OWNER_UNAVAILABLE}</dd>;
  if (!owner.owner) return <dd>{AdminMessages.OWNER_UNKNOWN}</dd>;
  return (
    <dd>
      {owner.owner.name || AdminMessages.NOT_PROVIDED}
      <br />
      {owner.owner.email || AdminMessages.NOT_PROVIDED}
    </dd>
  );
}
