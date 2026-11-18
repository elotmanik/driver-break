// TEST ONLY – NEVER USE IN PRODUCTION.
//
// Geohash helpers for the fixtures, ported line by line from the app's
// app/src/main/kotlin/com/elotmanik/driverbreak/core/geo/Geo.kt, so the generator writes the same
// geohashes as the app and the seed check replays the same range queries as the driver search.

const BASE32 = '0123456789bcdefghjkmnpqrstuvwxyz';
const EARTH_MERI_CIRCUMFERENCE = 40_007_860.0;
const METERS_PER_DEGREE_LATITUDE = 110_574.0;
const BITS_PER_CHAR = 5;
const MAXIMUM_BITS_PRECISION = 22 * BITS_PER_CHAR;
const EARTH_EQ_RADIUS = 6_378_137.0;
const E2 = 0.00669447819799;
const EPSILON = 1e-12;
const EARTH_RADIUS_METERS = 6_371_000.0;

/** The app's search band: the nearest partner between 200 and 500 m (PartnerSearchLimits.kt). */
export const MIN_SEARCH_RADIUS_METERS = 200;
export const MAX_SEARCH_RADIUS_METERS = 500;
export const GEOHASH_PRECISION = 10;

/** Geo.geohashForLocation. */
export function geohash(latitude, longitude, precision = GEOHASH_PRECISION) {
  let latRange = [-90, 90];
  let lonRange = [-180, 180];
  let hash = '';
  let bits = 0;
  let value = 0;
  let evenBit = true;
  while (hash.length < precision) {
    const range = evenBit ? lonRange : latRange;
    const coordinate = evenBit ? longitude : latitude;
    const mid = (range[0] + range[1]) / 2;
    value <<= 1;
    if (coordinate > mid) {
      value |= 1;
      if (evenBit) lonRange = [mid, range[1]];
      else latRange = [mid, range[1]];
    } else if (evenBit) {
      lonRange = [range[0], mid];
    } else {
      latRange = [range[0], mid];
    }
    evenBit = !evenBit;
    if (++bits === 5) {
      hash += BASE32[value];
      bits = 0;
      value = 0;
    }
  }
  return hash;
}

/** Geo.distanceMeters: haversine on a 6 371 km sphere, like the app. */
export function distanceMeters(lat1, lng1, lat2, lng2) {
  const rad = (d) => (d * Math.PI) / 180;
  const dLat = rad(lat2 - lat1);
  const dLng = rad(lng2 - lng1);
  const a = Math.sin(dLat / 2) ** 2 + Math.cos(rad(lat1)) * Math.cos(rad(lat2)) * Math.sin(dLng / 2) ** 2;
  return EARTH_RADIUS_METERS * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
}

function metersToLongitudeDegrees(distance, latitude) {
  const radians = (latitude * Math.PI) / 180;
  const numerator = (Math.cos(radians) * EARTH_EQ_RADIUS * Math.PI) / 180;
  const denominator = 1 / Math.sqrt(1 - E2 * Math.sin(radians) * Math.sin(radians));
  const delta = numerator * denominator;
  if (delta < EPSILON) return distance > 0 ? 360 : 0;
  return Math.min(360, distance / delta);
}

function longitudeBitsForResolution(resolution, latitude) {
  const degrees = metersToLongitudeDegrees(resolution, latitude);
  return Math.abs(degrees) > 0.000001 ? Math.max(1, Math.log2(360 / degrees)) : 1;
}

const latitudeBitsForResolution = (resolution) =>
  Math.min(Math.log2(EARTH_MERI_CIRCUMFERENCE / 2 / resolution), MAXIMUM_BITS_PRECISION);

function wrapLongitude(longitude) {
  if (longitude >= -180 && longitude <= 180) return longitude;
  const adjusted = longitude + 180;
  return adjusted > 0 ? (adjusted % 360) - 180 : 180 - (-adjusted % 360);
}

