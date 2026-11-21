#!/usr/bin/env node
// TEST ONLY – NEVER USE IN PRODUCTION.
//
// Loads the fictional test accounts, the nearby merchants (#65) and the Île-de-France
// merchants (#69) into the LOCAL Firebase emulators (Auth and Firestore). It talks to the
// emulators' REST APIs, so it needs no dependency and no credentials.
//
//   FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099 FIRESTORE_EMULATOR_HOST=127.0.0.1:8080 \
//     node fixtures/seed-emulators.mjs [--project demo-driver-break] [--only accounts|restaurants] [--verify]
//
// Refuses to run unless both host variables are set and point to this machine, and the project
// starts with `demo-`. See fixtures/README.md.
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { MAX_SEARCH_RADIUS_METERS, geohashQueryBounds, selectNearestPartner } from './geo.mjs';

const ROOT = dirname(fileURLToPath(import.meta.url));

/** A dummy password for the emulators only. Replace it with TEST_ACCOUNTS_PASSWORD. Firebase needs 6 characters or more. */
const DEFAULT_PASSWORD = 'driverbreak-test';
const LOCAL_HOSTS = new Set(['localhost', '127.0.0.1', '[::1]', '::1']);

function refuse(message) {
  console.error(`\nREFUSED: ${message}\n\nTEST ONLY – NEVER USE IN PRODUCTION. This seed only runs against the local Firebase emulators:\n  FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099 FIRESTORE_EMULATOR_HOST=127.0.0.1:8080 node fixtures/seed-emulators.mjs\n`);
  process.exit(2);
}

/** Returns "host:port" after checking the variable is set and points to this machine. */
export function localEmulatorHost(name, value) {
  if (!value) refuse(`${name} is not set.`);
  let url;
  try {
    url = new URL(`http://${value}`);
  } catch {
    refuse(`${name}="${value}" is not a host:port.`);
  }
  if (!LOCAL_HOSTS.has(url.hostname) || url.username || url.password) {
    refuse(`${name}="${value}" does not point to localhost or 127.0.0.1.`);
  }
  if (!url.port) refuse(`${name}="${value}" has no port.`);
  return `${url.hostname}:${url.port}`;
}

export function checkProject(project) {
  if (!/^demo-[a-z0-9-]+$/.test(project ?? '')) refuse(`the project "${project}" does not start with "demo-".`);
  return project;
}

function parseArgs(argv) {
  const args = { project: process.env.GCLOUD_PROJECT || process.env.FIREBASE_PROJECT || 'demo-driver-break', only: undefined, verify: false };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--project') args.project = argv[++i];
    else if (a === '--only') args.only = argv[++i];
    else if (a === '--verify') args.verify = true;
    else refuse(`unknown argument ${a}.`);
  }
  if (args.only && !['accounts', 'restaurants'].includes(args.only)) refuse('--only takes accounts or restaurants.');
  return args;
}

// ---------- Firestore typed values (REST format) ----------

const str = (v) => ({ stringValue: v });
const bool = (v) => ({ booleanValue: v });
const ts = (iso) => ({ timestampValue: new Date(iso).toISOString() });
const geo = (latitude, longitude) => ({ geoPointValue: { latitude, longitude } });
const map = (fields) => ({ mapValue: { fields } });

function userFields({ uid, role, name, email }, createdAt) {
  // Exactly the fields the app writes: uid, role, name, email, createdAt. No qrToken: issueQrToken makes it.
  return { uid: str(uid), role: str(role), name: str(name), email: str(email), createdAt: ts(createdAt) };
}

function restaurantFields(r) {
  return {
    id: str(r.id),
    ownerUid: str(r.ownerUid),
    name: str(r.name),
    address: str(r.address),
    location: map({ geopoint: geo(r.location.geopoint.latitude, r.location.geopoint.longitude), geohash: str(r.location.geohash) }),
    parkingInfo: str(r.parkingInfo),
    offerText: str(r.offerText),
    offerActive: bool(r.offerActive),
    validated: bool(r.validated),
    createdAt: ts(r.createdAt),
  };
}

// ---------- REST calls ----------

// "Bearer owner" is the emulators' admin token: it bypasses the security rules, like the Admin SDK.
const OWNER = { Authorization: 'Bearer owner', 'Content-Type': 'application/json' };

export async function call(url, init, what) {
  let res;
  try {
    res = await fetch(url, init);
  } catch (error) {
    throw new Error(`${what}: cannot reach ${url} (${error.cause?.code ?? error.message}). Are the Auth and Firestore emulators running?`);
  }
  const body = await res.json().catch(() => ({}));
  return { ok: res.ok, status: res.status, body };
}

