// The route picker: list, search, checkboxes, and the lines drawn for checked routes.
/* global L */
import { el, getJson, routeColor, badgeText, routeName, byLabel, formatAge, formatSpeed } from './util.js';

const LIST = new Intl.ListFormat('en', { type: 'conjunction' }); // "a, b and c"
const MAX_LISTED = 8; // vehicles listed in the route details
const LINE = 4; // route line thickness in pixels

export function initRoutes({ map, els, isPhone, getFitPadding, onSelectionChange }) {
  const rows = new Map();     // route id -> { route, li, check, note, status, live }
  const selected = new Set(); // ids of checked routes
  const shapes = new Map();   // route id -> Promise of shapes (or null for "no shape data")
  const layers = new Map();   // route id -> the Leaflet layer currently on the map
  let detail = null;          // the open route details: { id, refresh, close }

  els.dialogClose.addEventListener('click', () => els.dialog.close());
  // A click on the dimmed area around the dialog lands on the <dialog> element itself.
  els.dialog.addEventListener('click', (e) => { if (e.target === els.dialog) els.dialog.close(); });
  els.dialog.addEventListener('close', () => { detail = null; });

  els.search.addEventListener('input', applySearch);
  els.retry.addEventListener('click', load);
  els.clear.addEventListener('click', () => {
    for (const id of [...selected]) {
      rows.get(id).check.checked = false;
      setSelected(id, false);
    }
  });

  async function load() {
    showMessage('Loading routes…');
    try {
      const routes = await getJson('/api/v1/routes');
      renderList(routes.sort(byLabel));
    } catch (err) {
      console.warn('Could not load routes', err);
      showMessage("Couldn't load routes. Check your connection and try again.", true);
    }
  }

  function renderList(routes) {
    rows.clear();
    const fragment = document.createDocumentFragment();

    routes.forEach((route, i) => {
      const li = el('li', 'route');
      li.style.setProperty('--c', routeColor(route.id));

      // A real checkbox plus a real <label> keeps this usable by keyboard and screen readers.
      // Route ids can contain odd characters, so the element id uses the index instead.
      const check = el('input', 'route__check');
      check.type = 'checkbox';
      check.id = `route-check-${i}`;
      check.addEventListener('change', () => setSelected(route.id, check.checked));

      const label = el('label', 'route__label');
      label.htmlFor = check.id;
      const note = el('span', 'route__note');
      const tick = el('span', 'route__tick');
      tick.setAttribute('aria-hidden', 'true');
      label.append(el('span', 'badge', badgeText(route.label)), el('span', 'route__name', routeName(route.label)), note, tick);

      li.append(check, label);
      // Pointing at a row thickens its line on the map, so you can tell which one it is.
      li.addEventListener('mouseenter', () => highlight(route.id, true));
      li.addEventListener('mouseleave', () => highlight(route.id, false));
      fragment.append(li);
      rows.set(route.id, { route, li, check, note, status: '', live: 0, directions: [], vehicles: [] });
    });

    els.list.replaceChildren(fragment);
    if (routes.length === 0) showMessage('No routes yet. The schedule data has not been loaded.');
    else applySearch();
  }

  function applySearch() {
    if (rows.size === 0) return;
    const query = els.search.value.trim().toLowerCase();
    let matches = 0;
    for (const row of rows.values()) {
      const hit = routeName(row.route.label).toLowerCase().includes(query);
      row.li.hidden = !hit;
      if (hit) matches++;
    }
    if (matches === 0) showMessage(`No route matches "${els.search.value.trim()}".`);
    else hideMessage();
    updateMeta();
  }

  async function setSelected(id, on) {
    const row = rows.get(id);
    if (on) selected.add(id);
    else selected.delete(id);
    updateMeta();
    onSelectionChange(selected);

    if (!on) {
      if (detail?.id === id) detail.close();
      layers.get(id)?.remove();
      layers.delete(id);
      setStatus(row, '');
      return;
    }

    setStatus(row, 'loading…');
    try {
      const data = await fetchShapes(id);
      // The user may have unchecked the route while the request was in the air.
      if (!selected.has(id) || layers.has(id)) return;
      if (data === null) return setStatus(row, 'no shape data');
      setStatus(row, '');
      draw(id, data);
    } catch (err) {
      console.warn(`Could not load shapes for route ${id}`, err);
      row.check.checked = false;
      setSelected(id, false);
      setStatus(row, "couldn't load, try again");
    }
  }

  /**
   * Shapes are thousands of points and never change while the page is open, so each
   * route is fetched once and the promise is kept. Re-checking a route is then instant.
   */
  function fetchShapes(id) {
    if (!shapes.has(id)) {
      const request = getJson(`/api/v1/routes/${encodeURIComponent(id)}/shapes`)
        .then((list) => {
          const drawable = list.filter((shape) => shape.points && shape.points.length > 1);
          return drawable.length ? drawable : null;
        })
        .catch((err) => {
          if (err.status === 404) return null; // the API's way of saying "no shapes"
          shapes.delete(id);                   // a real failure: forget it so a retry can work
          throw err;
        });
      shapes.set(id, request);
    }
    return shapes.get(id);
  }

  function draw(id, data) {
    const color = routeColor(id);
    const group = L.featureGroup();
    for (const shape of data) {
      L.polyline(shape.points, { color, weight: LINE, opacity: 0.95 }).addTo(group);
    }

    // Hovering (or tapping) a line shows what it is. `sticky` makes the card follow the pointer.
    group.bindTooltip(() => buildRouteCard(id), { sticky: true, direction: 'top', offset: [0, -10], className: 'route-tip' });
    group.on('mouseover', () => highlight(id, true));
    group.on('mouseout', () => highlight(id, false));
    group.on('click', (e) => openDetail(id, e.latlng));

    group.addTo(map);
    layers.set(id, group);
    showWholeRoute(group.getBounds());
  }

  /** If part of the new route is off screen, zoom out just enough to show every checked route. */
  function showWholeRoute(bounds) {
    const padding = getFitPadding();
    const size = map.getSize();
    // The part of the map that is not hidden behind the panel or the status pill.
    const clearView = L.latLngBounds(
      map.containerPointToLatLng(padding.paddingTopLeft),
      map.containerPointToLatLng([size.x - padding.paddingBottomRight[0], size.y - padding.paddingBottomRight[1]]),
    );
    if (clearView.contains(bounds)) return;

    const all = L.latLngBounds(clearView.getSouthWest(), clearView.getNorthEast());
    for (const group of layers.values()) all.extend(group.getBounds());
    // maxZoom = current zoom: this may zoom out or slide, but never zooms in on the user.
    map.flyToBounds(all, { ...padding, maxZoom: map.getZoom(), duration: 0.6 });
  }

  function highlight(id, on) {
    const group = layers.get(id);
    if (!group) return;
    group.setStyle({ weight: on ? LINE + 3 : LINE });
    if (on) group.bringToFront();
  }

  /** Badge + name, the heading used by the hover card and the details view. */
  function routeHead(id, className) {
    const label = rows.get(id)?.route.label ?? id;
    const head = el('div', className);
    const badge = el('span', 'badge', badgeText(label));
    badge.style.setProperty('--c', routeColor(id));
    head.append(badge, el('span', '', routeName(label)));
    return head;
  }

  function liveText(row) {
    const live = row?.live ?? 0;
    return live === 0 ? 'No live vehicles right now' : `${live} ${live === 1 ? 'vehicle' : 'vehicles'} live now`;
  }

  /** The little card shown when a route line is hovered. Built with textContent only. */
  function buildRouteCard(id) {
    const row = rows.get(id);
    const card = el('div', 'tip');
    card.append(routeHead(id, 'tip__head'), el('div', 'tip__line', liveText(row)));
    if (row?.directions.length) card.append(el('div', 'tip__line', `Running ${LIST.format(row.directions).toLowerCase()}`));
    return card;
  }

  /**
   * Clicking a line opens its details: a map popup where there is room, and a modal
   * dialog on phones, where a popup would be tiny and half hidden by the sheet.
   * <dialog>.showModal() gives us the focus trap, Escape to close and the dimmed backdrop.
   */
  function openDetail(id, latlng) {
    layers.get(id)?.closeTooltip();
    if (isPhone()) {
      const refresh = () => els.dialogBody.replaceChildren(buildDetail(id));
      refresh();
      els.dialog.setAttribute('aria-label', routeName(rows.get(id)?.route.label ?? id));
      els.dialog.showModal();
      detail = { id, refresh, close: () => els.dialog.close() };
    } else {
      const popup = L.popup({ maxWidth: 300, minWidth: 220 }).setLatLng(latlng).setContent(buildDetail(id)).openOn(map);
      const mine = { id, refresh: () => popup.setContent(buildDetail(id)), close: () => popup.remove() };
      popup.on('remove', () => { if (detail === mine) detail = null; });
      detail = mine;
    }
  }

  function buildDetail(id) {
    const row = rows.get(id);
    const box = el('div', 'detail');
    let summary = liveText(row);
    if (row?.directions.length) summary += `, running ${LIST.format(row.directions).toLowerCase()}`;
    box.append(routeHead(id, 'pop__head'), el('p', 'detail__sum', `${summary}.`));

    const vehicles = row?.vehicles ?? [];
    if (vehicles.length) {
      const list = el('ul', 'detail__list');
      for (const v of vehicles.slice(0, MAX_LISTED)) {
        const item = el('li');
        item.append(
          el('span', '', v.direction ?? 'Direction unknown'),
          el('span', '', formatSpeed(v.speed)),
          el('span', '', formatAge(Date.now() / 1000 - v.time)),
        );
        list.append(item);
      }
      box.append(list);
      if (vehicles.length > MAX_LISTED) box.append(el('p', 'detail__sum', `and ${vehicles.length - MAX_LISTED} more`));
    }
    return box;
  }

  function setStatus(row, text) {
    row.status = text;
    renderNote(row);
  }

  function renderNote(row) {
    row.note.textContent = row.status || (row.live ? `${row.live} live` : '');
  }

  function updateMeta() {
    const shown = [...rows.values()].filter((row) => !row.li.hidden).length;
    els.count.textContent = selected.size
      ? `${selected.size} selected`
      : `${shown} ${shown === 1 ? 'route' : 'routes'}`;
    els.clear.hidden = selected.size === 0;
  }

  function showMessage(text, withRetry = false) {
    els.messageText.textContent = text;
    els.retry.hidden = !withRetry;
    els.message.hidden = false;
    els.list.hidden = withRetry;
  }

  function hideMessage() {
    els.message.hidden = true;
    els.list.hidden = false;
  }

  return {
    load,
    /** The label to show for a route id, falling back to the id itself. */
    labelFor(id) {
      return rows.get(id)?.route.label ?? id;
    },
    /** Called by the vehicle layer with Map<routeId, { count, directions }> after every update. */
    setLive(summary) {
      for (const [id, row] of rows) {
        const info = summary.get(id);
        row.directions = info ? [...info.directions].sort() : [];
        row.vehicles = info?.vehicles ?? [];
        const live = info?.count ?? 0;
        if (live !== row.live) {
          row.live = live;
          renderNote(row);
        }
      }
      detail?.refresh(); // keep open route details current
    },
  };
}
