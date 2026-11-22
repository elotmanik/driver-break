#!/usr/bin/env node
// TEST ONLY – NEVER USE IN PRODUCTION.
//
// Generates simulated drives over the fictional Île-de-France merchants (#69), for the route tests (#71):
//   ile-de-france-routes/routes.json   every route, its points and the partner expected at each point
//   ile-de-france-routes/<route>.gpx   the same drive as a GPX track, for an emulator or a phone
//
//   node fixtures/generate-routes.mjs              reads ile-de-france-merchants/merchants.json, writes the routes
//   node fixtures/generate-routes.mjs --check      generates in memory and fails if the files on disk differ
//   node fixtures/generate-routes.mjs --out DIR    writes (or with --check, checks) DIR/ile-de-france-routes,
//                                                  from DIR/ile-de-france-merchants/merchants.json
//
// No randomness and no clock: the same merchants always give the same files. The app knows nothing of
// cities, only distances, so the search points are waypoints here, not a rule. See fixtures/README.md.
import { existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { MAX_SEARCH_RADIUS_METERS, MIN_SEARCH_RADIUS_METERS, distanceMeters, selectNearestPartner } from './geo.mjs';

export const WARNING = 'TEST ONLY – NEVER USE IN PRODUCTION. Fictional drives over fictional merchants, for automated tests.';
export const ROUTES_DIR = 'ile-de-france-routes';
const MERCHANTS_FILE = 'ile-de-france-merchants/merchants.json';

/**
 * The app's constants, copied so the routes can be built around them. The Kotlin route tests check that
 * these values are the ones in the code (PartnerSearchLimits, PositionFreshness, CarMotion).
 */
export const APP_CONSTANTS = {
  minSearchRadiusMeters: MIN_SEARCH_RADIUS_METERS,
  maxSearchRadiusMeters: MAX_SEARCH_RADIUS_METERS,
  searchRequeryMovementMeters: 50,
  maxPositionAgeMillis: 30_000,
  noFreshPositionTimeoutMillis: 180_000,
  stoppedBelowMetersPerSecond: 1,
};

/** GPX times start here, so the files never depend on the clock. */
const GPX_START = Date.UTC(2026, 10, 23, 11, 30, 0); // 2026-11-23T11:30:00Z
const EARTH_RADIUS_METERS = 6_371_000; // the sphere of Geo.distanceMeters
/** How close to the exact bound a bound point is, on the side that keeps it in (or out of) the band. */
const BOUND_TOLERANCE_METERS = 1e-7;

const rad = (d) => (d * Math.PI) / 180;
const deg = (r) => (r * 180) / Math.PI;
const round7 = (v) => Number(v.toFixed(7));

/** The point `meters` from (lat, lng) on `bearing` degrees, on the same sphere as the haversine distance. */
export function destination(lat, lng, bearing, meters) {
  const d = meters / EARTH_RADIUS_METERS;
  const b = rad(bearing);
  const p1 = rad(lat);
  const p2 = Math.asin(Math.sin(p1) * Math.cos(d) + Math.cos(p1) * Math.sin(d) * Math.cos(b));
  const l2 = rad(lng) + Math.atan2(Math.sin(b) * Math.sin(d) * Math.cos(p1), Math.cos(d) - Math.sin(p1) * Math.sin(p2));
  return { latitude: deg(p2), longitude: deg(l2) };
}

/** Points from `a` to `b`, both included, about `step` meters apart, rounded to 1e-7 degree (about 1 cm). */
function line(a, b, step) {
  const n = Math.max(1, Math.ceil(distanceMeters(a.latitude, a.longitude, b.latitude, b.longitude) / step));
  return Array.from({ length: n + 1 }, (_, i) => ({
    latitude: round7(a.latitude + ((b.latitude - a.latitude) * i) / n),
    longitude: round7(a.longitude + ((b.longitude - a.longitude) * i) / n),
  }));
}

/**
 * A point on `bearing` from `m` whose haversine distance to `m` is `target`, within BOUND_TOLERANCE_METERS
 * on the side `side` (+1: at or just above, -1: at or just below). Not rounded: 1 cm would move it off the bound.
 */
function pointAtDistance(m, bearing, target, side) {
  const at = (d) => destination(m.latitude, m.longitude, bearing, d);
  const dist = (p) => distanceMeters(m.latitude, m.longitude, p.latitude, p.longitude);
  let lo = target - 1;
  let hi = target + 1;
  const goal = target + (side * BOUND_TOLERANCE_METERS) / 2;
  for (let i = 0; i < 200 && hi - lo > 1e-12; i++) {
    const mid = (lo + hi) / 2;
    if (dist(at(mid)) < goal) lo = mid;
    else hi = mid;
  }
  const p = at((lo + hi) / 2);
  const d = dist(p);
  const ok = side > 0 ? d >= target && d <= target + BOUND_TOLERANCE_METERS : d <= target && d >= target - BOUND_TOLERANCE_METERS;
  if (!ok) throw new Error(`No point at ${target} m from ${m.id} on bearing ${bearing}: got ${d}`);
  return p;
}

const location = (r) => ({ latitude: r.location.geopoint.latitude, longitude: r.location.geopoint.longitude });
const eligible = (r) => r.validated && r.offerActive;
const inBand = (d) => d >= MIN_SEARCH_RADIUS_METERS && d <= MAX_SEARCH_RADIUS_METERS;
const distanceTo = (p, r) => distanceMeters(p.latitude, p.longitude, r.location.geopoint.latitude, r.location.geopoint.longitude);

// ---------- Routes ----------

/**
 * A route is a list of fixes in the order they are delivered. `atMillis` is when the fix is delivered,
 * from the start of the drive; `fixedAtMillis`, when it differs, is when the device fixed it (a cached or
 * late fix). `expectedPartner` is what a search from that point returns, from the fixtures alone:
 * the nearest validated merchant with an active offer 200 to 500 m away, the smaller id on a tie.
 */
export function buildRoutes(idf) {
  const restaurants = idf.restaurants.map((e) => e.restaurant);
  const byId = new Map(restaurants.map((r) => [r.id, r]));
  const searchPoint = (label) => {
    const p = idf.searchPoints.find((s) => s.label === label);
    if (!p) throw new Error(`No search point ${label}`);
    return { latitude: p.latitude, longitude: p.longitude };
  };
  const expect = (p) => {
    const found = selectNearestPartner(restaurants, p.latitude, p.longitude);
    return found ? { id: found.id, distanceMeters: found.distanceMeters } : null;
  };

  /** Builds a route from steps of { latitude, longitude, dt, speed, label?, fixedAgoMillis? }. */
  const route = (name, description, scenarios, steps, startAtMillis = 0) => {
    let at = startAtMillis;
    const points = steps.map((s, i) => {
      if (i > 0) at += s.dt;
      const point = { index: i };
      if (s.label) point.label = s.label;
      point.atMillis = at;
      if (s.fixedAgoMillis) point.fixedAtMillis = at - s.fixedAgoMillis;
      point.latitude = s.latitude;
      point.longitude = s.longitude;
      point.speedMetersPerSecond = s.speed;
      point.expectedPartner = expect(s);
      return point;
    });
    return { name, description, scenarios, points };
  };
  const drive = (points, { dt, speed }) => points.map((p) => ({ ...p, dt, speed }));
  const labelled = (steps, labels) => steps.map((s, i) => (labels[i] ? { ...s, label: labels[i] } : s));

  // 1. South to north: Cachan, Arcueil, Gentilly, then Paris 13e. 100 m every 10 s (36 km/h).
  const waypoints = ['Cachan', 'Arcueil', 'Gentilly', 'Paris 13e, Maison-Blanche', "Paris 13e, Place d'Italie"].map(searchPoint);
  const southToNorth = [];
  for (let i = 0; i + 1 < waypoints.length; i++) {
    const leg = line(waypoints[i], waypoints[i + 1], 100);
    southToNorth.push(...(i === 0 ? leg : leg.slice(1)));
  }
  const waypointLabels = ['cachan', 'arcueil', 'gentilly', 'maison-blanche', 'place-italie'];
  const southToNorthSteps = drive(southToNorth, { dt: 10_000, speed: 10 }).map((s) => {
    const k = waypoints.findIndex((w) => round7(w.latitude) === s.latitude && round7(w.longitude) === s.longitude);
    return k >= 0 ? { ...s, label: waypointLabels[k] } : s;
  });

  // 2. A merchant with an empty side: a ray from it where no other eligible merchant is in the band
  //    from 300 to 900 m. Used for the exact bounds and for entering and leaving the band.
  const ray = findIsolatedRay(restaurants);
  const rayAt = (d) => {
    const p = destination(location(ray.merchant).latitude, location(ray.merchant).longitude, ray.bearing, d);
    return { latitude: round7(p.latitude), longitude: round7(p.longitude) };
  };
  const bandInOut = [900, 800, 700, 600, 525, 450, 350, 450, 525, 600, 700, 600, 525, 450, 350].map(rayAt);
  const bandInOutSteps = labelled(drive(bandInOut, { dt: 10_000, speed: 10 }), {
    0: 'outside-start', 5: 'enter', 6: 'closest', 8: 'leave', 13: 'enter-again', 14: 'closest-again',
  });

  // 3. Exact bounds, around the same merchant. Far apart, so each one queries again.
  const m = location(ray.merchant);
  const bounds = [
    { ...pointAtDistance({ ...m, id: ray.merchant.id }, ray.bearing, 500.1, +1), label: 'bound-500.1' },
    { ...pointAtDistance({ ...m, id: ray.merchant.id }, ray.bearing, 200.0, +1), label: 'bound-200.0' },
    { ...pointAtDistance({ ...m, id: ray.merchant.id }, ray.bearing + 180, 199.9, -1), label: 'bound-199.9' },
    { ...pointAtDistance({ ...m, id: ray.merchant.id }, ray.bearing, 500.0, -1), label: 'bound-500.0' },
  ];
  const boundsSteps = drive(bounds, { dt: 10_000, speed: 10 });

  // 4. Alésia, a dense cluster: arrive, stop, GPS jitter, a late fix, then two jumps.
  const alesia = searchPoint('Paris 14e, Alésia');
  const north = (meters, bearing = 0, from = alesia) => {
    const p = destination(from.latitude, from.longitude, bearing, meters);
    return { latitude: round7(p.latitude), longitude: round7(p.longitude) };
  };
  const center = { latitude: round7(alesia.latitude), longitude: round7(alesia.longitude) };
  const jitter = [[15, 0], [25, 72], [35, 144], [45, 216], [40, 288]].map(([d, b]) => north(d, b));
  const alesiaSteps = [
    { ...north(240, 180), dt: 0, speed: 8, label: 'approach' },
    { ...north(160, 180), dt: 10_000, speed: 8 },
    { ...north(80, 180), dt: 10_000, speed: 8 },
    { ...center, dt: 10_000, speed: 8, label: 'center' },
    { ...center, dt: 10_000, speed: 0, label: 'stopped' },
    { ...center, dt: 10_000, speed: 0 },
    { ...center, dt: 10_000, speed: 0.99, label: 'just-under-1-mps' },
    ...jitter.map((p, i) => ({ ...p, dt: 10_000, speed: 0.4, label: i === 0 ? 'jitter' : undefined })),
    { ...north(45, 216), dt: 10_000, speed: 1, label: 'moving-at-1-mps' },
    // Fixed 15 s ago, before the jitter fix already in use, 400 m north: delivered out of order.
    { ...north(400), dt: 5_000, speed: 8, fixedAgoMillis: 15_000, label: 'out-of-order' },
    { ...north(60), dt: 5_000, speed: 6, label: 'jump-60m' },
    { ...north(400), dt: 10_000, speed: 8, label: 'jump-400m' },
  ];

  // 5. Fast: Place d'Italie to Mouffetard at 25 m/s (90 km/h), a fix every 1.5 s (37.5 m). The first
  //    fix arrives 30 s after it was fixed, so it is too old to search from: the drive starts at 30 s.
  const italie = searchPoint("Paris 13e, Place d'Italie");
  const mouffetard = searchPoint('Paris 5e, Mouffetard');
  const fast = line(italie, mouffetard, 37.5);
  const fastSteps = [
    { ...north(300, 90, italie), dt: 0, speed: 25, fixedAgoMillis: APP_CONSTANTS.maxPositionAgeMillis, label: 'stale-first-fix' },
    ...drive(fast, { dt: 1_500, speed: 25 }).map((s, i) => (i === 0 ? { ...s, label: 'place-italie' } : s)),
  ];
  fastSteps[fastSteps.length - 1].label = 'mouffetard';

  // 6. Tunnel at Maison-Blanche: arrive, 60 s without a fix, back at the same place, then the signal is lost.
  const maisonBlanche = searchPoint('Paris 13e, Maison-Blanche');
  const mb = { latitude: round7(maisonBlanche.latitude), longitude: round7(maisonBlanche.longitude) };
  const tunnelSteps = [
    { ...north(200, 180, maisonBlanche), dt: 0, speed: 10, label: 'approach' },
    { ...north(100, 180, maisonBlanche), dt: 10_000, speed: 10 },
    { ...mb, dt: 10_000, speed: 10, label: 'tunnel-entry' },
    { ...mb, dt: 60_000, speed: 10, label: 'tunnel-exit' },
    { ...north(100, 0, maisonBlanche), dt: 10_000, speed: 10, label: 'signal-lost-after' },
  ];

  // 7. Merchants without an active offer or not validated, alone in the band.
  const lone = findIneligibleAlone(restaurants);
  const ineligibleSteps = [
    { ...searchPoint("Paris 13e, Place d'Italie"), dt: 0, speed: 10, label: 'offer-off-nearest' },
    { ...searchPoint('Paris 14e, Alésia'), dt: 10_000, speed: 10, label: 'pending-nearest' },
    { ...lone.offerOff.point, dt: 10_000, speed: 10, label: 'offer-off-alone' },
    { ...lone.pending.point, dt: 10_000, speed: 10, label: 'pending-alone' },
    { ...lone.tooClose.point, dt: 10_000, speed: 10, label: 'only-too-close' },
  ];

  const routes = [
    route('south-to-north', 'Cachan, Arcueil and Gentilly, into Paris at Maison-Blanche and on to Place d\'Italie: 100 m every 10 s, across the commune borders.', [1, 2, 3, 12], southToNorthSteps),
    route('band-in-out', `Toward ${ray.merchant.id} on a side where no other eligible merchant is within 500 m: in, out, then in again.`, [1, 2, 3], bandInOutSteps),
    route('bounds', `Exactly 200.0 and 500.0 m from ${ray.merchant.id} (in), then 199.9 and 500.1 m (out). Positions are not rounded.`, [5], boundsSteps),
    route('alesia-stop-and-jitter', 'Paris 14e, Alésia: a dense cluster. Arrive, stop, GPS jitter under 50 m, a late fix out of order, then a 60 m and a 400 m jump.', [4, 7, 8], alesiaSteps),
    route('fast-italie-to-mouffetard', 'Place d\'Italie to Mouffetard at 25 m/s, a fix every 1.5 s. The first fix is already 30 s old.', [6], fastSteps, APP_CONSTANTS.maxPositionAgeMillis),
    route('tunnel-maison-blanche', 'Arrive at Maison-Blanche, lose the signal for 60 s, come back at the same place, then lose it for good.', [9], tunnelSteps),
    route('ineligible-merchants', `Points where the nearest merchant in the band is not validated or has its offer off, and points where it is alone (${lone.offerOff.id}, ${lone.pending.id}), and one where the only eligible merchant near is under 200 m (${lone.tooClose.id}).`, [2, 11], ineligibleSteps),
  ];
  const facts = {
    isolatedMerchant: ray.merchant.id,
    isolatedBearingDegrees: ray.bearing,
    offerOffAlone: lone.offerOff.id,
    pendingAlone: lone.pending.id,
    tooCloseOnly: lone.tooClose.id,
  };
  for (const r of routes) checkRoute(r, byId);
  return { _warning: WARNING, _notes: NOTES, appConstants: APP_CONSTANTS, facts, routes };
}

const NOTES = [
  'Simulated drives over ile-de-france-merchants/merchants.json (#69), for the route tests (#71). Generated by fixtures/generate-routes.mjs.',
  'Points are in delivery order. atMillis is when a fix is delivered, from the start of the drive. fixedAtMillis, when present, is when the device fixed it: an older, late fix.',
  'expectedPartner comes from the fixtures alone: the nearest validated merchant with an active offer 200 to 500 m away, both bounds included, the smaller id on a tie. Null when there is none.',
  'The app knows no city. The search points of merchants.json are waypoints only.',
];

/**
 * The first eligible merchant, by id, with a bearing (multiple of 5 degrees) along which, from 300 to 900 m,
 * the search finds that merchant up to 500 m and nobody beyond, and nobody at 500.1 m.
 */
function findIsolatedRay(restaurants) {
  for (const merchant of restaurants.filter(eligible).sort((a, b) => (a.id < b.id ? -1 : 1))) {
    const m = location(merchant);
    for (let bearing = 0; bearing < 360; bearing += 5) {
      let ok = true;
      for (let d = 300; d <= 900 && ok; d += 25) {
        const p = destination(m.latitude, m.longitude, bearing, d);
        const found = selectNearestPartner(restaurants, p.latitude, p.longitude);
        ok = d <= 500 ? found?.id === merchant.id : !found;
      }
      const edge = destination(m.latitude, m.longitude, bearing, 500.1);
      if (ok && !selectNearestPartner(restaurants, edge.latitude, edge.longitude)) return { merchant, bearing };
    }
  }
  throw new Error('No merchant with an empty side');
}

/**
 * Points where nobody eligible is in the band: one where a merchant with its offer off is in the band, one
 * where a pending merchant is, and one where the only eligible merchant near is under 200 m. First by id and bearing.
 */
function findIneligibleAlone(restaurants) {
  const sorted = [...restaurants].sort((a, b) => (a.id < b.id ? -1 : 1));
  const search = (candidates, distances) => {
    for (const r of candidates) {
      const m = location(r);
      for (const d of distances) {
        for (let bearing = 0; bearing < 360; bearing += 5) {
          const raw = destination(m.latitude, m.longitude, bearing, d);
          const point = { latitude: round7(raw.latitude), longitude: round7(raw.longitude) };
          if (!selectNearestPartner(restaurants, point.latitude, point.longitude)) return { id: r.id, point };
        }
      }
    }
    throw new Error('No point found');
  };
  return {
    offerOff: search(sorted.filter((r) => r.validated && !r.offerActive), [300, 250, 350, 400]),
    pending: search(sorted.filter((r) => !r.validated), [300, 250, 350, 400]),
    tooClose: search(sorted.filter(eligible), [120, 150, 100, 180]),
  };
}

/** Each route must be what its tests rely on. */
function checkRoute(r, byId) {
  for (const p of r.points) {
    if (!Number.isFinite(p.latitude) || !Number.isFinite(p.longitude)) throw new Error(`${r.name}#${p.index}: bad position`);
    if (p.expectedPartner && !byId.has(p.expectedPartner.id)) throw new Error(`${r.name}#${p.index}: unknown partner`);
  }
  for (let i = 1; i < r.points.length; i++) {
    if (r.points[i].atMillis < r.points[i - 1].atMillis) throw new Error(`${r.name}#${i}: delivered before the previous fix`);
  }
}

// ---------- GPX ----------

const xml = (s) => String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

/**
 * One track per route, in fix time order. A late fix (fixedAtMillis) cannot be replayed from a GPX track,
 * which plays by time, so it is left out; routes.json keeps it.
 */
export function routeGpx(route) {
  const points = route.points.filter((p) => p.fixedAtMillis === undefined);
  const lines = [
    '<?xml version="1.0" encoding="UTF-8"?>',
    `<!-- ${WARNING} -->`,
    '<gpx version="1.1" creator="driver-break fixtures/generate-routes.mjs" xmlns="http://www.topografix.com/GPX/1/1">',
    '  <metadata>',
    `    <name>${xml(route.name)}</name>`,
    `    <desc>${xml(route.description)}</desc>`,
    `    <time>${new Date(GPX_START).toISOString()}</time>`,
    '  </metadata>',
    '  <trk>',
    `    <name>${xml(route.name)}</name>`,
    '    <trkseg>',
  ];
  for (const p of points) {
    const expected = p.expectedPartner ? `${p.expectedPartner.id} at ${p.expectedPartner.distanceMeters} m` : 'no partner in range';
    lines.push(
      `      <trkpt lat="${p.latitude}" lon="${p.longitude}">`,
      `        <time>${new Date(GPX_START + p.atMillis).toISOString()}</time>`,
      `        <name>${xml(p.label ?? `#${p.index}`)}</name>`,
      `        <desc>${xml(`expected: ${expected}`)}</desc>`,
      `        <extensions><speed>${p.speedMetersPerSecond}</speed></extensions>`,
      '      </trkpt>',
    );
  }
  lines.push('    </trkseg>', '  </trk>', '</gpx>', '');
  return lines.join('\n');
}

// ---------- Output ----------

export function buildRouteFiles(idf) {
  const data = buildRoutes(idf);
  const files = new Map();
  files.set(`${ROUTES_DIR}/routes.json`, JSON.stringify(data, null, 2) + '\n');
  for (const r of data.routes) files.set(`${ROUTES_DIR}/${r.name}.gpx`, routeGpx(r));
  return { files, data };
}

function parseArgs(argv) {
  const args = { check: false, out: undefined };
  for (let i = 0; i < argv.length; i++) {
    if (argv[i] === '--check') args.check = true;
    else if (argv[i] === '--out') args.out = argv[++i];
    else throw new Error(`Unknown argument ${argv[i]}`);
  }
  return args;
}

function main() {
  const args = parseArgs(process.argv.slice(2));
  const root = args.out ? resolve(args.out) : dirname(fileURLToPath(import.meta.url));
  const idf = JSON.parse(readFileSync(join(root, MERCHANTS_FILE), 'utf8'));
  const { files } = buildRouteFiles(idf);
  if (args.check) {
    const problems = [];
    for (const [path, content] of files) {
      const full = join(root, path);
      if (!existsSync(full)) problems.push(`missing ${path}`);
      else if (readFileSync(full, 'utf8') !== content) problems.push(`differs ${path}`);
    }
    const dir = join(root, ROUTES_DIR);
    if (existsSync(dir)) {
      for (const f of readdirSync(dir)) if (!files.has(`${ROUTES_DIR}/${f}`)) problems.push(`unexpected ${ROUTES_DIR}/${f}`);
    }
    if (problems.length) {
      console.error(`Routes are not up to date:\n  ${problems.join('\n  ')}`);
      process.exit(1);
    }
    console.log(`OK: ${files.size} route files match the generator and ${MERCHANTS_FILE}.`);
    return;
  }
  const dir = join(root, ROUTES_DIR);
  mkdirSync(dir, { recursive: true });
  for (const f of readdirSync(dir)) if (f.endsWith('.gpx') || f === 'routes.json') rmSync(join(dir, f));
  for (const [path, content] of files) writeFileSync(join(root, path), content);
  console.log(`Wrote ${files.size} route files in ${dir}.`);
}

if (process.argv[1] === fileURLToPath(import.meta.url)) main();
