#!/usr/bin/env node
// TEST ONLY – NEVER USE IN PRODUCTION.
//
// Generates the fictional sample data in this folder, from a fixed seed, with no dependency:
//   nearby-merchants/merchants.json, merchants.csv, avatars/*.svg
//   test-accounts/accounts.json, avatars/*.svg
//   ile-de-france-merchants/merchants.json, merchants.csv, merchants-map.html, avatars/*.svg (fixed, #69)
//
//   node fixtures/generate.mjs                          nearby center = emulator default position
//   node fixtures/generate.mjs --lat 48.8674 --lng 2.3637 --preset paris   moves only the nearby set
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
  const skip = new Set(['le', 'la', 'les', 'l', 'chez', 'au', 'aux', 'de', 'du', 'des', 'd', 'et', '&', 'il', 'di', 'à']);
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

// ---------- Île-de-France merchants (#69) ----------

/**
 * A second, fixed set of fictional merchants in Arcueil, Gentilly, Cachan and Paris, for a real-phone
 * check of the driver search (#31). Each small commune keeps a 4 × 5 grid of 20 points; Arcueil also
 * has one pinned test shop (#74) at a fixed coordinate. --lat, --lng and --preset never move it.
 *
 * `osmBox` is each commune's axis-aligned administrative bounding box from OpenStreetMap / Nominatim,
 * read on 2026-11-21 (south, north, west, east). These rectangles overlap near shared borders, so the
 * small communes place their points in `innerBox` instead: a rectangle inside `osmBox`, disjoint from the
 * other inner boxes, whose every point was checked against the commune's OSM boundary polygon on
 * 2026-11-21. Paris places its points in clusters (`PARIS_CLUSTERS`), each a disc that stays inside its
 * arrondissement, away from the Bois de Boulogne and the Bois de Vincennes. See fixtures/README.md.
 */
export const IDF_CITIES = [
  {
    key: 'arcueil', name: 'Arcueil', postcode: '94110', count: 20,
    osmBox: { south: 48.7968847, north: 48.8137846, west: 2.3178747, east: 2.3477147 },
    innerBox: { south: 48.8020, north: 48.8075, west: 2.3290, east: 2.3400 },
    streets: ['avenue Paul Doumer', 'rue Émile Raspail', 'avenue Laplace', 'rue Marius Sidobre', 'rue Cauchy', 'avenue de la Convention'],
  },
  {
    key: 'gentilly', name: 'Gentilly', postcode: '94250', count: 20,
    osmBox: { south: 48.8053916, north: 48.8185339, west: 2.3290690, east: 2.3566126 },
    innerBox: { south: 48.8110, north: 48.8152, west: 2.3415, east: 2.3495 },
    streets: ['avenue Paul Vaillant-Couturier', 'rue Gabriel Péri', 'rue Charles Frérot', 'avenue Jean Jaurès', 'rue Victor Marquigny', 'rue Benoît Malon'],
  },
  {
    key: 'cachan', name: 'Cachan', postcode: '94230', count: 20,
    osmBox: { south: 48.7812240, north: 48.8015527, west: 2.3186757, east: 2.3449625 },
    innerBox: { south: 48.7890, north: 48.7970, west: 2.3240, east: 2.3400 },
    streets: ['avenue Carnot', 'rue Camille Desmoulins', 'avenue du Président Wilson', 'rue Gallieni', 'avenue Aristide Briand', 'rue Guichard'],
  },
  {
    key: 'paris', name: 'Paris', postcode: undefined, count: 50,
    osmBox: { south: 48.8155755, north: 48.9021560, west: 2.2241220, east: 2.4697602 },
    innerBox: undefined,
    streets: undefined,
  },
];

/** Bounding boxes of the two woods inside Paris (OpenStreetMap / Nominatim, 2026-11-21). No Paris point may fall in them. */
export const PARIS_WOODS = {
  'Bois de Boulogne': { south: 48.8480378, north: 48.8803177, west: 2.2252095, east: 2.2791689 },
  'Bois de Vincennes': { south: 48.8170927, north: 48.8459165, west: 2.3997573, east: 2.4696743 },
};

/**
 * Paris clusters in built-up arrondissements. Every point is at most `radiusMeters` from the center, and
 * each center is farther than that from its arrondissement's OSM boundary (checked on 2026-11-21), so the
 * postcode matches. The 13th and 14th border Gentilly and Arcueil, for a drive into Paris.
 */