async function main() {
  const args = parseArgs(process.argv.slice(2));
  const authHost = localEmulatorHost('FIREBASE_AUTH_EMULATOR_HOST', process.env.FIREBASE_AUTH_EMULATOR_HOST);
  const firestoreHost = localEmulatorHost('FIRESTORE_EMULATOR_HOST', process.env.FIRESTORE_EMULATOR_HOST);
  const project = checkProject(args.project);
  const password = process.env.TEST_ACCOUNTS_PASSWORD || DEFAULT_PASSWORD;
  if (password.length < 6) refuse('TEST_ACCOUNTS_PASSWORD must have at least 6 characters.');

  const accounts = JSON.parse(readFileSync(join(ROOT, 'test-accounts/accounts.json'), 'utf8')).accounts;
  const merchants = JSON.parse(readFileSync(join(ROOT, 'nearby-merchants/merchants.json'), 'utf8'));
  const idf = JSON.parse(readFileSync(join(ROOT, 'ile-de-france-merchants/merchants.json'), 'utf8'));
  const owners = [...merchants.owners, ...idf.owners];
  const authBase = `http://${authHost}/identitytoolkit.googleapis.com/v1`;
  const docBase = `http://${firestoreHost}/v1/projects/${project}/databases/(default)/documents`;
  const createdAt = merchants.restaurants[0].restaurant.createdAt;

  // Both emulators must answer before anything is written, so a half-seeded state is unlikely.
  await call(`http://${authHost}/`, {}, 'Auth emulator');
  await call(`http://${firestoreHost}/`, {}, 'Firestore emulator');

  const writeDoc = async (collection, id, fields) => {
    const res = await call(`${docBase}/${collection}/${encodeURIComponent(id)}`, { method: 'PATCH', headers: OWNER, body: JSON.stringify({ fields }) }, `write ${collection}/${id}`);
    if (!res.ok) throw new Error(`write ${collection}/${id}: HTTP ${res.status} ${JSON.stringify(res.body)}`);
  };

  if (args.only !== 'restaurants') {
    for (const account of accounts) {
      // Delete then create, so running the seed again gives the same result and resets the password.
      // An account signed up by hand with the same email, under another uid, is deleted too.
      const existing = await call(`${authBase}/projects/${project}/accounts:lookup`, { method: 'POST', headers: OWNER, body: JSON.stringify({ email: [account.email], localId: [account.uid] }) }, 'look up account');
      for (const user of existing.body.users ?? []) {
        await call(`${authBase}/projects/${project}/accounts:delete`, { method: 'POST', headers: OWNER, body: JSON.stringify({ localId: user.localId }) }, 'delete account');
      }
      const created = await call(`${authBase}/projects/${project}/accounts`, {
        method: 'POST',
        headers: OWNER,
        body: JSON.stringify({ localId: account.uid, email: account.email, password, displayName: account.name, emailVerified: true }),
      }, `create ${account.email}`);
      if (!created.ok) throw new Error(`create ${account.email}: HTTP ${created.status} ${JSON.stringify(created.body)}`);
      await writeDoc('users', account.uid, userFields(account, createdAt));
    }
    for (const owner of owners) await writeDoc('users', owner.uid, userFields(owner, createdAt));
    console.log(`Accounts: ${accounts.length} sign-ins with profiles, ${owners.length} extra owner profiles (no sign-in).`);
  }

  if (args.only !== 'accounts') {
    for (const { restaurant } of merchants.restaurants) await writeDoc('restaurants', restaurant.id, restaurantFields(restaurant));
    console.log(`Restaurants: ${merchants.restaurants.length} written, around ${merchants.reference.latitude}, ${merchants.reference.longitude}.`);
    for (const { restaurant } of idf.restaurants) await writeDoc('restaurants', restaurant.id, restaurantFields(restaurant));
    console.log(`Restaurants: ${idf.restaurants.length} written in Arcueil, Gentilly, Cachan and Paris.`);
  }

  if (args.verify) await verify({ accounts, merchants, idf, authBase, docBase, password, project, only: args.only });
  console.log(`Done on project ${project}, Auth ${authHost}, Firestore ${firestoreHost}.`);
}

/** The fields a `users` profile holds after the seed: exactly what the app writes on first launch. */
export const PROFILE_FIELDS = ['createdAt', 'email', 'name', 'role', 'uid'];

/** Signs in with email and password through the Auth emulator REST API. Returns { ok, status, body }. */
export function signIn(authBase, email, password) {
  return call(`${authBase}/accounts:signInWithPassword?key=fake-api-key`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email, password, returnSecureToken: true }),
  }, `sign in ${email}`);
}

