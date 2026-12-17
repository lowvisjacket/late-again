// The route picker: list, search, checkboxes, and the lines drawn for checked routes.
/* global L */
import { el, getJson, routeColor, badgeText, routeName, byLabel, formatAge, formatSpeed, formatDelay, forAgency, shownId } from './util.js';

const LIST = new Intl.ListFormat('en', { type: 'conjunction' }); // "a, b and c"
const MAX_LISTED = 8; // vehicles listed in the route details
const LINE = 4; // route line thickness in pixels
const VEHICLE_POPUP_ROOM = 200; // the same, for the smaller vehicle popup
const PHONE_VEHICLE_POPUP_ROOM = 150; // the phone's compact vehicle popup (see the phone popup rules in map.css)
const POPUP_ROOM = 320; // pixels kept free above a framed route for the details popup

export function initRoutes({ map, els, isPhone, getFitPadding, onSelectionChange }) {
  const rows = new Map();     // route id -> { route, li, check, note, status, live }
  const selected = new Set(); // ids of checked routes
  let rankPick = null; // the route the rankings last ticked, swapped out by the next pick there
  const shapes = new Map();   // route id -> Promise of shapes (or null for "no shape data")
  const layers = new Map();   // route id -> the Leaflet layer currently on the map
  let detail = null;          // the open route details: { id, refresh, close }
  let preview = null;         // the route shown because one of its vehicles is open: { id, layer }
  let loadCount = 0;          // goes up with every load, so a slow answer for the previous city is ignored

  els.dialogClose.addEventListener('click', () => els.dialog.close());
  // A click on the dimmed area around the dialog lands on the <dialog> element itself.
  els.dialog.addEventListener('click', (e) => { if (e.target === els.dialog) els.dialog.close(); });
  els.dialog.addEventListener('close', () => {
    const id = detail?.id;
    detail = null;
    highlight(id, false); // back to a normal line
  });

  els.search.addEventListener('input', applySearch);
  els.retry.addEventListener('click', load);
  els.clear.addEventListener('click', () => {
    for (const id of [...selected]) {
      rows.get(id).check.checked = false;
      setSelected(id, false);
    }
  });

  async function load() {
    const mine = ++loadCount;
    showMessage('Loading routes…');
    try {
      const routes = await getJson(forAgency('/api/v1/routes'));
      if (mine !== loadCount) return;
      renderList(routes.sort(byLabel));
    } catch (err) {
      if (mine !== loadCount) return;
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
    group.on('click', () => {
      frameRoute(id);
      openDetail(id);
    });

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

  /**
   * Move and zoom the map so one whole route fits in the part that is not covered by
   * the panel. On desktop some extra room is kept above it, because the details popup
   * opens upwards from the top of the route (see popupAnchor).
   */
  function frameRoute(id, room = POPUP_ROOM) {
    const group = layers.get(id) ?? (preview?.id === id ? preview.layer : null);
    if (!group) return;
    const padding = getFitPadding();
    // On a phone route details open in a modal, so only a vehicle popup (which stays on the map) needs room.
    const phoneRoom = room === VEHICLE_POPUP_ROOM ? PHONE_VEHICLE_POPUP_ROOM : 0;
    const popupRoom = isPhone() ? phoneRoom : Math.min(room, map.getSize().y / 3);
    map.flyToBounds(group.getBounds(), {
      paddingTopLeft: [padding.paddingTopLeft[0], padding.paddingTopLeft[1] + popupRoom],
      paddingBottomRight: padding.paddingBottomRight,
      duration: 0.6,
    });
  }

  /** Thicken a route's line. The route whose details are open stays thick until they close. */
  function highlight(id, on) {
    const group = layers.get(id);
    if (!group) return;
    const thick = on || detail?.id === id || preview?.id === id;
    group.setStyle({ weight: thick ? LINE + 3 : LINE });
    if (thick) group.bringToFront();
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
   * Clicking a line frames the whole route (see frameRoute) and opens its details: a map popup where there is room, and a modal
   * dialog on phones, where a popup would be tiny and half hidden by the sheet.
   * <dialog>.showModal() gives us the focus trap, Escape to close and the dimmed backdrop.
   */
  function openDetail(id) {
    layers.get(id)?.closeTooltip();
    if (isPhone()) {
      const refresh = () => els.dialogBody.replaceChildren(buildDetail(id));
      refresh();
      els.dialog.setAttribute('aria-label', routeName(rows.get(id)?.route.label ?? id));
      els.dialog.showModal();
      detail = { id, refresh, close: () => els.dialog.close() };
    } else {
      const popup = L.popup({ maxWidth: 300, minWidth: 220, autoPan: false }) // no auto-pan: frameRoute is already moving the map
       .setLatLng(popupAnchor(id)).setContent(buildDetail(id)).openOn(map);
      const mine = { id, refresh: () => popup.setContent(buildDetail(id)), close: () => popup.remove() };
      popup.on('remove', () => {
        if (detail === mine) detail = null;
        highlight(id, false); // stays thick if newer details for the same route are open
      });
      detail = mine;
      // Safety net for small windows: once the map has settled, nudge it if the popup is still cut off.
      map.once('moveend', () => keepPopupClear(popup));
    }
    highlight(id, true); // keep the clicked line thick while its details are open
  }

  /**
   * Where the details popup points: the middle of the route's top edge. frameRoute leaves
   * free space exactly there, so the popup sits above the line instead of covering it.
   */
  function popupAnchor(id) {
    const bounds = layers.get(id).getBounds();
    return [bounds.getNorth(), bounds.getCenter().lng];
  }

  /**
   * A vehicle's popup was opened: show the line it is running on, thick, and fit the map
   * to it. If the route is not checked in the picker, the line is only borrowed: it is
   * drawn now and taken away again by hidePreview() when the popup closes.
   */
  async function showPreview(id, popup) {
    hidePreview();
    const mine = { id, layer: null };
    preview = mine;
    highlight(id, true);

    if (!layers.has(id)) {
      let data = null;
      try {
        data = await fetchShapes(id);
      } catch (err) {
        console.warn(`Could not load shapes for route ${id}`, err);
      }
      // While we waited, the popup may have closed or the user may have checked the route.
      if (preview !== mine || data === null) return;
      if (!layers.has(id)) {
        mine.layer = L.featureGroup().addTo(map);
        for (const shape of data) {
          L.polyline(shape.points, { color: routeColor(id), weight: LINE + 3, opacity: 0.95, interactive: false }).addTo(mine.layer);
        }
      }
    }

    frameRoute(id, VEHICLE_POPUP_ROOM);
    map.once('moveend', () => keepPopupClear(popup));
  }

  function hidePreview() {
    if (!preview) return;
    const { id, layer } = preview;
    preview = null;
    layer?.remove();
    highlight(id, false);
  }

  /** Slide the map just far enough that the popup is not hidden by the panel or cut off by an edge. */
  function keepPopupClear(popup) {
    const node = popup.getElement();
    if (!node || !map.hasLayer(popup)) return;
    const box = node.getBoundingClientRect();
    const view = map.getContainer().getBoundingClientRect();
    const padding = getFitPadding();
    const left = view.left + padding.paddingTopLeft[0];
    const top = view.top + padding.paddingTopLeft[1];
    const right = view.right - padding.paddingBottomRight[0];
    // Negative = the popup pokes out on the left/top, positive = on the right.
    const dx = box.left < left ? box.left - left : Math.max(0, box.right - right);
    const dy = Math.min(0, box.top - top);
    if (dx || dy) map.panBy([dx, dy]);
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
          el('span', '', formatDelay(v.delaySeconds)),
          el('span', '', formatSpeed(v.speed)),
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

  /** Another city was picked: untick everything, take its lines off the map and load that city's routes. */
  function reload() {
    detail?.close();
    hidePreview();
    for (const group of layers.values()) group.remove();
    layers.clear();
    selected.clear();
    onSelectionChange(selected);
    rows.clear();
    els.list.replaceChildren();
    els.search.value = '';
    updateMeta();
    return load();
  }

  return {
    load,
    reload,
    /**
     * Tick a route, draw its line and fly the map to it. Used by the rankings.
     * Picking another ranked route swaps it for the last one picked there, so the rankings show one
     * route at a time. Routes ticked by hand in the route list stay as they are.
     */
    async show(id) {
      const row = rows.get(id);
      if (!row) return;
      if (rankPick && rankPick !== id && selected.has(rankPick)) {
        rows.get(rankPick).check.checked = false;
        await setSelected(rankPick, false);
      }
      if (selected.has(id)) {
        if (rankPick !== id) rankPick = null; // already ticked by hand: leave it ticked next time
      } else {
        row.check.checked = true;
        await setSelected(id, true);
        rankPick = id;
      }
      if (layers.has(id)) frameRoute(id, 0);
    },
    showPreview,
    hidePreview,
    /** The label to show for a route id, falling back to the id itself. */
    labelFor(id) {
      return rows.get(id)?.route.label ?? shownId(id);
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