export const PARIS_CLUSTERS = [
  { key: '14-alesia', label: '14e, Alésia', postcode: '75014', lat: 48.8282, lng: 2.3265, count: 7, streets: ['avenue du Général Leclerc', "rue d'Alésia", 'rue Didot', 'rue de la Tombe-Issoire', 'avenue Jean Moulin'] },
  { key: '13-italie', label: "13e, Place d'Italie", postcode: '75013', lat: 48.8305, lng: 2.3560, count: 7, streets: ["avenue d'Italie", 'boulevard Auguste Blanqui', 'rue Bobillot', 'avenue de Choisy', 'rue de Tolbiac'] },
  { key: '13-maison-blanche', label: '13e, Maison-Blanche', postcode: '75013', lat: 48.8215, lng: 2.3590, count: 6, streets: ["avenue d'Italie", 'rue Damesme', 'rue du Moulin de la Pointe', 'rue Brillat-Savarin', 'rue de la Colonie'] },
  { key: '05-mouffetard', label: '5e, Mouffetard', postcode: '75005', lat: 48.8425, lng: 2.3500, count: 6, streets: ['rue Mouffetard', 'rue Monge', 'rue Lacépède', 'rue Censier', 'rue du Cardinal Lemoine'] },
  { key: '11-oberkampf', label: '11e, Oberkampf', postcode: '75011', lat: 48.8645, lng: 2.3770, count: 6, streets: ['rue Oberkampf', 'rue Saint-Maur', 'rue Jean-Pierre Timbaud', 'avenue Parmentier'] },
  { key: '15-commerce', label: '15e, Commerce', postcode: '75015', lat: 48.8445, lng: 2.2960, count: 6, streets: ['rue du Commerce', 'avenue Émile Zola', 'rue de la Croix-Nivert', 'rue Letellier', 'rue Violet'] },
  { key: '09-martyrs', label: '9e, Martyrs', postcode: '75009', lat: 48.8780, lng: 2.3395, count: 6, streets: ['rue des Martyrs', 'rue de Navarin', 'rue Condorcet', 'rue Lamartine', 'rue Notre-Dame-de-Lorette'] },
  { key: '18-marx-dormoy', label: '18e, Marx-Dormoy', postcode: '75018', lat: 48.8905, lng: 2.3600, count: 6, streets: ['rue Marx Dormoy', 'rue Ordener', 'rue de la Chapelle', 'rue Riquet', 'rue Pajol'] },
];
export const PARIS_CLUSTER_MIN_METERS = 60;
export const PARIS_CLUSTER_RADIUS_METERS = 380;

const IDF_SEED = 20261121;
const IDF_BASE_DATE = Date.UTC(2026, 10, 2, 9, 0, 0); // 2026-11-02T09:00:00Z

/** Categories per city: cafés and restaurants first, then a minority of other food shops. */
const IDF_CATEGORY_MIX = {
  arcueil: { restaurant: 8, cafe: 8, bakery: 2, pizzeria: 1, tea_room: 1 },
  gentilly: { restaurant: 8, cafe: 8, bakery: 2, fast_food: 1, pizzeria: 1 },
  cachan: { restaurant: 8, cafe: 8, bakery: 2, fast_food: 1, tea_room: 1 },
  paris: { restaurant: 20, cafe: 18, bakery: 4, pizzeria: 3, fast_food: 3, tea_room: 2 },
};

// Invented names: a shop word, then an animal and an invariable color. No real brand or chain.
const IDF_PREFIXES = {
  restaurant: ['Bistrot', 'La Table', 'Le Comptoir', 'La Cantine', "L'Auberge"],
  cafe: ['Café', 'Le Petit Café', 'Kiosque à café'],
  bakery: ['Fournil', 'Boulangerie'],
  pizzeria: ['Pizzeria'],
  fast_food: ['Snack'],
  tea_room: ['Salon de thé'],
};
const IDF_ANIMALS = ['du Héron', 'de la Loutre', 'du Renard', "de l'Écureuil", 'du Hibou', 'de la Mésange', 'du Blaireau', 'de la Tortue', 'du Castor', 'de la Baleine', 'du Pélican', 'de la Libellule', 'du Lynx', 'de la Grue', 'du Bison', 'de la Cigogne', 'du Chamois', 'de la Salamandre', 'du Martin-Pêcheur', 'de la Gazelle', 'du Flamant', 'de la Chouette'];
const IDF_COLORS = ['Mauve', 'Céladon', 'Safran', 'Indigo', 'Turquoise', 'Ocre', 'Grenat', 'Cerise'];

