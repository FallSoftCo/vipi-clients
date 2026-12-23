/* Privacy-first worldwide globe localization — 191 hubs across 178 countries, zero network geo/IP tracking. */

const DEG = Math.PI / 180;

// Fallback core hubs active immediately before world-hubs.json finishes loading
export const FALLBACK_HUBS = [
  { id: 'nyc', cc: 'US', city: 'New York', country: 'United States', lon: -74.01, lat: 40.71, r: 'NA', tz: ['America/New_York'], l: ['en'] },
  { id: 'tokyo', cc: 'JP', city: 'Tokyo', country: 'Japan', lon: 139.69, lat: 35.69, r: 'AS', tz: ['Asia/Tokyo'], l: ['ja'] },
  { id: 'madrid', cc: 'ES', city: 'Madrid', country: 'Spain', lon: -3.70, lat: 40.42, r: 'EU', tz: ['Europe/Madrid'], l: ['es'] },
  { id: 'paris', cc: 'FR', city: 'Paris', country: 'France', lon: 2.35, lat: 48.86, r: 'EU', tz: ['Europe/Paris'], l: ['fr'] },
  { id: 'cairo', cc: 'EG', city: 'Cairo', country: 'Egypt', lon: 31.24, lat: 30.04, r: 'AF', tz: ['Africa/Cairo'], l: ['ar'] },
  { id: 'nairobi', cc: 'KE', city: 'Nairobi', country: 'Kenya', lon: 36.82, lat: -1.29, r: 'AF', tz: ['Africa/Nairobi'], l: ['sw'] },
  { id: 'rio', cc: 'BR', city: 'Rio de Janeiro', country: 'Brazil', lon: -43.17, lat: -22.91, r: 'SA', tz: ['America/Sao_Paulo'], l: ['pt'] },
  { id: 'london', cc: 'GB', city: 'London', country: 'United Kingdom', lon: -0.12, lat: 51.51, r: 'EU', tz: ['Europe/London'], l: ['en'] },
  { id: 'sydney', cc: 'AU', city: 'Sydney', country: 'Australia', lon: 151.21, lat: -33.87, r: 'OC', tz: ['Australia/Sydney'], l: ['en'] },
  { id: 'mumbai', cc: 'IN', city: 'Mumbai', country: 'India', lon: 72.88, lat: 19.08, r: 'AS', tz: ['Asia/Kolkata'], l: ['hi'] },
];

const LANG_DEST_POOLS = {
  ja: ['tokyo', 'osaka', 'sapporo', 'fukuoka'],
  es: ['madrid', 'mexico', 'buenosaires', 'bogota', 'lima', 'santiago', 'barcelona', 'costarica', 'quito', 'montevideo', 'cuba', 'panama', 'dominican', 'guatemala', 'lapaz', 'asuncion'],
  fr: ['paris', 'montreal', 'dakar', 'casablanca', 'brussels', 'abidjan', 'kinshasa', 'algiers', 'tunis', 'yaounde', 'antananarivo', 'luxembourg', 'haiti'],
  ar: ['cairo', 'casablanca', 'amman', 'riyadh', 'dubai', 'beirut', 'tunis', 'algiers', 'doha', 'muscat', 'kuwait', 'baghdad', 'khartoum', 'manama'],
};

const ALL_REGIONS = ['NA', 'SA', 'EU', 'AF', 'ME', 'AS', 'OC'];

export function greatCircleKm(a, b) {
  const lat1 = a.lat * DEG, lat2 = b.lat * DEG;
  const dLat = (b.lat - a.lat) * DEG;
  const dLon = (b.lon - a.lon) * DEG;
  const s = Math.sin(dLat * 0.5) ** 2 + Math.cos(lat1) * Math.cos(lat2) * Math.sin(dLon * 0.5) ** 2;
  return 12742 * Math.atan2(Math.sqrt(s), Math.sqrt(Math.max(0, 1 - s)));
}

function getVisitSeed() {
  const params = new URLSearchParams(location.search);
  if (params.get('snap') === '1') return 0;
  const ov = params.get('route');
  if (ov !== null && /^\d+$/.test(ov)) return Number(ov);
  try {
    const raw = localStorage.getItem('vipi_globe_route_seed');
    const next = raw === null ? 0 : (parseInt(raw, 10) || 0) + 1;
    localStorage.setItem('vipi_globe_route_seed', String(next));
    return next;
  } catch {
    return 0;
  }
}

