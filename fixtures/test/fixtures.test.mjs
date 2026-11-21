// TEST ONLY – NEVER USE IN PRODUCTION.
//
// Integration tests of the fixtures (#65, #66, #69), against the local Auth and Firestore emulators:
//   firestore-tests/node_modules/.bin/firebase emulators:exec --only auth,firestore --project demo-driver-break \
//     "node --test fixtures/test/fixtures.test.mjs"
// or `npm run test:fixtures` in firestore-tests/, which CI runs. The tests clear both emulators.
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { after, before, describe, test } from 'node:test';
import { fileURLToPath } from 'node:url';
import { IDF_CITIES, PARIS_CLUSTERS, PARIS_CLUSTER_RADIUS_METERS, PARIS_WOODS, RESTAURANT_SCHEMA, inBox, mapLinks, parseCsv } from '../generate.mjs';
import { MAX_SEARCH_RADIUS_METERS, distanceMeters, geohash, selectNearestPartner } from '../geo.mjs';
import { PROFILE_FIELDS, call, driverSearch, expectedSearch, signIn } from '../seed-emulators.mjs';

const FIXTURES = dirname(dirname(fileURLToPath(import.meta.url)));
const PROJECT = 'demo-driver-break';
const AUTH_HOST = process.env.FIREBASE_AUTH_EMULATOR_HOST;
const FIRESTORE_HOST = process.env.FIRESTORE_EMULATOR_HOST;
const OWNER = { Authorization: 'Bearer owner', 'Content-Type': 'application/json' };
const PASSWORD = 'driverbreak-test';

const accounts = JSON.parse(readFileSync(join(FIXTURES, 'test-accounts/accounts.json'), 'utf8')).accounts;
const merchants = JSON.parse(readFileSync(join(FIXTURES, 'nearby-merchants/merchants.json'), 'utf8'));
const IDF_DIR = join(FIXTURES, 'ile-de-france-merchants');
const idf = JSON.parse(readFileSync(join(IDF_DIR, 'merchants.json'), 'utf8'));
const allRestaurants = { restaurants: [...merchants.restaurants, ...idf.restaurants] };
const IDF_FILES = ['ile-de-france-merchants', 'ile-de-france-merchants/avatars'];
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

/** Every document id of a collection. The emulator returns at most 150 documents a page, whatever pageSize asks. */
async function listIds(collection) {
  const ids = [];
  let token = '';
  do {
    const res = await call(`${docBase}/${collection}?pageSize=300${token ? `&pageToken=${encodeURIComponent(token)}` : ''}`, { headers: OWNER }, `list ${collection}`);
    assert.ok(res.ok, `list ${collection}: HTTP ${res.status}`);
    ids.push(...(res.body.documents ?? []).map((d) => d.name.split('/').pop()));
    token = res.body.nextPageToken ?? '';
  } while (token);
  return ids.sort();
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
    const files = (dir) => ['nearby-merchants', 'nearby-merchants/avatars', 'test-accounts', 'test-accounts/avatars', ...IDF_FILES]
      .flatMap((sub) => readdirSync(join(dir, sub), { withFileTypes: true }).filter((e) => e.isFile()).map((e) => `${sub}/${e.name}`))
      .sort();
    assert.deepEqual(files(a), files(b));
    for (const f of files(a)) assert.equal(readFileSync(join(a, f), 'utf8'), readFileSync(join(b, f), 'utf8'), f);
    for (const f of files(a)) assert.equal(readFileSync(join(a, f), 'utf8'), readFileSync(join(FIXTURES, f), 'utf8'), `${f} differs from the repository`);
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
    // The Île-de-France set does not move.
    assertSameIdfFiles(dir);
  });

  test('the paris preset works, and leaves the Île-de-France set as it is', () => {
    const dir = tempDir();
    assert.equal(run('generate.mjs', ['--out', dir, '--preset', 'paris']).status, 0);
    assert.equal(run('generate.mjs', ['--out', dir, '--preset', 'paris', '--check']).status, 0);
    assertSameIdfFiles(dir);
  });

  test('--check fails when an Île-de-France file is edited', () => {
    for (const [file, from, to] of [
      ['merchants-map.html', 'query=48.', 'query=47.'],
      ['merchants.csv', 'Arcueil', 'Arceuil'],
      ['merchants.json', '"validated": true', '"validated": "true"'],
    ]) {
      const dir = tempDir();
      assert.equal(run('generate.mjs', ['--out', dir]).status, 0);
      const path = join(dir, 'ile-de-france-merchants', file);
      writeFileSync(path, readFileSync(path, 'utf8').replace(from, to));
      const res = run('generate.mjs', ['--out', dir, '--check']);
      assert.equal(res.status, 1, file);
      assert.match(res.stderr, new RegExp(`differs ile-de-france-merchants/${file.replace('.', '\\.')}`));
    }
  });
});

