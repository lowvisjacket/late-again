// Entry point: builds the Leaflet map and connects the pieces.
// Leaflet is loaded by a plain <script> tag before this module, so `L` already exists.
/* global L */
import { initPanel, initTabs } from './sheet.js';
import { initRoutes } from './routes.js';
import { initVehicles } from './vehicles.js';
import { initStops } from './stops.js';
import { initLeaderboard } from './leaderboard.js';
import { initHeatmap } from './heatmap.js';
import { setAgency, currentAgency } from './util.js';

const FAR_ZOOM = 13; // below this, vehicle markers shrink to dots
const CITY_KEY = 'late-again:city'; // remembers the last city picked

const $ = (id) => document.getElementById(id);
const mapEl = $('map');

// ----- city -----
// The server writes one radio per agency into the page (see map.html), with where the map should go.

const cityInputs = [...$('city-switch').querySelectorAll('input[name="city"]')];
const agencyOf = (input) => ({
  id: input.value,
  name: input.dataset.name,
  operator: input.dataset.operator,
  tagline: input.dataset.tagline,
  center: [Number(input.dataset.lat), Number(input.dataset.lon)],
  zoom: Number(input.dataset.zoom),
});

let savedCity = null;
try { savedCity = localStorage.getItem(CITY_KEY); } catch { /* storage blocked: start on the default */ }
const startInput = cityInputs.find((input) => input.value === savedCity) ?? cityInputs[0];
startInput.checked = true;
setAgency(agencyOf(startInput));
showCityText();

/** Every place the page names the operator. */
function showCityText() {
  const { operator, tagline } = currentAgency();
  document.title = `late again: ${operator} live map`;
  mapEl.setAttribute('aria-label', `Live map of ${operator} vehicles`);
  $('brand-line').textContent = tagline;
  $('rank-credit').textContent = `Data from ${operator}. Unofficial, not affiliated with ${operator}.`;
}

// preferCanvas draws lines and stop circles on one <canvas> instead of thousands of SVG nodes.
// `tolerance` widens the clickable area around thin lines and small stops, for fingers and shaky mice.
const map = L.map(mapEl, {
  preferCanvas: true,
  renderer: L.canvas({ tolerance: 8 }),
  zoomControl: false,
}).setView(currentAgency().center, currentAgency().zoom);
L.control.zoom({ position: 'bottomright' }).addTo(map);
L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
  maxZoom: 19,
  attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors',
}).addTo(map);

// ----- marker animation housekeeping -----
// Markers glide between updates through a CSS transition (see map.css). During a zoom
// Leaflet repositions every marker at once, so the glide is switched off until it ends.
const syncFar = () => mapEl.classList.toggle('map--far', map.getZoom() < FAR_ZOOM);
map.on('zoomstart', () => mapEl.classList.remove('map--glide'));
map.on('zoomend', () => {
  syncFar();
  requestAnimationFrame(() => mapEl.classList.add('map--glide'));
});
syncFar();
mapEl.classList.add('map--glide');

// ----- panel, routes, vehicles, stops -----

const panel = initPanel({
  panel: $('panel'),
  head: $('panel-head'),
  body: $('panel-body'),
  fab: $('panel-toggle'),
  grabber: $('panel-grabber'),
  // the sheet peeks down to the search field, so it's never left half under Safari's toolbar
  peekAnchor: $('search-box'),
});

const vehicles = initVehicles({
  map,
  els: {
    dot: $('status-dot'),
    text: $('status-text'),
    age: $('status-age'),
    empty: $('empty'),
    emptyTitle: $('empty-title'),
    emptyHint: $('empty-hint'),
  },
  labelFor: (id) => routes.labelFor(id),
  onLive: (summary) => routes.setLive(summary),
  // Opening a vehicle's popup shows its whole route; closing it puts the map back as it was drawn.
  onOpen: (routeId, popup) => routes.showPreview(routeId, popup),
  onClose: () => routes.hidePreview(),
});

let markRanks = () => {}; // set once the rankings exist, below

const routes = initRoutes({
  map,
  els: {
    search: $('route-search'),
    list: $('route-list'),
    count: $('route-count'),
    clear: $('clear-routes'),
    message: $('route-message'),
    messageText: $('route-message-text'),
    retry: $('route-retry'),
    dialog: $('route-dialog'),
    dialogBody: $('route-dialog-body'),
    dialogClose: $('route-dialog-close'),
  },
  isPhone: () => panel.isPhone(),
  // Keep a route clear of the floating chrome when the map flies to it.
  getFitPadding: () => ({
    paddingTopLeft: [!panel.isPhone() && panel.isOpen() ? panel.width() + 32 : 24, 72],
    paddingBottomRight: [24, panel.coveredBottom() + 24],
  }),
  onSelectionChange: (selected) => {
    vehicles.setFilter(selected);
    markRanks(selected);
  },
});

const leaderboard = initLeaderboard({
  els: {
    period: $('rank-period'),
    days: $('rank-days'),
    cols: $('rank-cols'),
    sortOnTime: $('rank-sort-ontime'),
    sortDelay: $('rank-sort-delay'),
    list: $('rank-list'),
    message: $('rank-message'),
    messageText: $('rank-message-text'),
    retry: $('rank-retry'),
    thin: $('rank-thin'),
    thinSummary: $('rank-thin-summary'),
    thinText: $('rank-thin-text'),
  },
  labelFor: (id) => routes.labelFor(id),
  // Picking a ranked route shows it on the map; on a phone the sheet drops so the map is visible.
  // On a phone a half-open sheet has no room for a menu, so opening one lifts the sheet all the way.
  onMenuOpen: () => panel.expand(),
  onPick: (id) => {
    panel.lower();
    routes.show(id);
  },
});

initTabs($('panel-tabs'), (viewId) => {
  panel.lift();
  if (viewId === 'rank-view') leaderboard.show();
});

const heatmap = initHeatmap({
  map,
  els: {
    toggle: $('heat-toggle'),
    pop: $('heat'),
    key: $('heat-key'),
    keyText: $('heat-key-text'),
    legend: $('heat-legend'),
    note: $('heat-note'),
    noteText: $('heat-note-text'),
    retry: $('heat-retry'),
  },
});

initStops(map);
routes.load().then(() => vehicles.routesLoaded());

// Picking another city flies the map there and reloads everything for it.
// Stops need nothing: they follow the map view by themselves.
$('city-switch').addEventListener('change', (e) => {
  const next = agencyOf(e.target);
  if (next.id === currentAgency().id) return;
  setAgency(next);
  try { localStorage.setItem(CITY_KEY, next.id); } catch { /* private window: just not remembered */ }
  showCityText();

  // A long animated flight is a lot of motion; jump straight there for people who asked for less.
  if (matchMedia('(prefers-reduced-motion: reduce)').matches) map.setView(next.center, next.zoom);
  else map.flyTo(next.center, next.zoom, { duration: 1.2 });
  vehicles.reload();
  leaderboard.reset();
  heatmap.reload();
  routes.reload().then(() => {
    vehicles.routesLoaded();
    if (!$('rank-view').hidden) leaderboard.show(); // the rankings name routes, so they wait for the route list
  });
});

markRanks = (selected) => leaderboard.mark(selected);

// The phone layout shows the version at the end of the scrolling list (see .routes::after in map.css).
const versionLine = document.querySelector('.panel__version');
if (versionLine) document.documentElement.style.setProperty('--version', JSON.stringify(versionLine.textContent.trim()));