export function detectOriginHub(hubs) {
  const list = hubs?.length ? hubs : FALLBACK_HUBS;
  const byId = new Map(list.map((h) => [h.id, h]));
  const params = new URLSearchParams(location.search);
  const forced = (params.get('origin') || '').trim().toLowerCase();
  if (forced) {
    const exactId = byId.get(forced);
    if (exactId) return exactId;
    const byCc = list.find((h) => h.cc.toLowerCase() === forced);
    if (byCc) return byCc;
    const byCity = list.find((h) => h.city.toLowerCase() === forced || h.country.toLowerCase() === forced);
    if (byCity) return byCity;
  }

  // 1. Privacy-first local IANA timezone match (zero IP / network calls)
  let tz = '';
  try { tz = Intl.DateTimeFormat().resolvedOptions().timeZone || ''; } catch { tz = ''; }
  if (tz) {
    const exactTz = list.find((h) => (h.tz || []).some((t) => t === tz));
    if (exactTz) return exactTz;
    const prefixTz = list.find((h) => (h.tz || []).some((t) => tz.startsWith(t) || t.startsWith(tz)));
    if (prefixTz) return prefixTz;
    const tzCity = tz.split('/').pop().replaceAll('_', ' ').toLowerCase();
    const cityMatch = list.find((h) => h.city.toLowerCase() === tzCity || h.id === tzCity.replace(/\s+/g, ''));
    if (cityMatch) return cityMatch;
  }

  // 2. Browser locale region subtag (e.g. pt-BR, de-AT, es-CO, sw-KE)
  const langs = [...(navigator.languages || []), navigator.language || ''].filter(Boolean);
  for (const tag of langs) {
    const parts = tag.split(/[-_]/);
    const region = parts.find((p, i) => i > 0 && /^[A-Za-z]{2}$/.test(p));
    if (region) {
      const ccMatch = list.find((h) => h.cc === region.toUpperCase());
      if (ccMatch) return ccMatch;
    }
  }

  // 3. Fallback: local UTC offset longitude -> nearest hub
  const approxLon = -((new Date().getTimezoneOffset() || 0) / 60) * 15;
  let best = byId.get('nyc') || list[0];
  let bestDist = Infinity;
  for (const h of list) {
    const dLon = Math.abs(((h.lon - approxLon + 540) % 360) - 180);
    const score = dLon + Math.abs(h.lat - 25) * 0.25;
    if (score < bestDist) { bestDist = score; best = h; }
  }
  return best;
}

export function createRoutePlanner(hubs = FALLBACK_HUBS) {
  const list = hubs?.length ? hubs : FALLBACK_HUBS;
  const byId = new Map(list.map((h) => [h.id, h]));
  const origin = detectOriginHub(list);
  const seed = getVisitSeed();
  const cafeHub = byId.get('madrid') || list[0];

  const byRegion = new Map();
  ALL_REGIONS.forEach((r) => byRegion.set(r, []));
  list.forEach((h) => {
    const arr = byRegion.get(h.r);
    if (arr) arr.push(h);
  });

  function pickDestForLang(langCode) {
    const poolIds = LANG_DEST_POOLS[langCode] || LANG_DEST_POOLS.ja;
    const pool = poolIds.map((id) => byId.get(id)).filter(Boolean);
    const far = pool.filter((h) => h.id !== origin.id && h.cc !== origin.cc && greatCircleKm(origin, h) > 1400);
    const diffCity = pool.filter((h) => h.id !== origin.id);
    const candidates = far.length ? far : (diffCity.length ? diffCity : pool);
    if (!candidates.length) return byId.get('tokyo') || list[0];
    // Deterministic first pick when snap=1 (seed=0), varied across all language cities on subsequent visits
    return candidates[seed % candidates.length];
  }

  function buildRoute(langCode) {
    const dest = pickDestForLang(langCode);
    // 5 primary group fan-out targets: visitor's origin + Madrid reunion café + 3 diverse continents!
    const chosenIds = new Set([dest.id]);
    const groupTargets = [];
    const addTarget = (h) => {
      if (!h || chosenIds.has(h.id)) return;
      chosenIds.add(h.id);
      groupTargets.push(h.id);
    };
    addTarget(cafeHub);
    addTarget(origin);

    const otherRegions = ALL_REGIONS.filter((r) => r !== dest.r);
    const origHash = origin.id.split('').reduce((acc, ch) => acc + ch.charCodeAt(0), 0);
    const startR = (seed + origHash) % otherRegions.length;
    for (let k = 0; k < otherRegions.length && groupTargets.length < 5; k += 1) {
      const reg = otherRegions[(startR + k) % otherRegions.length];
      const bucket = (byRegion.get(reg) || []).filter((h) => !chosenIds.has(h.id));
      if (!bucket.length) continue;
      const pick = bucket[(seed * 7 + origHash + k * 5) % bucket.length];
      addTarget(pick);
    }

    // 14 living cross-continent extra arcs rotating across ALL 178 countries so every country is represented!
    const extraLines = [];
    const n = list.length;
    const baseOff = (seed * 19) % n;
    for (let i = 0; i < 14; i += 1) {
      const a = list[(baseOff + i * 11) % n];
      const b = list[(baseOff + i * 11 + Math.floor(n * 0.37) + i * 5) % n];
      if (a && b && a.id !== b.id && greatCircleKm(a, b) > 1800) {
        extraLines.push([a.id, b.id]);
      }
    }

    return {
      originId: origin.id,
      origin,
      destId: dest.id,
      dest,
      cafeId: cafeHub.id,
      cafe: cafeHub,
      groupTargets,
      extraLines,
      totalCountries: new Set(list.map((h) => h.cc)).size,
      totalHubs: list.length,
    };
  }

  return { origin, list, byId, buildRoute };
}