/** The Île-de-France files generated in `dir` are the ones in the repository. */
function assertSameIdfFiles(dir) {
  for (const sub of IDF_FILES) {
    const names = readdirSync(join(FIXTURES, sub), { withFileTypes: true }).filter((e) => e.isFile()).map((e) => e.name).sort();
    assert.deepEqual(readdirSync(join(dir, sub), { withFileTypes: true }).filter((e) => e.isFile()).map((e) => e.name).sort(), names);
    for (const n of names) assert.equal(readFileSync(join(dir, sub, n), 'utf8'), readFileSync(join(FIXTURES, sub, n), 'utf8'), `${sub}/${n}`);
  }
}

describe('Île-de-France merchants (#69)', () => {
  const list = idf.restaurants;
  const byCity = (name) => list.filter((e) => e.extras.city === name);

  test('110 merchants: 20 in Arcueil, 20 in Gentilly, 20 in Cachan, 50 in Paris, ids fixture-idf-<city>-NN', () => {
    assert.equal(list.length, 110);
    assert.deepEqual(IDF_CITIES.map((c) => byCity(c.name).length), [20, 20, 20, 50]);
    for (const c of IDF_CITIES) {
      assert.deepEqual(byCity(c.name).map((e) => e.restaurant.id), Array.from({ length: c.count }, (_, i) => `fixture-idf-${c.key}-${String(i + 1).padStart(2, '0')}`));
    }
    const nearbyIds = new Set(merchants.restaurants.map((e) => e.restaurant.id));
    assert.equal(merchants.restaurants.length, 45);
    assert.ok(list.every((e) => !nearbyIds.has(e.restaurant.id)));
  });

  test('every entry is exactly a restaurants document, within the rule lengths, with the app geohash', () => {
    for (const { restaurant: r } of list) {
      assert.deepEqual(Object.keys(r), RESTAURANT_SCHEMA, r.id);
      assert.deepEqual(Object.keys(r.location), ['geopoint', 'geohash'], r.id);
      assert.deepEqual(Object.keys(r.location.geopoint), ['latitude', 'longitude'], r.id);
      for (const f of ['id', 'ownerUid', 'name', 'address', 'parkingInfo', 'offerText', 'createdAt']) assert.equal(typeof r[f], 'string', `${r.id}.${f}`);
      assert.equal(typeof r.offerActive, 'boolean');
      assert.equal(typeof r.validated, 'boolean');
      assert.ok(r.name.length <= 100 && r.address.length <= 300 && r.parkingInfo.length <= 200 && r.offerText.length <= 200, r.id);
      assert.equal(new Date(r.createdAt).toISOString(), r.createdAt);
      const { latitude, longitude } = r.location.geopoint;
      assert.equal(r.location.geohash, geohash(latitude, longitude, 10), r.id);
      assert.equal(r.location.geohash.length, 10);
    }
  });

  test('every point is inside its commune bounding box, after the documented inset, and Paris points avoid the woods', () => {
    for (const c of IDF_CITIES) {
      if (c.innerBox) {
        assert.ok(inBox(c.osmBox, c.innerBox.south, c.innerBox.west) && inBox(c.osmBox, c.innerBox.north, c.innerBox.east), `${c.name} inner box`);
        for (const o of IDF_CITIES.filter((x) => x.innerBox && x !== c)) {
          const apart = c.innerBox.north <= o.innerBox.south || o.innerBox.north <= c.innerBox.south || c.innerBox.east <= o.innerBox.west || o.innerBox.east <= c.innerBox.west;
          assert.ok(apart, `${c.name} and ${o.name} inner boxes overlap`);
        }
      }
      for (const { restaurant: r, extras: x } of byCity(c.name)) {
        const { latitude, longitude } = r.location.geopoint;
        assert.ok(inBox(c.osmBox, latitude, longitude), `${r.id} outside the ${c.name} box`);
        if (c.innerBox) {
          assert.ok(inBox(c.innerBox, latitude, longitude), `${r.id} outside the ${c.name} inner box`);
          for (const o of IDF_CITIES.filter((k) => k.innerBox && k !== c)) assert.ok(!inBox(o.innerBox, latitude, longitude), `${r.id} in the ${o.name} inner box`);
          assert.ok(r.address.endsWith(`, ${c.postcode} ${c.name}`), r.address);
        } else {
          const cluster = PARIS_CLUSTERS.find((k) => k.label === x.area);
          assert.ok(cluster, `${r.id} cluster ${x.area}`);
          assert.ok(distanceMeters(cluster.lat, cluster.lng, latitude, longitude) <= PARIS_CLUSTER_RADIUS_METERS, r.id);
          assert.ok(r.address.endsWith(`, ${cluster.postcode} Paris`), r.address);
          assert.match(cluster.postcode, /^750(0[1-9]|1\d|20)$/);
          for (const [wood, box] of Object.entries(PARIS_WOODS)) assert.ok(!inBox(box, latitude, longitude), `${r.id} in the ${wood}`);
        }
      }
    }
  });

  test('Paris has several clusters, one at least in the 13th or 14th', () => {
    const used = new Set(byCity('Paris').map((e) => e.extras.area));
    assert.ok(used.size >= 5, `${used.size} clusters`);
    assert.ok(PARIS_CLUSTERS.some((k) => used.has(k.label) && ['75013', '75014'].includes(k.postcode)));
    for (const k of PARIS_CLUSTERS) assert.equal(byCity('Paris').filter((e) => e.extras.area === k.label).length, k.count, k.label);
  });

  test('names and offers are unique and do not collide with the nearby set, each city has cafés and restaurants', () => {
    const names = list.map((e) => e.restaurant.name);
    const offers = list.map((e) => e.restaurant.offerText);
    assert.equal(new Set(names).size, 110);
    assert.equal(new Set(offers).size, 110);
    const nearbyNames = new Set(merchants.restaurants.map((e) => e.restaurant.name));
    assert.ok(names.every((n) => !nearbyNames.has(n)));
    for (const c of IDF_CITIES) {
      const cats = new Set(byCity(c.name).map((e) => e.extras.category));
      assert.ok(cats.has('cafe') && cats.has('restaurant'), c.name);
    }
  });

  test('mostly visible, with a few pending and offer-off rows, and every search point finds a partner of its city', () => {
    const visible = list.filter((e) => e.restaurant.validated && e.restaurant.offerActive).length;
    assert.ok(visible >= 95 && visible < 110, `${visible} visible`);
    assert.ok(list.some((e) => !e.restaurant.validated) && list.some((e) => !e.restaurant.offerActive));
    assert.equal(idf.searchPoints.length, 3 + PARIS_CLUSTERS.length);
    for (const p of idf.searchPoints) {
      const partner = selectNearestPartner(allRestaurants.restaurants.map((e) => e.restaurant), p.latitude, p.longitude);
      assert.ok(partner?.id.startsWith(`fixture-idf-${p.city}-`), `${p.label}: ${partner?.id}`);
    }
  });

  test('the CSV equals the JSON', () => {
    const [header, ...rows] = parseCsv(readFileSync(join(IDF_DIR, 'merchants.csv'), 'utf8'));
    assert.equal(rows.length, 110);
    rows.forEach((row, i) => {
      const o = Object.fromEntries(header.map((h, k) => [h, row[k]]));
      const { restaurant: r, extras: x } = list[i];
      assert.deepEqual(
        [o.id, o.ownerUid, o.name, o.address, Number(o.latitude), Number(o.longitude), o.geohash, o.parkingInfo, o.offerText, o.offerActive, o.validated, o.createdAt, o.city, o.category, Number(o.rating), Number(o.reviewCount), o.avatar],
        [r.id, r.ownerUid, r.name, r.address, r.location.geopoint.latitude, r.location.geopoint.longitude, r.location.geohash, r.parkingInfo, r.offerText, String(r.offerActive), String(r.validated), r.createdAt, x.city, x.category, x.rating, x.reviews.length, x.avatar],
        r.id,
      );
    });
  });

  test('each merchant has a local SVG avatar and an owner profile', () => {
    const owners = new Set([...accounts.map((a) => a.uid), ...idf.owners.map((o) => o.uid)]);
    for (const { restaurant: r, extras: x } of list) {
      assert.match(readFileSync(join(IDF_DIR, x.avatar), 'utf8'), /^<svg /, r.id);
      assert.ok(owners.has(r.ownerUid), r.ownerUid);
    }
    assert.equal(readdirSync(join(IDF_DIR, 'avatars')).length, 110);
  });

  test('merchants-map.html: 110 Google Maps links grouped by city, each with its own coordinates', () => {
    const html = readFileSync(join(IDF_DIR, 'merchants-map.html'), 'utf8');
    assert.match(html, /TEST ONLY – NEVER USE IN PRODUCTION/);
    assert.doesNotMatch(html, /<script|<link|<img|<iframe|@import|url\(/i);
    assert.equal((html.match(/google\.com\/maps/g) ?? []).length, 110);
    const links = mapLinks(html);
    assert.equal(links.length, 110);
    assert.deepEqual(IDF_CITIES.map((c) => links.filter((l) => l.city === c.name).length), [20, 20, 20, 50]);
    links.forEach((l, i) => {
      const { restaurant: r, extras: x } = list[i];
      assert.equal(l.city, x.city, r.id);
      assert.equal(l.latitude, r.location.geopoint.latitude, r.id);
      assert.equal(l.longitude, r.location.geopoint.longitude, r.id);
      assert.ok(html.includes(`<code>${r.id}</code>`), r.id);
    });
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
    assert.deepEqual(users, [...accounts.map((a) => a.uid), ...merchants.owners.map((o) => o.uid), ...idf.owners.map((o) => o.uid)].sort());
    // The #65 merchants plus the 110 Île-de-France ones.
    const restaurants = await listIds('restaurants');
    assert.equal(restaurants.length, 155);
    assert.deepEqual(restaurants, allRestaurants.restaurants.map((e) => e.restaurant.id).sort());
  });

  test('a seeded Île-de-France document holds exactly the schema fields, extras left out', async () => {
    const res = await call(`${docBase}/restaurants/fixture-idf-gentilly-03`, { headers: OWNER }, 'read');
    assert.ok(res.ok);
    assert.deepEqual(Object.keys(res.body.fields).sort(), [...RESTAURANT_SCHEMA].sort());
    const r = idf.restaurants.find((e) => e.restaurant.id === 'fixture-idf-gentilly-03').restaurant;
    assert.equal(res.body.fields.location.mapValue.fields.geohash.stringValue, r.location.geohash);
    assert.deepEqual(res.body.fields.location.mapValue.fields.geopoint.geoPointValue, r.location.geopoint);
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

  test('the driver search from Arcueil, Gentilly, Cachan and each Paris cluster finds partners of that city', async () => {
    const login = await signIn(authBase, 'driver1@driverbreak.test', PASSWORD);
    for (const p of idf.searchPoints) {
      const found = await driverSearch(docBase, login.body.idToken, p.latitude, p.longitude, MAX_SEARCH_RADIUS_METERS);
      const expected = expectedSearch(allRestaurants, p.latitude, p.longitude, MAX_SEARCH_RADIUS_METERS);
      assert.ok(found.length > 0, p.label);
      assert.deepEqual(found.map((r) => r.id).sort(), expected.map((r) => r.id).sort(), p.label);
      assert.ok(found.every((r) => r.validated && r.offerActive && r.id.startsWith('fixture-idf-')), p.label);
      const partner = selectNearestPartner(found, p.latitude, p.longitude);
      assert.ok(partner?.id.startsWith(`fixture-idf-${p.city}-`), `${p.label}: ${partner?.id}`);
      assert.ok(partner.distanceMeters >= 200 && partner.distanceMeters <= 500);
    }
  });

  test('the driver search from the Mountain View point returns no Île-de-France merchant', async () => {
    const login = await signIn(authBase, 'driver1@driverbreak.test', PASSWORD);
    const { latitude, longitude } = merchants.reference;
    for (const radius of [MAX_SEARCH_RADIUS_METERS, 5000]) {
      const found = await driverSearch(docBase, login.body.idToken, latitude, longitude, radius);
      assert.ok(found.length > 0);
      assert.ok(found.every((r) => r.id.startsWith('fixture-restaurant-')), `${radius} m`);
    }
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

  test('--only restaurants writes the nearby and the Île-de-France restaurants, and no account', async () => {
    await clearEmulators();
    const res = seed(['--only', 'restaurants']);
    assert.equal(res.status, 0, res.stderr);
    assert.equal(await countAccounts(), 0);
    assert.deepEqual(await listIds('users'), []);
    assert.deepEqual(await listIds('restaurants'), allRestaurants.restaurants.map((e) => e.restaurant.id).sort());
  });
});