/**
 * Replays the app's driver search (FirestorePartnerSearchRepository): one query per GeoFire bound of the
 * circle, each with validated == true, offerActive == true and the geohash range, run with the driver's
 * token so the security rules apply. Returns the restaurants found, without duplicates, or throws.
 */
export async function driverSearch(docBase, idToken, latitude, longitude, radiusMeters) {
  const byId = new Map();
  for (const [start, end] of geohashQueryBounds(latitude, longitude, radiusMeters)) {
    const query = {
      structuredQuery: {
        from: [{ collectionId: 'restaurants' }],
        where: { compositeFilter: { op: 'AND', filters: [
          { fieldFilter: { field: { fieldPath: 'validated' }, op: 'EQUAL', value: bool(true) } },
          { fieldFilter: { field: { fieldPath: 'offerActive' }, op: 'EQUAL', value: bool(true) } },
          { fieldFilter: { field: { fieldPath: 'location.geohash' }, op: 'GREATER_THAN_OR_EQUAL', value: str(start) } },
          { fieldFilter: { field: { fieldPath: 'location.geohash' }, op: 'LESS_THAN_OR_EQUAL', value: str(end) } },
        ] } },
      },
    };
    const res = await call(`${docBase}:runQuery`, { method: 'POST', headers: { Authorization: `Bearer ${idToken}`, 'Content-Type': 'application/json' }, body: JSON.stringify(query) }, 'driver query');
    if (!res.ok || !Array.isArray(res.body)) throw new Error(`driver query ${start}..${end}: HTTP ${res.status} ${JSON.stringify(res.body)}`);
    for (const { document } of res.body) if (document) byId.set(document.fields.id.stringValue, fromFirestore(document.fields));
  }
  return [...byId.values()];
}

/** The plain restaurant a Firestore REST document holds, in the shape of merchants.json. */
function fromFirestore(f) {
  const location = f.location.mapValue.fields;
  return {
    id: f.id.stringValue,
    ownerUid: f.ownerUid.stringValue,
    name: f.name.stringValue,
    validated: f.validated.booleanValue,
    offerActive: f.offerActive.booleanValue,
    location: { geopoint: location.geopoint.geoPointValue, geohash: location.geohash.stringValue },
  };
}

/** The restaurants of merchants.json a driver search must return: visible, and in one of the query ranges. */
export function expectedSearch(merchants, latitude, longitude, radiusMeters) {
  const bounds = geohashQueryBounds(latitude, longitude, radiusMeters);
  return merchants.restaurants
    .map((e) => e.restaurant)
    .filter((r) => r.validated && r.offerActive && bounds.some(([start, end]) => r.location.geohash >= start && r.location.geohash <= end));
}