function boundingBoxBits(latitude, size) {
  const latitudeDelta = size / METERS_PER_DEGREE_LATITUDE;
  const latitudeNorth = Math.min(90, latitude + latitudeDelta);
  const latitudeSouth = Math.max(-90, latitude - latitudeDelta);
  const bitsLatitude = Math.floor(latitudeBitsForResolution(size)) * 2;
  const bitsNorth = Math.floor(longitudeBitsForResolution(size, latitudeNorth)) * 2 - 1;
  const bitsSouth = Math.floor(longitudeBitsForResolution(size, latitudeSouth)) * 2 - 1;
  return Math.min(bitsLatitude, bitsNorth, bitsSouth, MAXIMUM_BITS_PRECISION);
}

function boundingBoxCoordinates(latitude, longitude, radius) {
  const latitudeDelta = radius / METERS_PER_DEGREE_LATITUDE;
  const latitudeNorth = Math.min(90, latitude + latitudeDelta);
  const latitudeSouth = Math.max(-90, latitude - latitudeDelta);
  const longitudeDelta = Math.max(metersToLongitudeDegrees(radius, latitudeNorth), metersToLongitudeDegrees(radius, latitudeSouth));
  return [latitude, latitudeNorth, latitudeSouth].flatMap((lat) => [
    [lat, longitude],
    [lat, wrapLongitude(longitude - longitudeDelta)],
    [lat, wrapLongitude(longitude + longitudeDelta)],
  ]);
}

function geohashQuery(hash, bits) {
  const precision = Math.ceil(bits / BITS_PER_CHAR);
  if (hash.length < precision) return [hash, `${hash}~`];
  const trimmed = hash.substring(0, precision);
  const base = trimmed.substring(0, trimmed.length - 1);
  const lastValue = BASE32.indexOf(trimmed[trimmed.length - 1]);
  const significantBits = bits - base.length * BITS_PER_CHAR;
  const unusedBits = BITS_PER_CHAR - significantBits;
  const startValue = (lastValue >> unusedBits) << unusedBits;
  const endValue = startValue + (1 << unusedBits);
  return endValue > 31 ? [base + BASE32[startValue], `${base}~`] : [base + BASE32[startValue], base + BASE32[endValue]];
}

/** Geo.geohashQueryBounds: the [start, end] ranges the driver search queries, without duplicates. */
export function geohashQueryBounds(latitude, longitude, radiusMeters) {
  if (!(latitude >= -90 && latitude <= 90 && longitude >= -180 && longitude <= 180) || radiusMeters <= 0) return [];
  const queryBits = Math.max(1, boundingBoxBits(latitude, radiusMeters));
  const precision = Math.ceil(queryBits / BITS_PER_CHAR);
  const seen = new Set();
  const out = [];
  for (const [lat, lng] of boundingBoxCoordinates(latitude, longitude, radiusMeters)) {
    const range = geohashQuery(geohash(lat, lng, precision), queryBits);
    const key = range.join('|');
    if (!seen.has(key)) {
      seen.add(key);
      out.push(range);
    }
  }
  return out;
}

/**
 * selectNearestPartner (PartnerSelection.kt): the nearest validated restaurant with an active offer in
 * the 200 to 500 m band, the smaller id first on a tie. Takes plain `restaurants` documents.
 */
export function selectNearestPartner(restaurants, latitude, longitude) {
  let best;
  let bestDistance = Infinity;
  for (const r of restaurants) {
    if (!r.validated || !r.offerActive) continue;
    const d = distanceMeters(latitude, longitude, r.location.geopoint.latitude, r.location.geopoint.longitude);
    if (d < MIN_SEARCH_RADIUS_METERS || d > MAX_SEARCH_RADIUS_METERS) continue;
    if (!best || d < bestDistance || (d === bestDistance && r.id < best.id)) {
      best = r;
      bestDistance = d;
    }
  }
  return best ? { id: best.id, distanceMeters: Math.round(bestDistance) } : undefined;
}