// Offers: one base line per category and a condition, so every offer is unique.
const IDF_OFFER_BASES = {
  restaurant: ['Café offert avec le menu du midi', 'Dessert offert avec un plat', '10 % sur le menu chauffeur', 'Boisson offerte avec un plat', 'Entrée offerte avec un menu complet', 'Thé ou café offert après le repas'],
  cafe: ['Un deuxième café offert', 'Viennoiserie offerte avec une boisson chaude', 'Café à 1 €', 'Jus de fruits pressé à moitié prix', 'Cookie maison offert avec un café', 'Grand café au prix du petit'],
  bakery: ['Café offert avec un sandwich', 'Viennoiserie offerte avec une formule', '10 % sur les sandwichs'],
  pizzeria: ['Boisson offerte avec une pizza', 'Une part offerte pour une pizza entière'],
  fast_food: ['Boisson offerte avec un menu', 'Frites offertes avec un burger'],
  tea_room: ['Thé offert avec une pâtisserie', 'Petit gâteau offert avec un thé'],
};
const IDF_OFFER_CONDITIONS = ['pour les chauffeurs', 'avant 11 h', 'entre 14 h et 17 h', 'du lundi au jeudi', 'après 21 h', 'le week-end', 'sur présentation du QR code', 'pour une commande à emporter'];

// Index inside each city (0-based). A few pending and offer-off rows, as in #65, away from the search points.
const IDF_PENDING = { arcueil: [5], gentilly: [9], cachan: [14], paris: [3, 20, 41] };
const IDF_OFFER_OFF = { arcueil: [12], gentilly: [16], cachan: [7], paris: [10, 33, 47] };
// The two merchant accounts own a few, one pending and one with the offer off. The others get an owner profile.
const IDF_OWNED = { 'test-merchant-1': ['arcueil-01', 'paris-01', 'paris-04'], 'test-merchant-2': ['gentilly-01', 'cachan-01', 'paris-11'] };

/**
 * Extra merchants at exact coordinates, appended after the city grids so those points never move.
 * Coordinates are stored at 6 decimals, like the rest of the set.
 */
export const IDF_PINNED = [
  {
    cityKey: 'arcueil',
    latitude: 48.802322,
    longitude: 2.338603,
    name: 'Boutique test Arcueil',
    category: 'cafe',
  },
];

export const idfCityCount = (city) => city.count + IDF_PINNED.filter((p) => p.cityKey === city.key).length;
export const IDF_TOTAL = IDF_CITIES.reduce((n, c) => n + idfCityCount(c), 0);

/** The center of a small commune's inner box: where a driver search from that commune is checked. */
const boxCenter = (b) => ({ latitude: round((b.south + b.north) / 2, 6), longitude: round((b.west + b.east) / 2, 6) });

/** Search points: one per small commune (its inner box center) and one per Paris cluster (its center). */
export function idfSearchPoints() {
  return [
    ...IDF_CITIES.filter((c) => c.innerBox).map((c) => ({ city: c.key, label: c.name, ...boxCenter(c.innerBox) })),
    ...PARIS_CLUSTERS.map((k) => ({ city: 'paris', cluster: k.key, label: `Paris ${k.label}`, latitude: k.lat, longitude: k.lng })),
  ];
}

/** A jittered 4 x 5 grid over the inner box, so a 500 m search anywhere in the box finds shops around. */
function gridPoints(box, count, rng) {
  const rows = 4;
  const cols = Math.ceil(count / rows);
  const out = [];
  for (let i = 0; i < count; i++) {
    const r = Math.floor(i / cols);
    const c = i % cols;
    const lat = box.south + ((r + 0.1 + rng() * 0.8) / rows) * (box.north - box.south);
    const lng = box.west + ((c + 0.1 + rng() * 0.8) / cols) * (box.east - box.west);
    out.push({ latitude: round(lat, 6), longitude: round(lng, 6) });
  }
  return shuffle(out, rng);
}

/** Points of a Paris cluster: spread from 60 to 380 m of the center, on a golden-angle spiral. */
function clusterPoints(cluster, rng) {
  const out = [];
  const start = rng() * 2 * Math.PI;
  for (let k = 0; k < cluster.count; k++) {
    const slot = (PARIS_CLUSTER_RADIUS_METERS - PARIS_CLUSTER_MIN_METERS - 20) / cluster.count;
    const d = PARIS_CLUSTER_MIN_METERS + 10 + slot * k + rng() * slot * 0.8;
    const bearing = start + k * 2.39996323;
    const lat = cluster.lat + (d * Math.cos(bearing)) / 111320;
    const lng = cluster.lng + (d * Math.sin(bearing)) / (111320 * Math.cos((cluster.lat * Math.PI) / 180));
    out.push({ latitude: round(lat, 6), longitude: round(lng, 6), cluster });
  }
  return out;
}

