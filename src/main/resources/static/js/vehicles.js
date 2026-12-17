// Live vehicles: one Server-Sent Events stream, one marker per vehicle, plus the status pill.
/* global L */
import { el, routeColor, badgeText, markerText, routeName, formatAge, formatSpeed, formatDelay, delayTag, forAgency } from './util.js';

const PHONE = window.matchMedia('(max-width: 720px)');

const STREAM_URL = '/api/v1/vehicles/stream';
const RETRY_MS = 5000;
const LIST = new Intl.ListFormat('en', { type: 'conjunction' }); // "a, b and c"

export function initVehicles({ map, els, labelFor, onLive, onOpen, onClose }) {
  const layer = L.layerGroup().addTo(map);
  const markers = new Map(); // vehicleId -> { marker, root, arrow, dot, tag, data, angle }
  let snapshot = null;       // latest full list from the stream; null until the first event
  let receivedAt = null;     // Date.now() when that snapshot arrived, for the "checked …" age
  let filter = new Set();    // checked route ids; empty means "show everything"
  let state = 'connecting';
  let shownCount = 0;
  let openEntry = null;      // the vehicle whose popup is open, so its text can keep ticking
  let rover = null;          // the one vehicle that Tab lands on (see "keyboard" below)
  let source = null;         // the open EventSource; replaced when the city changes
  const entryOf = new WeakMap(); // marker element -> its entry, for keyboard events

  map.on('popupopen', (e) => {
    openEntry = e.popup._source?.vehicleEntry ?? null;
    // Tell the route layer, so it can show the line this vehicle is running on.
    if (openEntry && openEntry.data.routeId != null) onOpen(openEntry.data.routeId, e.popup);
  });
  map.on('popupclose', (e) => {
    if (e.popup._source?.vehicleEntry) onClose();
    openEntry = null;
  });

  connect();
  setInterval(tick, 1000);
  renderStatus();

  // ----- stream -----

  function connect() {
    const es = new EventSource(forAgency(STREAM_URL));
    source = es;
    // After a city switch the old stream is closed, but an event or retry may already be on its way.
    const stale = () => source !== es;

    es.onopen = () => { if (!stale()) setState('live'); };

    es.addEventListener('vehicles', (event) => {
      if (stale()) return;
      try {
        snapshot = JSON.parse(event.data);
        receivedAt = Date.now();
      } catch (err) {
        console.warn('Ignoring a vehicle update that was not valid JSON', err);
        return;
      }
      setState('live');
      beat();
      render();
    });

    es.onerror = () => {
      if (stale()) return;
      setState('reconnecting');
      // EventSource retries by itself after a dropped connection (readyState CONNECTING).
      // After an HTTP error it gives up for good (CLOSED), so then we start a fresh one.
      if (es.readyState === EventSource.CLOSED) {
        es.close();
        setTimeout(() => { if (!stale()) connect(); }, RETRY_MS);
      }
    };
  }

  /** Another city was picked: drop every marker and listen to that city's stream instead. */
  function reload() {
    source?.close();
    map.closePopup();
    layer.clearLayers();
    markers.clear();
    rover = null;
    openEntry = null;
    snapshot = null;
    receivedAt = null;
    shownCount = 0;
    filter = new Set();
    state = 'connecting';
    els.empty.hidden = true;
    renderStatus();
    connect();
  }

  // ----- markers -----

  function render() {
    if (snapshot === null) return;

    const visible = snapshot.filter((v) =>
      v.latitude != null && v.longitude != null && (filter.size === 0 || filter.has(v.routeId)));

    // Reuse markers instead of rebuilding them all every 5 seconds. Moving an existing
    // element is cheap, keeps an open popup open, and lets CSS glide it to the new spot.
    const seen = new Set();
    let hadFocus = false; // did keyboard focus sit on a vehicle that just disappeared?
    for (const v of visible) {
      seen.add(v.vehicleId);
      const entry = markers.get(v.vehicleId);
      if (entry) update(entry, v);
      else markers.set(v.vehicleId, create(v));
    }
    for (const [id, entry] of markers) {
      if (!seen.has(id)) {
        if (document.activeElement === entry.node) hadFocus = true;
        layer.removeLayer(entry.marker);
        markers.delete(id);
      }
    }
    ensureRover(hadFocus);

    shownCount = visible.length;
    onLive(summariseByRoute(snapshot));
    renderStatus();
    renderEmpty();
    openEntry?.marker.getPopup()?.update();
  }

  function create(v) {
    const root = el('div', 'veh');
    const arrow = el('span', 'veh__arrow');
    const dot = el('span', 'veh__dot');
    const tag = el('span', 'veh__tag');
    tag.setAttribute('aria-hidden', 'true'); // the delay is already in the marker's aria-label
    tag.hidden = true; // empty until paint() finds a delay worth showing
    root.append(arrow, dot, tag);

    const marker = L.marker([v.latitude, v.longitude], {
      icon: L.divIcon({ className: 'veh-icon', html: root, iconSize: [28, 28] }),
      keyboard: false, // Leaflet would make every marker a tab stop; we manage focus ourselves
    }).addTo(layer);

    const node = marker.getElement();
    node.setAttribute('role', 'button');
    node.setAttribute('aria-describedby', 'vehicle-keys-hint');
    node.tabIndex = -1; // focusable by script and click, but skipped by Tab

    const entry = { marker, node, root, arrow, dot, tag, data: v, angle: 0 };
    entryOf.set(node, entry);
    marker.vehicleEntry = entry;
    // A function, so the popup is only built when opened and always shows current data.
    marker.bindPopup(() => buildPopup(entry.data), {
      closeButton: true,
      offset: [0, -6],
      // pan so the popup clears the status capsule on top and the resting sheet below
      autoPanPaddingTopLeft: [16, 72],
      autoPanPaddingBottomRight: [16, PHONE.matches ? 220 : 16],
    });
    paint(entry, v, true);
    return entry;
  }

  function update(entry, v) {
    entry.marker.setLatLng([v.latitude, v.longitude]);
    paint(entry, v, v.routeId !== entry.data.routeId);
    entry.data = v;
  }

  function paint(entry, v, routeChanged) {
    if (routeChanged) {
      entry.root.style.setProperty('--c', routeColor(v.routeId));
      const text = v.routeId == null ? '' : markerText(labelFor(v.routeId));
      entry.dot.textContent = text;
      entry.root.classList.toggle('veh--tight', text.length === 3);
    }

    // Schedule tag: "+3", "−2", or nothing. Written only when it changes, so the
    // little pop animation in map.css plays for a real change and not every 5 seconds.
    const tagText = delayTag(v.delaySeconds);
    if (entry.tag.textContent !== tagText) {
      entry.tag.textContent = tagText;
      entry.tag.hidden = tagText === '';
    }

    entry.node.setAttribute('aria-label', describe(v));
    entry.root.classList.toggle('veh--no-bearing', v.bearing == null);
    if (v.bearing != null) {
      // Turn the short way round: going from 350° to 10° should be +20°, not -340°.
      const delta = ((v.bearing - entry.angle) % 360 + 540) % 360 - 180;
      entry.angle += delta;
      entry.arrow.style.setProperty('--bearing', `${entry.angle}deg`);
    }
  }

  function buildPopup(v) {
    const label = v.routeId == null ? null : labelFor(v.routeId);
    const box = el('div', 'pop');

    const head = el('div', 'pop__head');
    const badge = el('span', 'badge', label == null ? '?' : badgeText(label));
    badge.style.setProperty('--c', routeColor(v.routeId));
    head.append(badge, el('span', '', label == null ? 'No route assigned' : routeName(label)));

    const rows = el('dl', 'pop__rows');
    rows.append(
      el('dt', '', 'Direction'), el('dd', '', v.direction ?? '-'),
      el('dt', '', 'Speed'), el('dd', '', formatSpeed(v.speed)),
      el('dt', '', 'Schedule'), el('dd', '', formatDelay(v.delaySeconds)),
    );

    box.append(head, rows);
    if (v.routeId != null) box.append(el('p', 'pop__route', routeSummary(v.routeId)));
    // The vehicle's own GPS time. The agency feed is often 20-60s behind, so this is not our refresh time.
    box.append(el('p', 'pop__age', `position from ${formatAge(Date.now() / 1000 - v.time)}`));
    return box;
  }

  /** One line about the vehicle's whole route: "4 vehicles live on this route, running eastbound and westbound." */
  function routeSummary(routeId) {
    const info = summariseByRoute(snapshot ?? []).get(routeId);
    const count = info?.count ?? 0;
    let text = count === 1 ? 'The only vehicle live on this route' : `${count} vehicles live on this route`;
    if (info?.directions.size) text += `, running ${LIST.format([...info.directions].sort()).toLowerCase()}`;
    return `${text}.`;
  }

  /** What a screen reader says for a marker: "Route 5 vehicle, northbound, 19 mph, 3 min late". */
  function describe(v) {
    const name = v.routeId == null ? 'Vehicle with no route' : `${routeName(labelFor(v.routeId))} vehicle`;
    const heading = v.direction ? `, ${v.direction.toLowerCase()}` : '';
    const speed = v.speed == null ? 'speed unknown' : formatSpeed(v.speed);
    // "No estimate" is left out: it would be read aloud for most vehicles and says nothing.
    const delay = v.delaySeconds == null ? '' : `, ${formatDelay(v.delaySeconds).toLowerCase()}`;
    return `${name}${heading}, ${speed}${delay}`;
  }

  // ----- keyboard -----
  // Hundreds of markers must not become hundreds of tab stops. This is the "roving
  // tabindex" pattern: exactly one marker has tabindex 0, so Tab enters the vehicles
  // once, and the arrow keys then walk from vehicle to vehicle in that direction.

  const ARROWS = { ArrowUp: [0, -1], ArrowDown: [0, 1], ArrowLeft: [-1, 0], ArrowRight: [1, 0] };
  const markerPane = map.getPane('markerPane');

  markerPane.addEventListener('keydown', (e) => {
    const entry = entryOf.get(e.target);
    if (!entry) return;
    if (e.key === 'Enter' || e.key === ' ') entry.marker.openPopup();
    else if (e.key === 'Escape') entry.marker.closePopup();
    else if (ARROWS[e.key]) {
      const next = neighbour(entry, ...ARROWS[e.key]);
      if (next) setRover(next, true);
    } else return;
    e.preventDefault();  // no page scroll
    e.stopPropagation(); // and Leaflet does not also pan the map
  });

  // Focus arriving by Tab or by a click: make that vehicle the tab stop and bring it on screen.
  markerPane.addEventListener('focusin', (e) => {
    const entry = entryOf.get(e.target);
    if (!entry) return;
    if (entry !== rover) setRover(entry, false);
    if (!map.getBounds().contains(entry.marker.getLatLng())) map.panTo(entry.marker.getLatLng());
  });

  function setRover(entry, focus) {
    if (rover) rover.node.tabIndex = -1;
    rover = entry;
    entry.node.tabIndex = 0;
    // preventScroll: otherwise the browser scrolls the map's inner layers and breaks the layout
    if (focus) entry.node.focus({ preventScroll: true });
  }

  /** After each update, make sure a tab stop still exists (its vehicle may have gone). */
  function ensureRover(restoreFocus) {
    if (rover && markers.get(rover.data.vehicleId) === rover) return;
    rover = null;
    const centre = map.latLngToContainerPoint(map.getCenter());
    let best = null;
    let bestDistance = Infinity;
    for (const entry of markers.values()) {
      const distance = centre.distanceTo(map.latLngToContainerPoint(entry.marker.getLatLng()));
      if (distance < bestDistance) [best, bestDistance] = [entry, distance];
    }
    if (best) setRover(best, restoreFocus);
  }

  /** The closest vehicle on screen in the direction of the arrow key, or null. */
  function neighbour(from, dx, dy) {
    const origin = map.latLngToContainerPoint(from.marker.getLatLng());
    let best = null;
    let bestScore = Infinity;
    for (const entry of markers.values()) {
      if (entry === from) continue;
      const point = map.latLngToContainerPoint(entry.marker.getLatLng());
      const along = (point.x - origin.x) * dx + (point.y - origin.y) * dy;   // distance in the arrow's direction
      const across = Math.abs((point.x - origin.x) * dy - (point.y - origin.y) * dx); // sideways drift
      if (along <= 0 || across > along * 2) continue; // behind us, or too far off to the side
      const score = along + across * 2;
      if (score < bestScore) [best, bestScore] = [entry, score];
    }
    return best;
  }

  /** Per route: how many vehicles are live and which ways they are heading. */
  function summariseByRoute(list) {
    const summary = new Map();
    for (const v of list) {
      if (v.routeId == null) continue;
      if (!summary.has(v.routeId)) summary.set(v.routeId, { count: 0, directions: new Set(), vehicles: [] });
      const info = summary.get(v.routeId);
      info.count++;
      info.vehicles.push(v);
      if (v.direction) info.directions.add(v.direction);
    }
    return summary;
  }

  // ----- status pill and empty state -----

  function setState(next) {
    if (state === next) return;
    state = next;
    renderStatus();
  }

  function renderStatus() {
    const words = { connecting: 'Connecting…', live: 'Live', reconnecting: 'Reconnecting…' };
    els.dot.dataset.state = state;

    let text = words[state];
    if (snapshot !== null) text += `, ${shownCount} ${shownCount === 1 ? 'vehicle' : 'vehicles'}`;
    // Only write when the words change: this element is aria-live, and every write is read aloud.
    if (els.text.textContent !== text) els.text.textContent = text;
    renderAge();
  }

  /**
   * How long since we last heard from our server (each vehicle's popup shows its own position age).
   * The age ticks every second, so it lives outside the aria-live text.
   */
  function renderAge() {
    els.age.textContent = receivedAt ? `checked ${formatAge((Date.now() - receivedAt) / 1000)}` : '';
  }

  function renderEmpty() {
    const empty = shownCount === 0;
    els.empty.hidden = !empty;
    if (!empty) return;
    const filteredOut = snapshot.length > 0;
    els.emptyTitle.textContent = filteredOut
      ? 'No live vehicles on your routes right now'
      : 'No live vehicles right now';
    els.emptyHint.textContent = filteredOut
      ? 'Clear your routes to see everything that is moving.'
      : 'Buses and trains show up here as soon as they report in.';
  }

  /** Restart the one-shot ripple on the status dot. */
  function beat() {
    els.dot.classList.remove('is-beat');
    void els.dot.offsetWidth; // forces a reflow so the animation can run again
    els.dot.classList.add('is-beat');
  }

  function tick() {
    renderAge();
    openEntry?.marker.getPopup()?.update();
  }

  return {
    reload,
    /** Show only these routes. Filtering happens here in the browser; the stream is never reopened. */
    setFilter(routeIds) {
      filter = new Set(routeIds);
      render();
    },
    /**
     * The route list can finish loading after the first vehicles arrive. Once it is there,
     * repaint the marker labels and hand the picker its live counts again.
     */
    routesLoaded() {
      for (const entry of markers.values()) paint(entry, entry.data, true);
      if (snapshot !== null) onLive(summariseByRoute(snapshot));
    },
  };
}
