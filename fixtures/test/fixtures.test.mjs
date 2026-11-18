// TEST ONLY – NEVER USE IN PRODUCTION.
//
// Integration tests of the fixtures (#65, #66), against the local Auth and Firestore emulators:
//   firestore-tests/node_modules/.bin/firebase emulators:exec --only auth,firestore --project demo-driver-break \
//     "node --test fixtures/test/fixtures.test.mjs"
// or `npm run test:fixtures` in firestore-tests/, which CI runs. The tests clear both emulators.
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { mkdtempSync, readFileSync, readdirSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { after, before, describe, test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { MAX_SEARCH_RADIUS_METERS, distanceMeters, selectNearestPartner } from '../geo.mjs';
import { PROFILE_FIELDS, call, driverSearch, expectedSearch, signIn } from '../seed-emulators.mjs';

const FIXTURES = dirname(dirname(fileURLToPath(import.meta.url)));
const PROJECT = 'demo-driver-break';
const AUTH_HOST = process.env.FIREBASE_AUTH_EMULATOR_HOST;
const FIRESTORE_HOST = process.env.FIRESTORE_EMULATOR_HOST;
const OWNER = { Authorization: 'Bearer owner', 'Content-Type': 'application/json' };
const PASSWORD = 'driverbreak-test';

const accounts = JSON.parse(readFileSync(join(FIXTURES, 'test-accounts/accounts.json'), 'utf8')).accounts;
const merchants = JSON.parse(readFileSync(join(FIXTURES, 'nearby-merchants/merchants.json'), 'utf8'));
const authBase = `http://${AUTH_HOST}/identitytoolkit.googleapis.com/v1`;
const docBase = `http://${FIRESTORE_HOST}/v1/projects/${PROJECT}/databases/(default)/documents`;

/** Runs a fixtures script with a clean environment plus `env`. */
function run(script, args = [], env = {}) {
  const base = { PATH: process.env.PATH, HOME: process.env.HOME };
  return spawnSync(process.execPath, [join(FIXTURES, script), ...args], { env: { ...base, ...env }, encoding: 'utf8' });
}

const LOCAL_ENV = { FIREBASE_AUTH_EMULATOR_HOST: AUTH_HOST, FIRESTORE_EMULATOR_HOST: FIRESTORE_HOST };
const seed = (args = [], env = {}) => run('seed-emulators.mjs', args, { ...LOCAL_ENV, ...env });

async function clearEmulators() {
  await fetch(`http://${AUTH_HOST}/emulator/v1/projects/${PROJECT}/accounts`, { method: 'DELETE' });
  await fetch(`http://${FIRESTORE_HOST}/emulator/v1/projects/${PROJECT}/databases/(default)/documents`, { method: 'DELETE' });
}

async function countAccounts() {
  const res = await call(`${authBase}/projects/${PROJECT}/accounts:query`, { method: 'POST', headers: OWNER, body: JSON.stringify({ returnUserInfo: false }) }, 'count accounts');
  return Number(res.body.recordsCount ?? 0);
}

async function listIds(collection) {
  const res = await call(`${docBase}/${collection}?pageSize=300`, { headers: OWNER }, `list ${collection}`);
  return (res.body.documents ?? []).map((d) => d.name.split('/').pop()).sort();
}

describe('generator', () => {
  const dirs = [];
  const tempDir = () => {
    const dir = mkdtempSync(join(tmpdir(), 'fixtures-'));
    dirs.push(dir);
    return dir;
  };
  after(() => dirs.forEach((d) => rmSync(d, { recursive: true, force: true })));

  test('the files in the repository match the generator and pass the checks', () => {
    const res = run('generate.mjs', ['--check']);
    assert.equal(res.status, 0, res.stderr);
  });

  test('two runs give identical files', () => {
    const [a, b] = [tempDir(), tempDir()];
    assert.equal(run('generate.mjs', ['--out', a]).status, 0);
    assert.equal(run('generate.mjs', ['--out', b]).status, 0);
    const files = (dir) => ['nearby-merchants', 'nearby-merchants/avatars', 'test-accounts', 'test-accounts/avatars']
      .flatMap((sub) => readdirSync(join(dir, sub), { withFileTypes: true }).filter((e) => e.isFile()).map((e) => `${sub}/${e.name}`))
      .sort();
    assert.deepEqual(files(a), files(b));
    for (const f of files(a)) assert.equal(readFileSync(join(a, f), 'utf8'), readFileSync(join(b, f), 'utf8'), f);
    assert.equal(readFileSync(join(a, 'nearby-merchants/merchants.json'), 'utf8'), readFileSync(join(FIXTURES, 'nearby-merchants/merchants.json'), 'utf8'));
  });

  test('--lat and --lng move the center, and the result still passes the checks', () => {
    const dir = tempDir();
    const center = ['--lat', '45.764', '--lng', '4.8357'];
    assert.equal(run('generate.mjs', ['--out', dir, ...center]).status, 0);
    const res = run('generate.mjs', ['--out', dir, '--check', ...center]);
    assert.equal(res.status, 0, res.stderr);
    const moved = JSON.parse(readFileSync(join(dir, 'nearby-merchants/merchants.json'), 'utf8'));
    assert.deepEqual([moved.reference.latitude, moved.reference.longitude], [45.764, 4.8357]);
    for (const { restaurant: r } of moved.restaurants) {
      const d = distanceMeters(45.764, 4.8357, r.location.geopoint.latitude, r.location.geopoint.longitude);
      assert.ok(d >= 90 && d <= 5200, `${r.id} at ${d} m`);
    }
    // The check fails when the files were made for another center.
    assert.equal(run('generate.mjs', ['--out', dir, '--check']).status, 1);
  });

  test('the paris preset works', () => {
    const dir = tempDir();
    assert.equal(run('generate.mjs', ['--out', dir, '--preset', 'paris']).status, 0);
    assert.equal(run('generate.mjs', ['--out', dir, '--preset', 'paris', '--check']).status, 0);
  });
});

describe('seed against the local emulators', () => {
  before(async () => {
    assert.ok(AUTH_HOST && FIRESTORE_HOST, 'run under firebase emulators:exec --only auth,firestore');
    await clearEmulators();
  });
  after(clearEmulators);

  test('refuses a missing, remote or disguised emulator host, and writes nothing', async () => {
    const cases = [
      { FIREBASE_AUTH_EMULATOR_HOST: '' },
      { FIRESTORE_EMULATOR_HOST: '' },
      { FIRESTORE_EMULATOR_HOST: 'firestore.googleapis.com:443' },
      { FIREBASE_AUTH_EMULATOR_HOST: '10.0.2.2:9099' },
      { FIREBASE_AUTH_EMULATOR_HOST: 'localhost.example.com:9099' },
      { FIRESTORE_EMULATOR_HOST: 'user@127.0.0.1:8080' },
      { FIRESTORE_EMULATOR_HOST: '127.0.0.1' },
    ];
    for (const env of cases) {
      const res = seed([], env);
      assert.equal(res.status, 2, `${JSON.stringify(env)}: ${res.stdout}${res.stderr}`);
      assert.match(res.stderr, /REFUSED/);
      assert.match(res.stderr, /TEST ONLY – NEVER USE IN PRODUCTION/);
    }
    assert.equal(await countAccounts(), 0);
    assert.deepEqual(await listIds('users'), []);
  });

  test('refuses a project that does not start with demo-, and writes nothing', async () => {
    for (const [args, env] of [[['--project', 'driver-break'], {}], [['--project', 'driver-break-demo-1'], {}], [[], { GCLOUD_PROJECT: 'driver-break-prod' }]]) {
      const res = seed(args, env);
      assert.equal(res.status, 2, `${args} ${JSON.stringify(env)}: ${res.stdout}${res.stderr}`);
      assert.match(res.stderr, /does not start with "demo-"/);
    }
    assert.equal(await countAccounts(), 0);
    assert.deepEqual(await listIds('restaurants'), []);
  });

  test('seeds, and a second run neither fails nor duplicates anything', async () => {
    for (let i = 0; i < 2; i++) {
      const res = seed();
      assert.equal(res.status, 0, res.stderr);
    }
    assert.equal(await countAccounts(), 11);
    const users = await listIds('users');
    assert.deepEqual(users, [...accounts.map((a) => a.uid), ...merchants.owners.map((o) => o.uid)].sort());
    assert.deepEqual(await listIds('restaurants'), merchants.restaurants.map((e) => e.restaurant.id).sort());
  });

  test('replaces an account signed up by hand with a test email under another uid', async () => {
    await call(`${authBase}/projects/${PROJECT}/accounts:delete`, { method: 'POST', headers: OWNER, body: JSON.stringify({ localId: 'test-driver-2' }) }, 'delete');
    const other = await call(`${authBase}/accounts:signUp?key=fake-api-key`, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ email: 'driver2@driverbreak.test', password: 'typed-by-hand', returnSecureToken: true }) }, 'sign up');
    assert.ok(other.ok && other.body.localId !== 'test-driver-2');
    const res = seed(['--only', 'accounts']);
    assert.equal(res.status, 0, res.stderr);
    assert.equal(await countAccounts(), 11);
    assert.equal((await signIn(authBase, 'driver2@driverbreak.test', PASSWORD)).body.localId, 'test-driver-2');
  });

  test('8 drivers, 2 merchants and 1 admin, each with an avatar', () => {
    const roles = accounts.map((a) => a.role);
    assert.deepEqual([roles.filter((r) => r === 'driver').length, roles.filter((r) => r === 'merchant').length, roles.filter((r) => r === 'admin').length], [8, 2, 1]);
    for (const a of accounts) assert.match(readFileSync(join(FIXTURES, 'test-accounts', a.avatar), 'utf8'), /^<svg /);
  });

  test('every account signs in through the Auth emulator REST API and reads back its exact profile', async () => {
    for (const account of accounts) {
      const login = await signIn(authBase, account.email, PASSWORD);
      assert.ok(login.ok, `${account.email}: ${JSON.stringify(login.body)}`);
      assert.equal(login.body.localId, account.uid);
      const profile = await call(`${docBase}/users/${account.uid}`, { headers: { Authorization: `Bearer ${login.body.idToken}` } }, 'read profile');
      assert.ok(profile.ok, `${account.email}: ${JSON.stringify(profile.body)}`);
      const f = profile.body.fields;
      assert.deepEqual(Object.keys(f).sort(), PROFILE_FIELDS, `${account.email} profile fields`);
      assert.equal(f.uid.stringValue, login.body.localId);
      assert.equal(f.role.stringValue, account.role);
      assert.ok(['driver', 'merchant', 'admin'].includes(f.role.stringValue));
      assert.equal(f.email.stringValue, account.email);
      assert.equal(f.name.stringValue, account.name);
      assert.ok(f.createdAt.timestampValue);
    }
  });

  test('a wrong password is rejected', async () => {
    const login = await signIn(authBase, 'driver1@driverbreak.test', 'not-the-password');
    assert.equal(login.ok, false);
  });

  test('the driver search, as the app runs it, finds the expected nearby partner', async () => {
    const login = await signIn(authBase, 'driver1@driverbreak.test', PASSWORD);
    const { latitude, longitude } = merchants.reference;
    const found = await driverSearch(docBase, login.body.idToken, latitude, longitude, MAX_SEARCH_RADIUS_METERS);
    const expected = expectedSearch(merchants, latitude, longitude, MAX_SEARCH_RADIUS_METERS);
    assert.ok(found.length > 0);
    assert.deepEqual(found.map((r) => r.id).sort(), expected.map((r) => r.id).sort());
    assert.ok(found.every((r) => r.validated && r.offerActive));
    // Every visible merchant within 500 m is in the result: the geohash ranges miss none.
    const within = merchants.restaurants.map((e) => e.restaurant)
      .filter((r) => r.validated && r.offerActive && distanceMeters(latitude, longitude, r.location.geopoint.latitude, r.location.geopoint.longitude) <= MAX_SEARCH_RADIUS_METERS);
    for (const r of within) assert.ok(found.some((f) => f.id === r.id), `${r.id} missing`);
    const partner = selectNearestPartner(found, latitude, longitude);
    assert.deepEqual(partner, selectNearestPartner(merchants.restaurants.map((e) => e.restaurant), latitude, longitude));
    assert.ok(partner.distanceMeters >= 200 && partner.distanceMeters <= 500);
  });

  test('the seed --verify run passes', () => {
    const res = seed(['--verify']);
    assert.equal(res.status, 0, `${res.stdout}${res.stderr}`);
    assert.doesNotMatch(res.stdout, /FAIL/);
  });

  test('TEST_ACCOUNTS_PASSWORD replaces the shared password', async () => {
    const res = seed(['--only', 'accounts'], { TEST_ACCOUNTS_PASSWORD: 'another-test-pass' });
    assert.equal(res.status, 0, res.stderr);
    assert.equal((await signIn(authBase, 'admin@driverbreak.test', PASSWORD)).ok, false);
    assert.ok((await signIn(authBase, 'admin@driverbreak.test', 'another-test-pass')).ok);
    assert.equal(seed(['--only', 'accounts'], { TEST_ACCOUNTS_PASSWORD: 'short' }).status, 2);
  });
});