export function buildIdfMerchants() {
  const rng = mulberry32(IDF_SEED);
  const pairs = shuffle(IDF_ANIMALS.flatMap((a) => IDF_COLORS.map((c) => `${a} ${c}`)), rng);
  const offerPools = Object.fromEntries(Object.entries(IDF_OFFER_BASES).map(([cat, bases]) => [cat, shuffle(bases.flatMap((b) => IDF_OFFER_CONDITIONS.map((c) => `${b}, ${c}`)), rng)]));
  const owned = new Map(Object.entries(IDF_OWNED).flatMap(([uid, ids]) => ids.map((id) => [`fixture-idf-${id}`, uid])));
  const entries = [];
  for (const city of IDF_CITIES) {
    const categories = shuffle(Object.entries(IDF_CATEGORY_MIX[city.key]).flatMap(([cat, n]) => Array(n).fill(cat)), rng);
    if (categories.length !== city.count) throw new Error(`${city.key}: category mix has ${categories.length} entries, expected ${city.count}`);
    const points = city.innerBox ? gridPoints(city.innerBox, city.count, rng) : PARIS_CLUSTERS.flatMap((k) => clusterPoints(k, rng));
    for (let i = 0; i < city.count; i++) {
      const category = categories[i];
      const { latitude, longitude, cluster } = points[i];
      const id = `fixture-idf-${city.key}-${pad(i + 1)}`;
      const name = `${pick(IDF_PREFIXES[category], rng)} ${pairs[entries.length]}`;
      const streets = cluster ? cluster.streets : city.streets;
      const postcode = cluster ? cluster.postcode : city.postcode;
      const address = `${1 + Math.floor(rng() * 120)} ${pick(streets, rng)}, ${postcode} ${city.name}`;
      const target = round(Math.min(5, 3 + Math.pow(rng(), 0.6) * 2), 1);
      const reviewCount = 2 + Math.floor(rng() * 3);
      const reviews = shuffle(AUTHORS, rng).slice(0, reviewCount).map((author, k) => {
        const stars = Math.max(3, Math.min(5, Math.round(target + (rng() - 0.5) * 1.4)));
        const bucket = stars === 5 ? 'high' : stars === 4 ? 'mid' : 'low';
        const day = Math.floor(rng() * 120);
        const date = new Date(IDF_BASE_DATE - (day + k) * 86400000).toISOString().slice(0, 10);
        return { author, stars, comment: pick(COMMENTS[stars === 5 && target < 4 ? 'mid' : bucket], rng), date };
      });
      entries.push({
        restaurant: {
          id,
          ownerUid: owned.get(id) ?? `fixture-idf-owner-${city.key}-${pad(i + 1)}`,
          name,
          address,
          location: { geopoint: { latitude, longitude }, geohash: geohash(latitude, longitude) },
          parkingInfo: pick(PARKING, rng),
          offerText: offerPools[category].shift(),
          offerActive: !IDF_OFFER_OFF[city.key].includes(i),
          validated: !IDF_PENDING[city.key].includes(i),
          createdAt: new Date(IDF_BASE_DATE + entries.length * 3600000).toISOString(),
        },
        extras: {
          city: city.name,
          area: cluster ? cluster.label : city.name,
          category,
          categoryLabel: CATEGORIES[category].label,
          hours: hoursFor(category, rng),
          rating: target,
          reviews,
          avatar: `avatars/${id}.svg`,
        },
      });
    }
  }
  for (const pin of IDF_PINNED) {
    const city = IDF_CITIES.find((c) => c.key === pin.cityKey);
    if (!city) throw new Error(`IDF_PINNED: unknown city ${pin.cityKey}`);
    const index = entries.filter((e) => e.extras.city === city.name).length;
    const { latitude, longitude, category, name } = pin;
    const id = `fixture-idf-${city.key}-${pad(index + 1)}`;
    const address = `${1 + Math.floor(rng() * 120)} ${pick(city.streets, rng)}, ${city.postcode} ${city.name}`;
    const target = round(Math.min(5, 3 + Math.pow(rng(), 0.6) * 2), 1);
    const reviewCount = 2 + Math.floor(rng() * 3);
    const reviews = shuffle(AUTHORS, rng).slice(0, reviewCount).map((author, k) => {
      const stars = Math.max(3, Math.min(5, Math.round(target + (rng() - 0.5) * 1.4)));
      const bucket = stars === 5 ? 'high' : stars === 4 ? 'mid' : 'low';
      const day = Math.floor(rng() * 120);
      const date = new Date(IDF_BASE_DATE - (day + k) * 86400000).toISOString().slice(0, 10);
      return { author, stars, comment: pick(COMMENTS[stars === 5 && target < 4 ? 'mid' : bucket], rng), date };
    });
    const offerText = offerPools[category].shift();
    if (!offerText) throw new Error(`IDF_PINNED: no offer left for ${category}`);
    const entry = {
      restaurant: {
        id,
        ownerUid: owned.get(id) ?? `fixture-idf-owner-${city.key}-${pad(index + 1)}`,
        name,
        address,
        location: { geopoint: { latitude, longitude }, geohash: geohash(latitude, longitude) },
        parkingInfo: pick(PARKING, rng),
        offerText,
        offerActive: true,
        validated: true,
        // After the 110 grid merchants, so their createdAt values stay unchanged.
        createdAt: new Date(IDF_BASE_DATE + entries.length * 3600000).toISOString(),
      },
      extras: {
        city: city.name,
        area: city.name,
        category,
        categoryLabel: CATEGORIES[category].label,
        hours: hoursFor(category, rng),
        rating: target,
        reviews,
        avatar: `avatars/${id}.svg`,
      },
    };
    // Built after the grids so later cities keep their RNG, then inserted next to its city
    // so the JSON, the CSV and the map index stay grouped by city.
    const last = entries.findLastIndex((e) => e.extras.city === city.name);
    entries.splice(last + 1, 0, entry);
  }
  const owners = entries
    .map((e) => e.restaurant.ownerUid)
    .filter((uid) => uid.startsWith('fixture-idf-owner-'))
    .map((uid) => {
      const suffix = uid.slice('fixture-idf-owner-'.length);
      return { uid, role: 'merchant', name: `Propriétaire ${suffix} (test)`, email: `owner-idf-${suffix}@driverbreak.test` };
    });
  return {
    _warning: WARNING,
    _notes: [
      'A fixed set of fictional merchants in Arcueil, Gentilly, Cachan and Paris (#69). --lat, --lng and --preset never move it.',
      'Each entry has `restaurant`, which is exactly a document of the `restaurants` collection (see ARCHITECTURE.md), and `extras`, which is NOT part of the schema and is never written to Firestore.',
      'createdAt is an ISO 8601 UTC string here and becomes a Firestore timestamp when seeded.',
      '`cities[].osmBox` is the OpenStreetMap / Nominatim bounding box of the commune (2026-11-21). Small communes place points in `innerBox`, checked against the commune boundary. Paris places them in `parisClusters`.',
      '`searchPoints` are the points the tests run the driver search from.',
      '`owners` are merchant profiles for the restaurants owned by no test account. They get a `users` profile and no sign-in.',
    ],
    cities: IDF_CITIES.map((c) => ({ key: c.key, name: c.name, postcode: c.postcode ?? '75001-75020', count: idfCityCount(c), osmBox: c.osmBox, innerBox: c.innerBox ?? null })),
    parisClusters: PARIS_CLUSTERS.map(({ key, label, postcode, lat, lng, count }) => ({ key, label, postcode, center: { latitude: lat, longitude: lng }, count, radiusMeters: PARIS_CLUSTER_RADIUS_METERS })),
    parisWoods: PARIS_WOODS,
    searchPoints: idfSearchPoints(),
    owners,
    restaurants: entries,
  };
}

