// Small helpers shared by the other modules.

/** Create an element. Text always goes through textContent, so API strings can never inject HTML. */
export function el(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text != null) node.textContent = text;
  return node;
}

/** Wait until calls stop for `ms` milliseconds, then run `fn` once. */
export function debounce(fn, ms) {
  let timer;
  return (...args) => {
    clearTimeout(timer);
    timer = setTimeout(() => fn(...args), ms);
  };
}

// ----- which agency (city) the map shows -----
// map.js sets it from the city switch. Every request for agency data goes through forAgency().

let agency = null; // { id, name, operator, tagline, latitude, longitude, zoom }

export function setAgency(next) {
  agency = next;
}

export function currentAgency() {
  return agency;
}

/** The URL with `agency=` added for the agency on screen, so the server answers for that city only. */
export function forAgency(url) {
  if (!agency) return url;
  return `${url}${url.includes('?') ? '&' : '?'}agency=${encodeURIComponent(agency.id)}`;
}

/** An id as people should see it: without the agency prefix the server adds ("rpt:120" -> "120"). */
export function shownId(id) {
  const prefix = agency ? `${agency.id}:` : null;
  const text = String(id);
  return prefix && text.startsWith(prefix) ? text.slice(prefix.length) : text;
}

/** fetch() + JSON, throwing an Error that carries the HTTP status so callers can tell a 404 apart. */
export async function getJson(url, options) {
  const res = await fetch(url, options);
  if (!res.ok) {
    const err = new Error(`${url} answered ${res.status}`);
    err.status = res.status;
    throw err;
  }
  return res.json();
}

const NEUTRAL = '#7b8091';
const colorCache = new Map();

/**
 * A stable colour for a route. The API has no colours, so we hash the id into a hue.
 * The same id always hashes to the same hue, which is why the line, the buses and
 * the picker badge agree without storing anything.
 */
export function routeColor(id) {
  if (id == null) return NEUTRAL;
  if (colorCache.has(id)) return colorCache.get(id);

  // FNV-1a string hash: tiny, and neighbours like "5" and "6" land far apart on the wheel.
  let hash = 2166136261;
  for (const ch of String(id)) {
    hash ^= ch.codePointAt(0);
    hash = Math.imul(hash, 16777619);
  }
  const hue = (hash >>> 0) % 360;

  // Yellows and greens look much brighter than blues at the same HSL lightness.
  // Darken until white text on the colour passes WCAG AA (4.5:1).
  let light = 50;
  while (light > 20 && contrastWithWhite(hue, 70, light) < 4.5) light -= 2;

  const color = `hsl(${hue}, 70%, ${light}%)`;
  colorCache.set(id, color);
  return color;
}

function contrastWithWhite(h, s, l) {
  s /= 100;
  l /= 100;
  const a = s * Math.min(l, 1 - l);
  const channel = (n) => {
    const k = (n + h / 30) % 12;
    const c = l - a * Math.max(-1, Math.min(k - 3, 9 - k, 1));
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4; // sRGB to linear light
  };
  const luminance = 0.2126 * channel(0) + 0.7152 * channel(8) + 0.0722 * channel(4);
  return 1.05 / (luminance + 0.05);
}

/** "12s ago", "4m ago", "2h ago". */
export function formatAge(seconds) {
  const s = Math.max(0, Math.round(seconds));
  if (s < 90) return `${s}s ago`;
  if (s < 5400) return `${Math.round(s / 60)}m ago`;
  return `${Math.round(s / 3600)}h ago`;
}

/** Metres per second to a "19 mph" label, or "-" when the bus did not report a speed. */
export function formatSpeed(metresPerSecond) {
  return metresPerSecond == null ? '-' : `${Math.round(metresPerSecond * 2.237)} mph`;
}

/**
 * `delaySeconds` from the server: positive = late, negative = early, 0 = on time,
 * and null (or missing) = the agency gave no estimate. Null is "unknown", never "on time",
 * so this is checked first and explicitly: `!seconds` would also catch a real 0.
 */
function hasDelay(seconds) {
  return seconds != null && Number.isFinite(seconds);
}

/** Words for the popup: "No estimate", "On time", "3 min late", "2 min early", "1 hr+ late". */
export function formatDelay(seconds) {
  if (!hasDelay(seconds)) return 'No estimate';
  if (Math.abs(seconds) < 60) return 'On time';
  const minutes = Math.round(Math.abs(seconds) / 60);
  const amount = minutes >= 60 ? '1 hr+' : `${minutes} min`;
  return `${amount} ${seconds > 0 ? 'late' : 'early'}`;
}

/**
 * The tiny tag on a marker: "+3" late, "−2" early, "+1h" for an hour or more.
 * Empty when there is no estimate or the vehicle is on time, so the map stays calm
 * and a tag always means "off schedule". The sign carries the meaning, not a colour.
 */
export function delayTag(seconds) {
  if (!hasDelay(seconds) || Math.abs(seconds) < 60) return '';
  const minutes = Math.round(Math.abs(seconds) / 60);
  return `${seconds > 0 ? '+' : '−'}${minutes >= 60 ? '1h' : minutes}`;
}

/**
 * Text for the coloured badge. The words every label shares are dropped so the part
 * that tells routes apart is left: "Route 10" -> "10", "METRO Blue Line" -> "Blue".
 * Anything still too long becomes initials: "Airport Shuttle" -> "AS".
 */
export function badgeText(label) {
  const core = label.replace(/^route\s+/i, '').replace(/^metro\s+/i, '').replace(/\s+line$/i, '').trim() || label;
  if (core.length <= 6) return core;
  return core.split(/\s+/).map((word) => word[0]).join('').slice(0, 3).toUpperCase();
}

/** The same idea squeezed into a vehicle marker, which only has room for three characters. */
export function markerText(label) {
  const text = badgeText(label);
  return text.length <= 3 ? text : text[0];
}

/** A bare number like "5" becomes "Route 5"; full names such as "METRO Blue Line" stay as they are. */
export function routeName(label) {
  return /\s/.test(label) || label.length > 4 ? label : `Route ${label}`;
}

// Sorts "Route 2" before "Route 10" (plain text sorting would put "10" first).
const naturalOrder = new Intl.Collator('en', { numeric: true, sensitivity: 'base' });
export function byLabel(a, b) {
  return naturalOrder.compare(a.label, b.label);
}
