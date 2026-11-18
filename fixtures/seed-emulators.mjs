#!/usr/bin/env node
// TEST ONLY – NEVER USE IN PRODUCTION.
//
// Loads the fictional test accounts and nearby merchants into the LOCAL Firebase emulators (Auth and
// Firestore). It talks to the emulators' REST APIs, so it needs no dependency and no credentials.
//
//   FIREBASE_AUTH_EMULATOR_HOST=127.0.0.1:9099 FIRESTORE_EMULATOR_HOST=127.0.0.1:8080 \
//     node fixtures/seed-emulators.mjs [--project demo-driver-break] [--only accounts|restaurants] [--verify]
//
// Refuses to run unless both host variables are set and point to this machine, and the project
// starts with `demo-`. See fixtures/README.md.
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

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

async function call(url, init, what) {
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
      await call(`${authBase}/projects/${project}/accounts:delete`, { method: 'POST', headers: OWNER, body: JSON.stringify({ localId: account.uid }) }, 'delete account');
      const created = await call(`${authBase}/projects/${project}/accounts`, {
        method: 'POST',
        headers: OWNER,
        body: JSON.stringify({ localId: account.uid, email: account.email, password, displayName: account.name, emailVerified: true }),
      }, `create ${account.email}`);
      if (!created.ok) throw new Error(`create ${account.email}: HTTP ${created.status} ${JSON.stringify(created.body)}`);
      await writeDoc('users', account.uid, userFields(account, createdAt));
    }
    for (const owner of merchants.owners) await writeDoc('users', owner.uid, userFields(owner, createdAt));
    console.log(`Accounts: ${accounts.length} sign-ins with profiles, ${merchants.owners.length} extra owner profiles (no sign-in).`);
  }

  if (args.only !== 'accounts') {
    for (const { restaurant } of merchants.restaurants) await writeDoc('restaurants', restaurant.id, restaurantFields(restaurant));
    console.log(`Restaurants: ${merchants.restaurants.length} written, around ${merchants.reference.latitude}, ${merchants.reference.longitude}.`);
  }

  if (args.verify) await verify({ accounts, merchants, authBase, docBase, password, project, only: args.only });
  console.log(`Done on project ${project}, Auth ${authHost}, Firestore ${firestoreHost}.`);
}

/** Signs in for real with each account, reads the profile under the security rules, then replays the driver search. */
async function verify({ accounts, merchants, authBase, docBase, password, only }) {
  let failed = 0;
  const tokens = new Map();
  if (only !== 'restaurants') {
    for (const account of accounts) {
      const login = await call(`${authBase}/accounts:signInWithPassword?key=fake-api-key`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ email: account.email, password, returnSecureToken: true }),
      }, `sign in ${account.email}`);
      const profile = login.ok
        ? await call(`${docBase}/users/${account.uid}`, { headers: { Authorization: `Bearer ${login.body.idToken}` } }, 'read profile')
        : undefined;
      const good = login.ok && login.body.localId === account.uid && profile?.ok && profile.body.fields?.role?.stringValue === account.role;
      if (login.ok) tokens.set(account.uid, login.body.idToken);
      console.log(`${good ? 'OK  ' : 'FAIL'} sign-in ${account.email} -> ${account.role}${good ? '' : ` (${login.status} ${JSON.stringify(login.body.error ?? profile?.body)})`}`);
      if (!good) failed++;
    }
  }
  const driverToken = tokens.get('test-driver-1');
  if (driverToken && only !== 'accounts') {
    // The same filters as the app: validated and offerActive true, then a geohash range around the center.
    const { geohash } = await import('./generate.mjs');
    const { latitude, longitude } = merchants.reference;
    const prefix = geohash(latitude, longitude, 5); // about 5 km cells
    const query = {
      structuredQuery: {
        from: [{ collectionId: 'restaurants' }],
        where: { compositeFilter: { op: 'AND', filters: [
          { fieldFilter: { field: { fieldPath: 'validated' }, op: 'EQUAL', value: bool(true) } },
          { fieldFilter: { field: { fieldPath: 'offerActive' }, op: 'EQUAL', value: bool(true) } },
          { fieldFilter: { field: { fieldPath: 'location.geohash' }, op: 'GREATER_THAN_OR_EQUAL', value: str(prefix) } },
          { fieldFilter: { field: { fieldPath: 'location.geohash' }, op: 'LESS_THAN_OR_EQUAL', value: str(`${prefix}~`) } },
        ] } },
      },
    };
    const res = await call(`${docBase}:runQuery`, { method: 'POST', headers: { Authorization: `Bearer ${driverToken}`, 'Content-Type': 'application/json' }, body: JSON.stringify(query) }, 'driver query');
    const found = Array.isArray(res.body) ? res.body.filter((r) => r.document).length : -1;
    const expected = merchants.restaurants.filter(({ restaurant: r }) => r.validated && r.offerActive && r.location.geohash.startsWith(prefix)).length;
    const good = res.ok && found === expected && found > 0;
    console.log(`${good ? 'OK  ' : 'FAIL'} driver search as driver1 (validated, offer active, geohash ${prefix}*): ${found} found, ${expected} expected`);
    if (!good) failed++;
    // A driver cannot read a pending restaurant: the rules, not the seed, enforce that.
    const pending = merchants.restaurants.find(({ restaurant: r }) => !r.validated)?.restaurant;
    if (pending) {
      const denied = await call(`${docBase}/restaurants/${pending.id}`, { headers: { Authorization: `Bearer ${driverToken}` } }, 'read pending');
      const ok = denied.status === 403;
      console.log(`${ok ? 'OK  ' : 'FAIL'} driver cannot read pending ${pending.id} (HTTP ${denied.status})`);
      if (!ok) failed++;
    }
  }
  const merchantToken = tokens.get('test-merchant-1');
  if (merchantToken && only !== 'accounts') {
    // A merchant sees all of their own restaurants, validated or not (ARCHITECTURE.md, security rule details).
    const query = { structuredQuery: { from: [{ collectionId: 'restaurants' }], where: { fieldFilter: { field: { fieldPath: 'ownerUid' }, op: 'EQUAL', value: str('test-merchant-1') } } } };
    const res = await call(`${docBase}:runQuery`, { method: 'POST', headers: { Authorization: `Bearer ${merchantToken}`, 'Content-Type': 'application/json' }, body: JSON.stringify(query) }, 'merchant query');
    const found = Array.isArray(res.body) ? res.body.filter((r) => r.document).length : -1;
    const expected = merchants.restaurants.filter(({ restaurant: r }) => r.ownerUid === 'test-merchant-1').length;
    const good = res.ok && found === expected && found > 0;
    console.log(`${good ? 'OK  ' : 'FAIL'} merchant1 sees their own restaurants, validated or not: ${found} found, ${expected} expected`);
    if (!good) failed++;
  }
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
