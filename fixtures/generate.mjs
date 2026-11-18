#!/usr/bin/env node
// TEST ONLY – NEVER USE IN PRODUCTION.
//
// Generates the fictional sample data in this folder, from a fixed seed, with no dependency:
//   nearby-merchants/merchants.json, merchants.csv, avatars/*.svg
//   test-accounts/accounts.json, avatars/*.svg
//
//   node fixtures/generate.mjs                          center = emulator default position
//   node fixtures/generate.mjs --lat 48.8674 --lng 2.3637 --preset paris
//   node fixtures/generate.mjs --check                  generates in memory and checks the files on disk
//   node fixtures/generate.mjs --out /tmp/fixtures      writes (or with --check, checks) another folder
//
// See fixtures/README.md.
import { mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync, existsSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { distanceMeters, geohash, selectNearestPartner } from './geo.mjs';

export { geohash };
export const WARNING = 'TEST ONLY – NEVER USE IN PRODUCTION. Fictional data for the local Firebase emulators.';
const SEED = 20261118;
const BASE_DATE = Date.UTC(2026, 10, 1, 9, 0, 0); // 2026-11-01T09:00:00Z, so the output never depends on the clock

// ---------- Reference point ----------

/**
 * The default is the position the Android emulator `Medium_Phone_API_37.0` reports: 37.422, -122.084,
 * altitude 5 (the emulator's own default, "Googleplex", Mountain View, California).
 *
 * Source, checked on 2026-11-18:
 * - saved in the AVD's ~/.android/avd/Medium_Phone.avd/AVD.conf, section [perAvd]: loc\latitude=37.422,
 *   loc\longitude=-122.084, loc\altitude=5 (user-settings.ini holds no location);
 * - read back on the running emulator, started with its window (Qt UI hidden), with
 *   `adb shell dumpsys location`: Location[gps 37.421998,-122.084000 ... alt=5.0], a fresh fix every 10 s.
 * Started with -no-window, the same AVD reported another point (39.237255, -123.150032), kept in its
 * default_boot snapshot: the Location panel, which sends the AVD.conf point, only runs with the Qt UI.
 * See fixtures/README.md, "Reference point".
 */
export const PRESETS = {
  'mountain-view': {
    lat: 37.422,
    lng: -122.084,
    city: 'Mountain View, CA',
    source: 'Android emulator Medium_Phone_API_37.0: AVD.conf [perAvd] loc\\latitude, loc\\longitude, confirmed with adb shell dumpsys location on the running emulator (2026-11-18)',
    streets: [
      ['Castro St', '94041'], ['El Camino Real', '94040'], ['Shoreline Blvd', '94043'],
      ['Middlefield Rd', '94043'], ['Evelyn Ave', '94041'], ['California St', '94040'],
      ['Villa St', '94041'], ['Dana St', '94041'], ['Hope St', '94041'], ['Bryant St', '94041'],
      ['Rengstorff Ave', '94040'], ['Charleston Rd', '94043'], ['Alma St', '94041'],
      ['Ellis St', '94043'], ['Moffett Blvd', '94043'], ['Whisman Rd', '94043'],
      ['Miramonte Ave', '94040'], ['San Antonio Rd', '94040'], ['Church St', '94041'],
      ['Latham St', '94041'],
    ],
    format: (n, street, zip, city) => `${n} ${street}, ${city} ${zip}`,
  },
  paris: {
    lat: 48.8674,
    lng: 2.3637,
    city: 'Paris',
    source: 'Place de la République, Paris (alternative preset, not tied to the emulator)',
    streets: [
      ['rue du Temple', '75003'], ['rue de Turbigo', '75003'], ['boulevard Voltaire', '75011'],
      ['rue Oberkampf', '75011'], ['rue du Faubourg du Temple', '75010'], ['rue de Bretagne', '75003'],
      ['rue Saint-Maur', '75011'], ['quai de Valmy', '75010'], ['rue Beaubourg', '75003'],
      ['avenue de la République', '75011'], ['rue de Charonne', '75011'], ['rue Réaumur', '75003'],
      ['rue des Archives', '75004'], ['rue Montorgueil', '75002'], ['rue de Belleville', '75019'],
      ['boulevard de Magenta', '75010'], ['rue Jean-Pierre Timbaud', '75011'], ['rue de Rivoli', '75004'],
    ],
    format: (n, street, zip, city) => `${n} ${street}, ${zip} ${city}`,
  },
};

// ---------- Helpers ----------

function mulberry32(seed) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

const pad = (n) => String(n).padStart(2, '0');
const round = (v, digits) => Number(v.toFixed(digits));
const xml = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

function shuffle(items, rng) {
  const out = [...items];
  for (let i = out.length - 1; i > 0; i--) {
    const j = Math.floor(rng() * (i + 1));
    [out[i], out[j]] = [out[j], out[i]];
  }
  return out;
}

const pick = (items, rng) => items[Math.floor(rng() * items.length)];

// ---------- Avatars ----------

function initials(name) {
  const skip = new Set(['le', 'la', 'les', 'l', 'chez', 'au', 'aux', 'de', 'du', 'des', 'd', 'et', '&', 'il', 'di']);
  const words = name.split(/[\s'’\-]+/).filter((w) => w && !skip.has(w.toLowerCase()));
  const letters = (words.length >= 2 ? [words[0], words[1]] : [words[0] ?? name]).map((w) => w[0].toUpperCase());
  return letters.join('');
}

function avatarSvg({ text, color, label }) {
  const caption = label
    ? `<text x="64" y="104" font-family="Helvetica, Arial, sans-serif" font-size="14" fill="#ffffff" text-anchor="middle">${xml(label)}</text>`
    : '';
  const y = label ? 70 : 82;
  return `<svg xmlns="http://www.w3.org/2000/svg" width="128" height="128" viewBox="0 0 128 128" role="img" aria-label="${xml(label ?? text)}">
  <title>${xml(label ?? text)} (test avatar)</title>
  <circle cx="64" cy="64" r="64" fill="${color}"/>
  <text x="64" y="${y}" font-family="Helvetica, Arial, sans-serif" font-size="46" font-weight="700" fill="#ffffff" text-anchor="middle">${xml(text)}</text>
  ${caption}
</svg>
`;
}

// ---------- Merchants ----------

const CATEGORIES = {
  restaurant: { label: 'Restaurant', color: '#c0392b' },
  cafe: { label: 'Café', color: '#8e5b3a' },
  bakery: { label: 'Boulangerie', color: '#d68910' },
  grocery: { label: 'Épicerie', color: '#239b56' },
  fast_food: { label: 'Restauration rapide', color: '#d35400' },
  pizzeria: { label: 'Pizzeria', color: '#b03a6b' },
  tea_room: { label: 'Salon de thé', color: '#6c5ce7' },
};

// Invented names only. Any resemblance to a real shop is a coincidence.
const NAMES = {
  restaurant: ['Chez Marcelline', 'Le Tournesol Bleu', "La Table d'Odile", 'Casa Coriandre', 'Le Petit Mistral', 'Maison Pivoine', 'Le Comptoir des Cigales', "L'Atelier du Basilic", 'Auberge Belle-Étoile', "Le Jardin d'Ysée", 'Chez Tonton Armand', 'La Cantine des Mouettes'],
  cafe: ['Café Quatre Saisons', 'Le Moka Rieur', 'Torréfaction Lucioles', 'Café du Coin Tranquille', "L'Heure Bleue Café", 'Le Grain Doré', 'Café Zéphyr', 'Espresso Marmotte'],
  bakery: ["Boulangerie Pain d'Épi", 'Maison Levain & Fils', "La Mie Dorée d'Anaïs", 'Le Fournil de Rose', 'Boulangerie Les Deux Meules', 'Pétrin Matinal', 'Au Croissant Pressé'],
  grocery: ['Épicerie Les Quatre Vents', 'Primeur du Petit Marché', 'Épicerie Fine Bergamote', "Le Panier d'Hortense", 'Supérette Mille Pommes', 'Cave & Épicerie Saint-Clair'],
  fast_food: ['Burger Fabrique', 'Tacos Soleil Levant', 'Wrap Express Tamaris', 'Kebab Étoile du Sud', 'Poulet Croustillant Maya', 'Bowl Minute'],
  pizzeria: ['Pizzeria Pomodorino', 'Il Forno di Luca', 'Pizza Napolina Express', 'La Margherita Cachée'],
  tea_room: ['Salon de Thé Jasmin', 'Thé & Gaufres Cannelle'],
};

const PARKING = [
  'stationnement souvent disponible',
  'stationnement possible en face, quelques minutes',
  'stationnement difficile aux heures de pointe',
  'arrêt minute devant la porte',
  'parking public à 100 m',
  'places de stationnement dans la rue, souvent libres le matin',
  'stationnement limité, prévoir quelques minutes',
];

const OFFERS = {
  restaurant: ['Café offert pour tout menu du midi', 'Dessert offert sur présentation du QR code', '10 % sur le menu chauffeur', 'Boisson offerte avec un plat'],
  cafe: ['Un deuxième café offert', 'Viennoiserie offerte pour une boisson chaude', 'Café à 1 € pour les chauffeurs'],
  bakery: ['Un café offert pour un sandwich', 'Une viennoiserie offerte pour une formule', '10 % sur les sandwichs'],
  grocery: ['Une bouteille d’eau offerte', 'Un fruit de saison offert', '5 % sur les plats préparés'],
  fast_food: ['Boisson offerte avec un menu', 'Frites offertes sur présentation du QR code', 'Menu chauffeur à prix réduit'],
  pizzeria: ['Boisson offerte avec une pizza', 'Une part offerte pour une pizza entière', '10 % sur les pizzas à emporter'],
  tea_room: ['Un thé offert avec une pâtisserie', 'Un petit gâteau offert', 'Boisson chaude à moitié prix'],
};

const AUTHORS = ['Julien', 'Sofia', 'Mehdi', 'Camille', 'Inès', 'Thomas', 'Nadia', 'Paul', 'Yasmine', 'Lucas', 'Élise', 'Antoine', 'Sarah', 'Hugo', 'Marine', 'Bastien'];
const COMMENTS = {
  high: [
    'Accueil chaleureux et service rapide, je recommande.',
    'Très bon rapport qualité-prix, on y revient chaque semaine.',
    'Produits frais et généreux, rien à redire.',
    'Parfait pour une pause entre deux courses.',
    'Équipe souriante, tout est savoureux.',
    "Excellente découverte, l'offre du jour est un vrai plus.",
    'Rapide, propre et délicieux.',
  ],
  mid: [
    'Bon moment, un peu d’attente le midi.',
    'Bonne cuisine, les portions pourraient être plus grandes.',
    'Sympa, mais le stationnement est compliqué à l’heure de pointe.',
    'Service un peu lent, mais le plat était très bon.',
    'Correct et honnête, sans surprise.',
  ],
  low: [
    'Moyen, l’attente était longue.',
    'Ça manque un peu de saveur, dommage.',
    'Prix un peu élevés pour ce que c’est.',
    'Accueil sympathique mais cuisine inégale.',
  ],
};

const DAYS = ['mon', 'tue', 'wed', 'thu', 'fri', 'sat', 'sun'];
const range = (open, close) => [{ open, close }];
// A close time earlier than the open time means the next day (so "18:00"–"02:00" is open past midnight).
function hoursFor(category, rng) {
  const week = (weekday, sat, sun) => Object.fromEntries(DAYS.map((d, i) => [d, i < 5 ? weekday : i === 5 ? sat : sun]));
  const lunchDinner = [{ open: '11:45', close: '14:30' }, { open: '18:30', close: '22:30' }];
  const patterns = {
    restaurant: [
      { ...week(lunchDinner, lunchDinner, []), mon: [] },
      week(lunchDinner, [{ open: '18:30', close: '23:00' }], lunchDinner),
      week(range('12:00', '23:30'), range('12:00', '23:59'), range('12:00', '22:00')),
      week(range('18:00', '02:00'), range('18:00', '03:00'), []),
    ],
    cafe: [
      week(range('07:00', '19:00'), range('08:00', '19:00'), range('09:00', '17:00')),
      { ...week(range('07:30', '18:00'), range('08:30', '18:00'), []), mon: [] },
      week(range('06:30', '22:00'), range('07:30', '23:00'), range('08:00', '20:00')),
    ],
    bakery: [
      { ...week(range('06:30', '19:30'), range('06:30', '19:30'), range('07:00', '13:00')), mon: [] },
      week(range('06:00', '20:00'), range('06:00', '20:00'), range('06:30', '14:00')),
      { ...week(range('07:00', '19:00'), range('07:00', '19:00'), []), mon: [] },
    ],
    grocery: [
      week(range('08:00', '21:00'), range('08:00', '21:00'), range('09:00', '13:00')),
      week(range('07:30', '22:00'), range('07:30', '22:00'), range('08:00', '22:00')),
      { ...week(range('09:00', '19:30'), range('09:00', '19:30'), []), mon: [] },
    ],
    fast_food: [
      week(range('11:00', '23:00'), range('11:00', '00:30'), range('12:00', '23:00')),
      week(range('11:30', '02:00'), range('11:30', '03:00'), range('12:00', '02:00')),
      week(range('11:00', '15:00'), range('11:00', '15:00'), []),
    ],
    pizzeria: [
      { ...week([{ open: '11:30', close: '14:00' }, { open: '18:00', close: '23:00' }], range('18:00', '23:30'), range('18:00', '22:30')), mon: [] },
      week(range('11:30', '23:30'), range('11:30', '00:30'), range('18:00', '23:00')),
    ],
    tea_room: [
      { ...week(range('10:00', '18:30'), range('10:00', '19:00'), range('11:00', '18:00')), mon: [] },
      week(range('09:30', '19:00'), range('09:30', '19:30'), range('10:00', '18:00')),
    ],
  };
  return pick(patterns[category], rng);
}

/** Distances in meters, ascending: a few very close, most in the middle, some far. */
function targetDistances(rng, count) {
  const near = [110, 165, 240, 320, 395, 470];
  const out = [...near];
  const bands = [[560, 1500, 12], [1500, 3000, 14], [3000, 5000, count - near.length - 26]];
  for (const [lo, hi, n] of bands) {
    for (let i = 0; i < n; i++) {
      const slot = (hi - lo) / n;
      out.push(Math.round(lo + slot * i + rng() * slot * 0.9));
    }
  }
  return out.sort((a, b) => a - b);
}

// Index in the distance order. 1 is the nearest pending merchant, 3 the nearest with its offer off.
const PENDING = new Set([1, 7, 12, 19, 24, 30, 38]);
const OFFER_OFF = new Set([3, 9, 16, 27, 33]);
const MERCHANT1_OWNS = new Set([0, 1, 4, 10, 22, 31]);
const MERCHANT2_OWNS = new Set([2, 3, 8, 15, 29]);

export function buildMerchants({ lat, lng, presetName }) {
  const preset = PRESETS[presetName];
  const rng = mulberry32(SEED);
  const flat = Object.entries(NAMES).flatMap(([category, names]) => names.map((name) => ({ category, name })));
  const shops = shuffle(flat, rng);
  const distances = targetDistances(rng, shops.length);
  const entries = shops.map((shop, i) => {
    const bearing = rng() * 2 * Math.PI;
    const dLat = (distances[i] * Math.cos(bearing)) / 111320;
    const dLng = (distances[i] * Math.sin(bearing)) / (111320 * Math.cos((lat * Math.PI) / 180));
    const latitude = round(lat + dLat, 6);
    const longitude = round(lng + dLng, 6);
    const [street, zip] = pick(preset.streets, rng);
    const number = 1 + Math.floor(rng() * 480);
    const target = round(Math.min(5, 3 + Math.pow(rng(), 0.6) * 2), 1);
    const reviewCount = 2 + Math.floor(rng() * 3);
    const authors = shuffle(AUTHORS, rng).slice(0, reviewCount);
    const reviews = authors.map((author, k) => {
      const stars = Math.max(3, Math.min(5, Math.round(target + (rng() - 0.5) * 1.4)));
      const bucket = stars === 5 ? 'high' : stars === 4 ? 'mid' : 'low';
      const day = Math.floor(rng() * 120);
      const date = new Date(BASE_DATE - (day + k) * 86400000).toISOString().slice(0, 10);
      return { author, stars, comment: pick(COMMENTS[stars === 5 && target < 4 ? 'mid' : bucket], rng), date };
    });
    const id = `fixture-restaurant-${pad(i + 1)}`;
    const ownerUid = MERCHANT1_OWNS.has(i) ? 'test-merchant-1' : MERCHANT2_OWNS.has(i) ? 'test-merchant-2' : `fixture-owner-${pad(i + 1)}`;
    const avatar = `avatars/${id}.svg`;
    return {
      restaurant: {
        id,
        ownerUid,
        name: shop.name,
        address: preset.format(number, street, zip, preset.city),
        location: { geopoint: { latitude, longitude }, geohash: geohash(latitude, longitude) },
        parkingInfo: pick(PARKING, rng),
        offerText: pick(OFFERS[shop.category], rng),
        offerActive: !OFFER_OFF.has(i),
        validated: !PENDING.has(i),
        createdAt: new Date(BASE_DATE + i * 3600000).toISOString(),
      },
      extras: {
        category: shop.category,
        categoryLabel: CATEGORIES[shop.category].label,
        distanceFromReferenceMeters: Math.round(distanceMeters(lat, lng, latitude, longitude)),
        hours: hoursFor(shop.category, rng),
        rating: target,
        reviews,
        avatar,
      },
    };
  });

  const owners = [...new Set(entries.map((e) => e.restaurant.ownerUid))]
    .filter((uid) => uid.startsWith('fixture-owner-'))
    .map((uid) => ({
      uid,
      role: 'merchant',
      name: `Propriétaire ${uid.slice(-2)} (test)`,
      email: `owner-${uid.slice(-2)}@driverbreak.test`,
    }));

  return {
    _warning: WARNING,
    _notes: [
      'Each entry has `restaurant`, which is exactly a document of the `restaurants` collection (see ARCHITECTURE.md), and `extras`, which is NOT part of the schema.',
      'The security rules reject unknown fields on `restaurants`, so `extras` is never written to Firestore. It only lives in these files.',
      'createdAt is an ISO 8601 UTC string here and becomes a Firestore timestamp when seeded.',
      'A close time earlier than the open time in `extras.hours` means the next day. An empty list means closed.',
      '`owners` are merchant profiles for the restaurants owned by no test account. They get a `users` profile and no sign-in.',
    ],
    reference: { latitude: lat, longitude: lng, preset: presetName, city: preset.city, source: lat === preset.lat && lng === preset.lng ? preset.source : `--lat/--lng override (preset ${presetName} only gives the street names)` },
    owners,
    restaurants: entries,
  };
}

export function merchantsCsv(data) {
  const cols = ['id', 'ownerUid', 'name', 'address', 'latitude', 'longitude', 'geohash', 'parkingInfo', 'offerText', 'offerActive', 'validated', 'createdAt', 'category', 'distanceFromReferenceMeters', 'rating', 'reviewCount', 'hours', 'reviews', 'avatar'];
  const cell = (v) => {
    const s = String(v);
    return /[",\n;]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
  };
  const rows = data.restaurants.map(({ restaurant: r, extras: x }) => {
    const hours = DAYS.map((d) => `${d} ${x.hours[d].length ? x.hours[d].map((h) => `${h.open}-${h.close}`).join('/') : 'closed'}`).join('; ');
    const reviews = x.reviews.map((v) => `${v.author} (${v.stars}/5): ${v.comment}`).join(' | ');
    return [r.id, r.ownerUid, r.name, r.address, r.location.geopoint.latitude, r.location.geopoint.longitude, r.location.geohash, r.parkingInfo, r.offerText, r.offerActive, r.validated, r.createdAt, x.category, x.distanceFromReferenceMeters, x.rating, x.reviews.length, hours, reviews, x.avatar].map(cell).join(',');
  });
  return [cols.join(','), ...rows].join('\n') + '\n';
}

// ---------- Test accounts ----------

const DRIVER_PEOPLE = [
  ['Alice Renard', 'Renard', '#e67e22'],
  ['Bruno Panda', 'Panda', '#2c3e50'],
  ['Chloé Hibou', 'Hibou', '#8e6e53'],
  ['David Koala', 'Koala', '#7f8c8d'],
  ['Emma Loutre', 'Loutre', '#2980b9'],
  ['Farid Zèbre', 'Zèbre', '#34495e'],
  ['Gaëlle Toucan', 'Toucan', '#16a085'],
  ['Hugo Girafe', 'Girafe', '#d4ac0d'],
];

export function buildAccounts() {
  const drivers = DRIVER_PEOPLE.map(([name, animal, color], i) => ({
    uid: `test-driver-${i + 1}`,
    role: 'driver',
    name,
    email: `driver${i + 1}@driverbreak.test`,
    avatar: `avatars/driver${i + 1}.svg`,
    avatarText: animal[0].toUpperCase(),
    avatarLabel: animal,
    avatarColor: color,
  }));
  const merchants = [
    ['Manon Boulanger', 'test-merchant-1', 'merchant1@driverbreak.test', 'M1', '#c0392b'],
    ['Nicolas Marchand', 'test-merchant-2', 'merchant2@driverbreak.test', 'M2', '#27ae60'],
  ].map(([name, uid, email, text, color], i) => ({
    uid, role: 'merchant', name, email, avatar: `avatars/merchant${i + 1}.svg`, avatarText: text, avatarLabel: 'Commerçant', avatarColor: color,
  }));
  const admin = { uid: 'test-admin-1', role: 'admin', name: 'Admin Test', email: 'admin@driverbreak.test', avatar: 'avatars/admin.svg', avatarText: 'A', avatarLabel: 'Admin', avatarColor: '#111827' };
  return {
    _warning: WARNING,
    _notes: [
      'The shared password is in fixtures/README.md and in seed-emulators.mjs. It can be replaced with TEST_ACCOUNTS_PASSWORD.',
      'A profile holds only the real `users` fields: uid, role, name, email, createdAt. avatar* fields are for the files only, never written to Firestore.',
      'The admin role is only ever created by the emulator seed, never from the app.',
    ],
    accounts: [...drivers, ...merchants, admin],
  };
}


// ---------- Semantic checks (used by --check) ----------

/** Reads the files on disk and returns a list of problems. Empty means everything is consistent. */
export function validateOnDisk(root, { lat, lng }) {
  const problems = [];
  const fail = (m) => problems.push(m);
  const data = JSON.parse(readFileSync(join(root, 'nearby-merchants/merchants.json'), 'utf8'));
  const accounts = JSON.parse(readFileSync(join(root, 'test-accounts/accounts.json'), 'utf8'));
  const schema = ['id', 'ownerUid', 'name', 'address', 'location', 'parkingInfo', 'offerText', 'offerActive', 'validated', 'createdAt'];
  const list = data.restaurants;
  if (list.length < 40 || list.length > 50) fail(`expected 40 to 50 merchants, got ${list.length}`);
  const categories = new Set(list.map((e) => e.extras.category));
  if (categories.size < 5) fail(`expected at least 5 categories, got ${categories.size}`);
  const ids = new Set();
  const names = new Set();
  let near = 0;
  let far = 0;
  for (const { restaurant: r, extras: x } of list) {
    const label = r.id;
    if (ids.has(r.id)) fail(`${label}: duplicate id`);
    ids.add(r.id);
    if (names.has(r.name)) fail(`${label}: duplicate name`);
    names.add(r.name);
    if (JSON.stringify(Object.keys(r)) !== JSON.stringify(schema)) fail(`${label}: fields are not exactly the restaurants schema`);
    if (r.name.length > 100 || r.address.length > 300 || r.parkingInfo.length > 200 || r.offerText.length > 200) fail(`${label}: a text is longer than the rules allow`);
    for (const f of ['id', 'ownerUid', 'name', 'address', 'parkingInfo', 'offerText', 'createdAt']) {
      if (typeof r[f] !== 'string') fail(`${label}: ${f} must be a string`);
    }
    for (const f of ['id', 'ownerUid', 'name', 'address']) if (!r[f]) fail(`${label}: ${f} must not be empty`);
    if (r.id !== label || !/^fixture-restaurant-\d{2}$/.test(r.id)) fail(`${label}: id must be fixture-restaurant-NN`);
    if (typeof r.offerActive !== 'boolean' || typeof r.validated !== 'boolean') fail(`${label}: offerActive and validated must be booleans`);
    if (Number.isNaN(Date.parse(r.createdAt)) || new Date(r.createdAt).toISOString() !== r.createdAt) fail(`${label}: createdAt must be an ISO 8601 UTC timestamp`);
    if (JSON.stringify(Object.keys(r.location)) !== '["geopoint","geohash"]' || JSON.stringify(Object.keys(r.location.geopoint)) !== '["latitude","longitude"]') {
      fail(`${label}: location must be exactly { geopoint: { latitude, longitude }, geohash }`);
    }
    if (typeof r.location.geopoint.latitude !== 'number' || typeof r.location.geopoint.longitude !== 'number') fail(`${label}: geopoint must hold numbers`);
    const { latitude, longitude } = r.location.geopoint;
    if (r.location.geohash !== geohash(latitude, longitude) || r.location.geohash.length > 12) fail(`${label}: wrong geohash`);
    const d = distanceMeters(lat, lng, latitude, longitude);
    if (d < 90 || d > 5200) fail(`${label}: ${Math.round(d)} m from the center, expected 100 m to 5 km`);
    if (Math.abs(d - x.distanceFromReferenceMeters) > 1) fail(`${label}: distanceFromReferenceMeters is wrong`);
    if (d <= 500) near++;
    if (d >= 3000) far++;
    if (!(x.rating >= 3 && x.rating <= 5)) fail(`${label}: rating out of 3.0 to 5.0`);
    if (x.reviews.length < 2 || x.reviews.length > 4) fail(`${label}: expected 2 to 4 reviews`);
    for (const day of DAYS) if (!Array.isArray(x.hours[day])) fail(`${label}: no hours for ${day}`);
    if (!existsSync(join(root, 'nearby-merchants', x.avatar))) fail(`${label}: missing avatar ${x.avatar}`);
  }
  if (near < 4) fail(`expected a few merchants within 500 m, got ${near}`);
  if (far < 4) fail(`expected a few merchants beyond 3 km, got ${far}`);
  if (list.every((e) => e.restaurant.validated)) fail('no pending merchant');
  if (list.every((e) => e.restaurant.offerActive)) fail('no merchant with the offer off');
  if (!list.some((e) => DAYS.some((d) => e.extras.hours[d].length === 0))) fail('no merchant closed on a day');
  if (!list.some((e) => DAYS.some((d) => e.extras.hours[d].some((h) => h.close < h.open)))) fail('no merchant open past midnight');
  // A driver standing on the center must get a partner, as the app picks it: 200 to 500 m, validated, offer on.
  if (!selectNearestPartner(list.map((e) => e.restaurant), lat, lng)) fail('no visible partner 200 to 500 m from the center');

  // The CSV has the same rows as the JSON.
  const csv = parseCsv(readFileSync(join(root, 'nearby-merchants/merchants.csv'), 'utf8'));
  const [header, ...rows] = csv;
  if (rows.length !== list.length) fail(`CSV has ${rows.length} rows, JSON has ${list.length}`);
  rows.forEach((row, i) => {
    const o = Object.fromEntries(header.map((h, k) => [h, row[k]]));
    const { restaurant: r, extras: x } = list[i];
    const same =
      o.id === r.id && o.ownerUid === r.ownerUid && o.name === r.name && o.address === r.address &&
      Number(o.latitude) === r.location.geopoint.latitude && Number(o.longitude) === r.location.geopoint.longitude &&
      o.geohash === r.location.geohash && o.parkingInfo === r.parkingInfo && o.offerText === r.offerText &&
      o.offerActive === String(r.offerActive) && o.validated === String(r.validated) && o.createdAt === r.createdAt &&
      o.category === x.category && Number(o.rating) === x.rating && Number(o.reviewCount) === x.reviews.length;
    if (!same) fail(`CSV row ${i + 1} (${r.id}) differs from the JSON`);
  });

  const emails = accounts.accounts.map((a) => a.email);
  if (new Set(emails).size !== emails.length) fail('duplicate account email');
  const byRole = (role) => accounts.accounts.filter((a) => a.role === role).length;
  if (byRole('driver') !== 8 || byRole('merchant') !== 2 || byRole('admin') !== 1) fail('expected 8 drivers, 2 merchants and 1 admin');
  for (const a of [...accounts.accounts, ...data.owners]) {
    if (!['driver', 'merchant', 'admin'].includes(a.role)) fail(`${a.uid}: unknown role ${a.role}`);
    if (!a.uid || !a.name || !a.email) fail(`${a.uid}: uid, name and email are required`);
  }
  for (const o of data.owners) if (o.role !== 'merchant' || !o.email.endsWith('@driverbreak.test')) fail(`${o.uid}: owners are merchants on the .test domain`);
  for (const a of accounts.accounts) {
    if (!a.email.endsWith('@driverbreak.test')) fail(`${a.email}: not on the reserved .test domain`);
    if (!existsSync(join(root, 'test-accounts', a.avatar))) fail(`${a.uid}: missing avatar`);
  }
  const owners = new Set([...accounts.accounts.map((a) => a.uid), ...data.owners.map((o) => o.uid)]);
  for (const { restaurant: r } of list) if (!owners.has(r.ownerUid)) fail(`${r.id}: owner ${r.ownerUid} has no profile`);
  return problems;
}

/** Minimal RFC 4180 reader: quotes, doubled quotes, commas and newlines inside quotes. */
export function parseCsv(text) {
  const rows = [];
  let row = [];
  let cell = '';
  let quoted = false;
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (quoted) {
      if (c === '"' && text[i + 1] === '"') { cell += '"'; i++; }
      else if (c === '"') quoted = false;
      else cell += c;
    } else if (c === '"') quoted = true;
    else if (c === ',') { row.push(cell); cell = ''; }
    else if (c === '\n') { row.push(cell); rows.push(row); row = []; cell = ''; }
    else cell += c;
  }
  if (cell !== '' || row.length) { row.push(cell); rows.push(row); }
  return rows;
}

// ---------- Output ----------

const json = (value) => JSON.stringify(value, null, 2) + '\n';

export function buildAll({ lat, lng, presetName }) {
  const files = new Map();
  const merchants = buildMerchants({ lat, lng, presetName });
  files.set('nearby-merchants/merchants.json', json(merchants));
  files.set('nearby-merchants/merchants.csv', merchantsCsv(merchants));
  for (const { restaurant, extras } of merchants.restaurants) {
    files.set(`nearby-merchants/${extras.avatar}`, avatarSvg({ text: initials(restaurant.name), color: CATEGORIES[extras.category].color }));
  }
  const accounts = buildAccounts();
  files.set('test-accounts/accounts.json', json(accounts));
  for (const a of accounts.accounts) {
    files.set(`test-accounts/${a.avatar}`, avatarSvg({ text: a.avatarText, color: a.avatarColor, label: a.avatarLabel }));
  }
  return { files, merchants, accounts };
}

function parseArgs(argv) {
  const args = { preset: 'mountain-view', lat: undefined, lng: undefined, check: false, out: undefined };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--check') args.check = true;
    else if (a === '--lat') args.lat = Number(argv[++i]);
    else if (a === '--lng') args.lng = Number(argv[++i]);
    else if (a === '--preset') args.preset = argv[++i];
    else if (a === '--out') args.out = argv[++i];
    else throw new Error(`Unknown argument ${a}`);
  }
  if (!PRESETS[args.preset]) throw new Error(`Unknown preset ${args.preset}. Use ${Object.keys(PRESETS).join(' or ')}.`);
  const preset = PRESETS[args.preset];
  args.lat ??= preset.lat;
  args.lng ??= preset.lng;
  if (!Number.isFinite(args.lat) || Math.abs(args.lat) > 85 || !Number.isFinite(args.lng) || Math.abs(args.lng) > 180) {
    throw new Error('--lat must be between -85 and 85 and --lng between -180 and 180.');
  }
  return args;
}

function main() {
  const args = parseArgs(process.argv.slice(2));
  // --out writes (or checks) another folder, so a test can regenerate without touching the repository.
  const root = args.out ? resolve(args.out) : dirname(fileURLToPath(import.meta.url));
  const { files } = buildAll({ lat: args.lat, lng: args.lng, presetName: args.preset });
  if (args.check) {
    // Compares the generated files with the ones on disk, for the same --lat/--lng/--preset.
    const problems = [];
    for (const [path, content] of files) {
      const full = join(root, path);
      if (!existsSync(full)) problems.push(`missing ${path}`);
      else if (readFileSync(full, 'utf8') !== content) problems.push(`differs ${path}`);
    }
    if (problems.length) {
      console.error(`Fixtures are not up to date:\n  ${problems.join('\n  ')}`);
      process.exit(1);
    }
    const semantic = validateOnDisk(root, args);
    if (semantic.length) {
      console.error(`Fixtures are inconsistent:\n  ${semantic.join('\n  ')}`);
      process.exit(1);
    }
    console.log(`OK: ${files.size} files match the generator, and the JSON, the CSV, the schema and the distances are consistent.`);
    return;
  }
  for (const dir of ['nearby-merchants/avatars', 'test-accounts/avatars']) {
    const full = join(root, dir);
    mkdirSync(full, { recursive: true });
    for (const f of readdirSync(full)) if (f.endsWith('.svg')) rmSync(join(full, f));
  }
  for (const [path, content] of files) writeFileSync(join(root, path), content);
  console.log(`Wrote ${files.size} files, centered on ${args.lat}, ${args.lng} (${args.preset}).`);
}

if (process.argv[1] === fileURLToPath(import.meta.url)) main();