/** Signs in for real with each account, reads each profile under the security rules, then replays the searches. */
async function verify({ accounts, merchants, idf, authBase, docBase, password, only }) {
  const all = { restaurants: [...merchants.restaurants, ...idf.restaurants] };
  let failed = 0;
  const report = (good, message) => {
    console.log(`${good ? 'OK  ' : 'FAIL'} ${message}`);
    if (!good) failed++;
  };
  const tokens = new Map();
  if (only !== 'restaurants') {
    for (const account of accounts) {
      const login = await signIn(authBase, account.email, password);
      const profile = login.ok
        ? await call(`${docBase}/users/${account.uid}`, { headers: { Authorization: `Bearer ${login.body.idToken}` } }, 'read profile')
        : undefined;
      const fields = profile?.body.fields ?? {};
      const good = login.ok && login.body.localId === account.uid && profile.ok &&
        JSON.stringify(Object.keys(fields).sort()) === JSON.stringify(PROFILE_FIELDS) &&
        fields.uid.stringValue === account.uid && fields.role.stringValue === account.role &&
        fields.email.stringValue === account.email && fields.name.stringValue === account.name;
      if (login.ok) tokens.set(account.uid, login.body.idToken);
      report(good, `sign-in ${account.email} -> uid ${account.uid}, profile ${account.role}${good ? '' : ` (${login.status} ${JSON.stringify(login.body.error ?? profile?.body)})`}`);
    }
  }
  if (only === 'accounts') return finish(failed);

  const { latitude, longitude } = merchants.reference;
  const driverToken = tokens.get('test-driver-1');
  if (driverToken) {
    // The app's own search: the GeoFire ranges of a 500 m circle, then the nearest partner 200 to 500 m away.
    const found = await driverSearch(docBase, driverToken, latitude, longitude, MAX_SEARCH_RADIUS_METERS);
    const expected = expectedSearch(merchants, latitude, longitude, MAX_SEARCH_RADIUS_METERS);
    const sameSet = JSON.stringify(found.map((r) => r.id).sort()) === JSON.stringify(expected.map((r) => r.id).sort());
    report(sameSet && found.length > 0 && !found.some((r) => r.id.startsWith('fixture-idf-')), `driver search as driver1, 500 m around ${latitude}, ${longitude}: ${found.length} found, ${expected.length} expected, none in Île-de-France`);
    const partner = selectNearestPartner(found, latitude, longitude);
    const wanted = selectNearestPartner(merchants.restaurants.map((e) => e.restaurant), latitude, longitude);
    report(partner && partner.id === wanted?.id, `nearest partner 200 to 500 m: ${partner?.id ?? 'none'} at ${partner?.distanceMeters ?? '-'} m, expected ${wanted?.id ?? 'none'}`);
    // A wider circle returns every visible merchant: none is pending or has its offer off.
    const wide = await driverSearch(docBase, driverToken, latitude, longitude, 5000);
    const visible = merchants.restaurants.filter(({ restaurant: r }) => r.validated && r.offerActive).length;
    report(wide.length === visible && wide.every((r) => r.validated && r.offerActive), `driver search, 5 km: ${wide.length} found, ${visible} visible merchants`);
    // A driver cannot read a pending restaurant: the rules, not the seed, enforce that.
    const pending = merchants.restaurants.find(({ restaurant: r }) => !r.validated)?.restaurant;
    const denied = await call(`${docBase}/restaurants/${pending.id}`, { headers: { Authorization: `Bearer ${driverToken}` } }, 'read pending');
    report(denied.status === 403, `driver cannot read pending ${pending.id} (HTTP ${denied.status})`);
    // The same search from each Île-de-France search point finds partners of that city.
    for (const p of idf.searchPoints) {
      const near = await driverSearch(docBase, driverToken, p.latitude, p.longitude, MAX_SEARCH_RADIUS_METERS);
      const want = expectedSearch(all, p.latitude, p.longitude, MAX_SEARCH_RADIUS_METERS);
      const same = JSON.stringify(near.map((r) => r.id).sort()) === JSON.stringify(want.map((r) => r.id).sort());
      const nearest = selectNearestPartner(near, p.latitude, p.longitude);
      report(same && nearest?.id.startsWith(`fixture-idf-${p.city}-`), `driver search, 500 m around ${p.label} (${p.latitude}, ${p.longitude}): ${near.length} found, ${want.length} expected, nearest partner ${nearest?.id ?? 'none'} at ${nearest?.distanceMeters ?? '-'} m`);
    }
  }
  for (const uid of ['test-merchant-1', 'test-merchant-2']) {
    const token = tokens.get(uid);
    if (!token) continue;
    // A merchant sees all of their own restaurants, validated or not (ARCHITECTURE.md, security rule details).
    const query = { structuredQuery: { from: [{ collectionId: 'restaurants' }], where: { fieldFilter: { field: { fieldPath: 'ownerUid' }, op: 'EQUAL', value: str(uid) } } } };
    const res = await call(`${docBase}:runQuery`, { method: 'POST', headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json' }, body: JSON.stringify(query) }, 'merchant query');
    const found = Array.isArray(res.body) ? res.body.filter((r) => r.document).length : -1;
    const expected = all.restaurants.filter(({ restaurant: r }) => r.ownerUid === uid).length;
    report(res.ok && found === expected && found > 0, `${uid} sees their own restaurants, validated or not: ${found} found, ${expected} expected`);
  }
  const adminToken = tokens.get('test-admin-1');
  if (adminToken) {
    // The admin reads every restaurant, pending ones included, to validate them.
    const query = { structuredQuery: { from: [{ collectionId: 'restaurants' }] } };
    const res = await call(`${docBase}:runQuery`, { method: 'POST', headers: { Authorization: `Bearer ${adminToken}`, 'Content-Type': 'application/json' }, body: JSON.stringify(query) }, 'admin query');
    const found = Array.isArray(res.body) ? res.body.filter((r) => r.document).length : -1;
    report(res.ok && found === all.restaurants.length, `admin sees every restaurant: ${found} found, ${all.restaurants.length} expected`);
  }
  return finish(failed);
}

function finish(failed) {
  if (failed) {
    console.error(`${failed} check(s) failed.`);
    process.exit(1);
  }
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  main().catch((error) => {
    console.error(error.message);
    process.exit(1);
  });
}
