// Live vehicles: one Server-Sent Events stream, one marker per vehicle, plus the status pill.
/* global L */
import { el, routeColor, badgeText, markerText, routeName, formatAge, formatSpeed } from './util.js';

const STREAM_URL = '/api/v1/vehicles/stream';
const RETRY_MS = 5000;

export function initVehicles({ map, els, labelFor, onLive }) {
  const layer = L.layerGroup().addTo(map);
  const markers = new Map(); // vehicleId -> { marker, root, arrow, dot, data, angle }
  let snapshot = null;       // latest full list from the stream; null until the first event
  let filter = new Set();    // checked route ids; empty means "show everything"
  let state = 'connecting';
  let shownCount = 0;
  let openEntry = null;      // the vehicle whose popup is open, so its text can keep ticking

  map.on('popupopen', (e) => { openEntry = e.popup._source?.vehicleEntry ?? null; });
  map.on('popupclose', () => { openEntry = null; });

  connect();
  setInterval(tick, 1000);
  renderStatus();

  // ----- stream -----

  function connect() {
    const es = new EventSource(STREAM_URL);

    es.onopen = () => setState('live');

    es.addEventListener('vehicles', (event) => {
      try {
        snapshot = JSON.parse(event.data);
      } catch (err) {
        console.warn('Ignoring a vehicle update that was not valid JSON', err);
        return;
      }
      setState('live');
      beat();
      render();
    });

    es.onerror = () => {
      setState('reconnecting');
      // EventSource retries by itself after a dropped connection (readyState CONNECTING).
      // After an HTTP error it gives up for good (CLOSED), so then we start a fresh one.
      if (es.readyState === EventSource.CLOSED) {
        es.close();
        setTimeout(connect, RETRY_MS);
      }
    };
  }

  // ----- markers -----

  function render() {
    if (snapshot === null) return;

    const visible = snapshot.filter((v) =>
      v.latitude != null && v.longitude != null && (filter.size === 0 || filter.has(v.routeId)));

    // Reuse markers instead of rebuilding them all every 5 seconds. Moving an existing
    // element is cheap, keeps an open popup open, and lets CSS glide it to the new spot.
    const seen = new Set();
    for (const v of visible) {
      seen.add(v.vehicleId);
      const entry = markers.get(v.vehicleId);
      if (entry) update(entry, v);
      else markers.set(v.vehicleId, create(v));
    }
    for (const [id, entry] of markers) {
      if (!seen.has(id)) {
        layer.removeLayer(entry.marker);
        markers.delete(id);
      }
    }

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
    root.append(arrow, dot);

    const marker = L.marker([v.latitude, v.longitude], {
      icon: L.divIcon({ className: 'veh-icon', html: root, iconSize: [28, 28] }),
      keyboard: false, // hundreds of extra tab stops would bury the rest of the page
    }).addTo(layer);

    const entry = { marker, root, arrow, dot, data: v, angle: 0 };
    marker.vehicleEntry = entry;
    // A function, so the popup is only built when opened and always shows current data.
    marker.bindPopup(() => buildPopup(entry.data), { closeButton: true, offset: [0, -6] });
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
    );

    box.append(head, rows, el('p', 'pop__age', `updated ${formatAge(Date.now() / 1000 - v.time)}`));
    return box;
  }

  /** Per route: how many vehicles are live and which ways they are heading. */
  function summariseByRoute(list) {
    const summary = new Map();
    for (const v of list) {
      if (v.routeId == null) continue;
      if (!summary.has(v.routeId)) summary.set(v.routeId, { count: 0, directions: new Set() });
      const info = summary.get(v.routeId);
      info.count++;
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

  /** The age ticks every second, so it lives outside the aria-live text. */
  function renderAge() {
    const newest = snapshot?.reduce((max, v) => Math.max(max, v.time ?? 0), 0);
    els.age.textContent = newest ? `updated ${formatAge(Date.now() / 1000 - newest)}` : '';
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