const IDF_CSV_COLUMNS = ['id', 'ownerUid', 'name', 'address', 'latitude', 'longitude', 'geohash', 'parkingInfo', 'offerText', 'offerActive', 'validated', 'createdAt', 'city', 'area', 'category', 'rating', 'reviewCount', 'hours', 'reviews', 'avatar'];

function csvCell(v) {
  const s = String(v);
  return /[",\n;]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s;
}

const hoursText = (hours) => DAYS.map((d) => `${d} ${hours[d].length ? hours[d].map((h) => `${h.open}-${h.close}`).join('/') : 'closed'}`).join('; ');
const reviewsText = (reviews) => reviews.map((v) => `${v.author} (${v.stars}/5): ${v.comment}`).join(' | ');

/** The CSV row of an Île-de-France entry, as strings, in IDF_CSV_COLUMNS order. */
function idfCsvValues({ restaurant: r, extras: x }) {
  return [r.id, r.ownerUid, r.name, r.address, r.location.geopoint.latitude, r.location.geopoint.longitude, r.location.geohash, r.parkingInfo, r.offerText, r.offerActive, r.validated, r.createdAt, x.city, x.area, x.category, x.rating, x.reviews.length, hoursText(x.hours), reviewsText(x.reviews), x.avatar].map(String);
}

export function idfMerchantsCsv(data) {
  return [IDF_CSV_COLUMNS.join(','), ...data.restaurants.map((e) => idfCsvValues(e).map(csvCell).join(','))].join('\n') + '\n';
}

/** Google Maps link that opens one exact position. */
export const googleMapsUrl = (latitude, longitude) => `https://www.google.com/maps/search/?api=1&query=${latitude.toFixed(6)},${longitude.toFixed(6)}`;

/** A static, self-contained HTML index of the set, grouped by city: no script, no external file. */
export function idfMapHtml(data) {
  const sections = IDF_CITIES.map((city) => {
    const rows = data.restaurants.filter((e) => e.extras.city === city.name).map(({ restaurant: r, extras: x }) => {
      const { latitude, longitude } = r.location.geopoint;
      const status = [r.validated ? 'validé' : 'en attente', r.offerActive ? 'offre active' : 'offre coupée'].join(', ');
      return `        <tr>
          <td><code>${xml(r.id)}</code></td>
          <td>${xml(r.name)}</td>
          <td>${xml(x.categoryLabel)}</td>
          <td>${xml(x.area)}</td>
          <td>${xml(r.address)}</td>
          <td>${xml(r.offerText)}</td>
          <td>${status}</td>
          <td><a href="${xml(googleMapsUrl(latitude, longitude))}" target="_blank" rel="noopener noreferrer">${latitude.toFixed(6)}, ${longitude.toFixed(6)}</a></td>
        </tr>`;
    });
    const where = city.innerBox
      ? `Points in the inner box ${city.innerBox.south}–${city.innerBox.north} N, ${city.innerBox.west}–${city.innerBox.east} E.`
      : `Points in ${PARIS_CLUSTERS.length} clusters, at most ${PARIS_CLUSTER_RADIUS_METERS} m from their center.`;
    return `  <section id="${city.key}" data-city="${city.name}">
    <h2>${city.name} (${rows.length})</h2>
    <p>${where}</p>
    <table>
      <thead>
        <tr><th>id</th><th>Nom</th><th>Catégorie</th><th>Secteur</th><th>Adresse</th><th>Offre</th><th>Statut</th><th>Coordonnées (Google Maps)</th></tr>
      </thead>
      <tbody>
${rows.join('\n')}
      </tbody>
    </table>
  </section>`;
  });
  const points = data.searchPoints.map((p) => `      <li>${xml(p.label)}: ${p.latitude.toFixed(6)}, ${p.longitude.toFixed(6)}</li>`).join('\n');
  return `<!doctype html>
<html lang="fr">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Île-de-France test merchants</title>
  <style>
    body { font-family: system-ui, sans-serif; margin: 16px; color: #111; background: #fff; }
    .warning { background: #b91c1c; color: #fff; padding: 8px 12px; font-weight: 700; }
    table { border-collapse: collapse; width: 100%; font-size: 14px; }
    th, td { border: 1px solid #ccc; padding: 4px 6px; text-align: left; vertical-align: top; }
    th { background: #f3f4f6; }
  </style>
</head>
<body>
  <p class="warning">${xml(WARNING)}</p>
  <h1>Île-de-France test merchants (${data.restaurants.length})</h1>
  <p>Generated by <code>fixtures/generate.mjs</code> from <code>merchants.json</code>. Each link opens that exact position in Google Maps, in a new tab.</p>
  <p>Driver search points used by the tests:</p>
  <ul>
${points}
  </ul>
${sections.join('\n')}
</body>
</html>
`;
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
  problems.push(...validateIdfOnDisk(root, { nearby: data, accounts: accounts.accounts }));
  return problems;
}

export const RESTAURANT_SCHEMA = ['id', 'ownerUid', 'name', 'address', 'location', 'parkingInfo', 'offerText', 'offerActive', 'validated', 'createdAt'];

/** Problems with one `restaurants` document: exact fields, types, rule lengths and geohash. */
export function restaurantProblems(r) {
  const out = [];
  if (JSON.stringify(Object.keys(r)) !== JSON.stringify(RESTAURANT_SCHEMA)) out.push('fields are not exactly the restaurants schema');
  for (const f of ['id', 'ownerUid', 'name', 'address', 'parkingInfo', 'offerText', 'createdAt']) if (typeof r[f] !== 'string') out.push(`${f} must be a string`);
  if (out.length) return out;
  for (const f of ['id', 'ownerUid', 'name', 'address']) if (!r[f]) out.push(`${f} must not be empty`);
  if (r.name.length > 100 || r.address.length > 300 || r.parkingInfo.length > 200 || r.offerText.length > 200) out.push('a text is longer than the rules allow');
  if (typeof r.offerActive !== 'boolean' || typeof r.validated !== 'boolean') out.push('offerActive and validated must be booleans');
  if (Number.isNaN(Date.parse(r.createdAt)) || new Date(r.createdAt).toISOString() !== r.createdAt) out.push('createdAt must be an ISO 8601 UTC timestamp');
  const loc = r.location ?? {};
  if (JSON.stringify(Object.keys(loc)) !== '["geopoint","geohash"]' || JSON.stringify(Object.keys(loc.geopoint ?? {})) !== '["latitude","longitude"]') {
    out.push('location must be exactly { geopoint: { latitude, longitude }, geohash }');
    return out;
  }
  const { latitude, longitude } = loc.geopoint;
  if (typeof latitude !== 'number' || typeof longitude !== 'number') out.push('geopoint must hold numbers');
  else if (loc.geohash !== geohash(latitude, longitude) || loc.geohash.length !== 10) out.push('wrong geohash');
  return out;
}

export const inBox = (b, latitude, longitude) => latitude >= b.south && latitude <= b.north && longitude >= b.west && longitude <= b.east;
const boxesOverlap = (a, b) => a.south < b.north && b.south < a.north && a.west < b.east && b.west < a.east;

/** Checks of the Île-de-France set (#69). `nearby` is the #65 data, for the id and name collisions. */
export function validateIdfOnDisk(root, { nearby, accounts }) {
  const problems = [];
  const fail = (m) => problems.push(m);
  const dir = join(root, 'ile-de-france-merchants');
  const data = JSON.parse(readFileSync(join(dir, 'merchants.json'), 'utf8'));
  const list = data.restaurants;
  if (list.length !== IDF_TOTAL) fail(`Île-de-France: expected ${IDF_TOTAL} merchants, got ${list.length}`);
  const cities = Object.fromEntries(IDF_CITIES.map((c) => [c.name, c]));
  const nearbyNames = new Set(nearby.restaurants.map((e) => e.restaurant.name));
  const nearbyIds = new Set(nearby.restaurants.map((e) => e.restaurant.id));
  const ids = new Set();
  const names = new Set();
  const offers = new Set();
  const counts = {};
  const categoriesByCity = {};
  for (const { restaurant: r, extras: x } of list) {
    const label = r.id;
    for (const p of restaurantProblems(r)) fail(`${label}: ${p}`);
    if (ids.has(r.id) || nearbyIds.has(r.id)) fail(`${label}: duplicate id`);
    ids.add(r.id);
    if (names.has(r.name) || nearbyNames.has(r.name)) fail(`${label}: duplicate name ${r.name}`);
    names.add(r.name);
    if (offers.has(r.offerText)) fail(`${label}: duplicate offer ${r.offerText}`);
    offers.add(r.offerText);
    const city = cities[x.city];
    if (!city) { fail(`${label}: unknown city ${x.city}`); continue; }
    counts[city.key] = (counts[city.key] ?? 0) + 1;
    (categoriesByCity[city.key] ??= new Set()).add(x.category);
    if (!new RegExp(`^fixture-idf-${city.key}-\\d{2}$`).test(r.id)) fail(`${label}: id must be fixture-idf-${city.key}-NN`);
    if (!CATEGORIES[x.category]) fail(`${label}: unknown category ${x.category}`);
    const { latitude, longitude } = r.location.geopoint;
    if (!inBox(city.osmBox, latitude, longitude)) fail(`${label}: outside the ${city.name} OSM bounding box`);
    if (city.innerBox) {
      if (!inBox(city.innerBox, latitude, longitude)) fail(`${label}: outside the ${city.name} inner box`);
      if (!r.address.endsWith(`, ${city.postcode} ${city.name}`)) fail(`${label}: address must end with ${city.postcode} ${city.name}`);
    } else {
      const cluster = PARIS_CLUSTERS.find((k) => k.label === x.area);
      if (!cluster) fail(`${label}: unknown Paris cluster ${x.area}`);
      else {
        const d = distanceMeters(cluster.lat, cluster.lng, latitude, longitude);
        if (d > PARIS_CLUSTER_RADIUS_METERS) fail(`${label}: ${Math.round(d)} m from the ${cluster.label} center`);
        if (!r.address.endsWith(`, ${cluster.postcode} Paris`)) fail(`${label}: address must end with ${cluster.postcode} Paris`);
      }
      for (const [wood, box] of Object.entries(PARIS_WOODS)) if (inBox(box, latitude, longitude)) fail(`${label}: in the ${wood}`);
    }
    if (!(x.rating >= 3 && x.rating <= 5)) fail(`${label}: rating out of 3.0 to 5.0`);
    if (x.reviews.length < 2 || x.reviews.length > 4) fail(`${label}: expected 2 to 4 reviews`);
    for (const day of DAYS) if (!Array.isArray(x.hours[day])) fail(`${label}: no hours for ${day}`);
    if (!existsSync(join(dir, x.avatar))) fail(`${label}: missing avatar ${x.avatar}`);
  }
  for (const c of IDF_CITIES) {
    if (counts[c.key] !== idfCityCount(c)) fail(`${c.name}: expected ${idfCityCount(c)} merchants, got ${counts[c.key] ?? 0}`);
    if (!categoriesByCity[c.key]?.has('cafe') || !categoriesByCity[c.key]?.has('restaurant')) fail(`${c.name}: needs both cafés and restaurants`);
    if (c.innerBox && !(inBox(c.osmBox, c.innerBox.south, c.innerBox.west) && inBox(c.osmBox, c.innerBox.north, c.innerBox.east))) fail(`${c.name}: inner box is not inside the OSM box`);
  }
  const inner = IDF_CITIES.filter((c) => c.innerBox);
  for (let i = 0; i < inner.length; i++) {
    for (let j = i + 1; j < inner.length; j++) if (boxesOverlap(inner[i].innerBox, inner[j].innerBox)) fail(`${inner[i].name} and ${inner[j].name} inner boxes overlap`);
  }
  const restaurants = list.map((e) => e.restaurant);
  if (restaurants.every((r) => r.validated)) fail('Île-de-France: no pending merchant');
  if (restaurants.every((r) => r.offerActive)) fail('Île-de-France: no merchant with the offer off');
  // A driver at each search point gets a partner of that city, as the app picks it.
  for (const p of data.searchPoints) {
    const partner = selectNearestPartner(restaurants, p.latitude, p.longitude);
    if (!partner) fail(`${p.label}: no visible partner 200 to 500 m away`);
    else if (!partner.id.startsWith(`fixture-idf-${p.city}-`)) fail(`${p.label}: nearest partner ${partner.id} is not in ${p.city}`);
  }
  if (data.searchPoints.length !== IDF_CITIES.length - 1 + PARIS_CLUSTERS.length) fail('Île-de-France: wrong number of search points');

  const [header, ...rows] = parseCsv(readFileSync(join(dir, 'merchants.csv'), 'utf8'));
  if (JSON.stringify(header) !== JSON.stringify(IDF_CSV_COLUMNS)) fail('Île-de-France CSV: wrong header');
  if (rows.length !== list.length) fail(`Île-de-France CSV has ${rows.length} rows, JSON has ${list.length}`);
  rows.forEach((row, i) => {
    if (list[i] && JSON.stringify(row) !== JSON.stringify(idfCsvValues(list[i]))) fail(`Île-de-France CSV row ${i + 1} (${list[i].restaurant.id}) differs from the JSON`);
  });

  const map = readFileSync(join(dir, 'merchants-map.html'), 'utf8');
  if (/<script|<link|@import|url\(/i.test(map)) fail('merchants-map.html must have no script and no external resource');
  const links = mapLinks(map);
  if ((map.match(/google\.com\/maps/g) ?? []).length !== links.length) fail('merchants-map.html has a Google Maps link in another form');
  if (links.length !== list.length) fail(`merchants-map.html has ${links.length} Google Maps links, expected ${list.length}`);
  links.forEach((l, i) => {
    const r = list[i]?.restaurant;
    if (r && (l.latitude !== r.location.geopoint.latitude || l.longitude !== r.location.geopoint.longitude || l.city !== list[i].extras.city)) {
      fail(`merchants-map.html link ${i + 1} does not match ${r.id}`);
    }
  });

  const profiles = new Set([...accounts.map((a) => a.uid), ...data.owners.map((o) => o.uid)]);
  for (const o of data.owners) if (o.role !== 'merchant' || !o.email.endsWith('@driverbreak.test')) fail(`${o.uid}: owners are merchants on the .test domain`);
  for (const r of restaurants) if (!profiles.has(r.ownerUid)) fail(`${r.id}: owner ${r.ownerUid} has no profile`);
  return problems;
}

/** The Google Maps links of merchants-map.html, in order, with the city section each one is in. */
export function mapLinks(html) {
  const out = [];
  const sections = html.split(/<section /).slice(1);
  for (const section of sections) {
    const city = /data-city="([^"]+)"/.exec(section)?.[1];
    for (const m of section.matchAll(/<a href="https:\/\/www\.google\.com\/maps\/search\/\?api=1&amp;query=(-?\d+\.\d{6}),(-?\d+\.\d{6})" target="_blank" rel="noopener noreferrer">/g)) {
      out.push({ city, latitude: Number(m[1]), longitude: Number(m[2]) });
    }
  }
  return out;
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
  const idf = buildIdfMerchants();
  files.set('ile-de-france-merchants/merchants.json', json(idf));
  files.set('ile-de-france-merchants/merchants.csv', idfMerchantsCsv(idf));
  files.set('ile-de-france-merchants/merchants-map.html', idfMapHtml(idf));
  for (const { restaurant, extras } of idf.restaurants) {
    files.set(`ile-de-france-merchants/${extras.avatar}`, avatarSvg({ text: initials(restaurant.name), color: CATEGORIES[extras.category].color }));
  }
  return { files, merchants, accounts, idf };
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
    console.log(`OK: ${files.size} files match the generator, and the JSON, the CSV, the map index, the schema, the distances and the city boxes are consistent.`);
    return;
  }
  for (const dir of ['nearby-merchants/avatars', 'test-accounts/avatars', 'ile-de-france-merchants/avatars']) {
    const full = join(root, dir);
    mkdirSync(full, { recursive: true });
    for (const f of readdirSync(full)) if (f.endsWith('.svg')) rmSync(join(full, f));
  }
  for (const [path, content] of files) writeFileSync(join(root, path), content);
  console.log(`Wrote ${files.size} files: nearby merchants centered on ${args.lat}, ${args.lng} (${args.preset}), and the fixed Île-de-France set.`);
}

if (process.argv[1] === fileURLToPath(import.meta.url)) main();
