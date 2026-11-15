// Entry point: builds the Leaflet map and connects the pieces.
// Leaflet is loaded by a plain <script> tag before this module, so `L` already exists.
/* global L */
import { initPanel } from './sheet.js';
import { initRoutes } from './routes.js';
import { initVehicles } from './vehicles.js';
import { initStops } from './stops.js';

const MINNEAPOLIS = [44.9778, -93.265];
const FAR_ZOOM = 13; // below this, vehicle markers shrink to dots

const $ = (id) => document.getElementById(id);
const mapEl = $('map');

// preferCanvas draws lines and stop circles on one <canvas> instead of thousands of SVG nodes.
// `tolerance` widens the clickable area around thin lines and small stops, for fingers and shaky mice.
const map = L.map(mapEl, {
  preferCanvas: true,
  renderer: L.canvas({ tolerance: 8 }),
  zoomControl: false,
}).setView(MINNEAPOLIS, 12);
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
    paddingTopLeft: [!panel.isPhone() && panel.isOpen() ? 392 : 24, 72],
    paddingBottomRight: [24, panel.coveredBottom() + 24],
  }),
  onSelectionChange: (selected) => vehicles.setFilter(selected),
});

initStops(map);
routes.load().then(() => vehicles.routesLoaded());
