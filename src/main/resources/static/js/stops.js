// Stops: only drawn when zoomed in, and only for the part of the map on screen.
/* global L */
import { el, debounce, getJson, shownId } from './util.js';

const MIN_ZOOM = 15; // below this there are far too many stops to be useful
const STYLE = { radius: 5, color: '#15172a', weight: 1.5, fillColor: '#ffffff', fillOpacity: 1 };

export function initStops(map) {
  const layer = L.layerGroup().addTo(map);
  let controller = null;

  // moveend fires many times during a drag or pinch; wait until the map has settled.
  const refresh = debounce(load, 300);
  map.on('moveend zoomend', refresh);
  refresh();

  async function load() {
    // A newer view makes the older answer useless, so cancel it instead of letting it race.
    controller?.abort();
    controller = null;

    if (map.getZoom() < MIN_ZOOM) {
      layer.clearLayers();
      return;
    }

    const mine = new AbortController();
    controller = mine;
    const bounds = map.getBounds();
    const query = new URLSearchParams({
      minLat: bounds.getSouth(),
      minLon: bounds.getWest(),
      maxLat: bounds.getNorth(),
      maxLon: bounds.getEast(),
    });

    try {
      const stops = await getJson(`/api/v1/stops?${query}`, { signal: mine.signal });
      if (controller !== mine) return;
      layer.clearLayers();
      for (const stop of stops) {
        if (stop.latitude == null || stop.longitude == null) continue;
        // The tooltip gets an element, not a string: Leaflet would treat a string as HTML.
        L.circleMarker([stop.latitude, stop.longitude], STYLE)
          .bindTooltip(() => el('span', '', stop.name ?? `Stop ${shownId(stop.id)}`), { direction: 'top', offset: [0, -6] })
          .addTo(layer);
      }
    } catch (err) {
      if (err.name !== 'AbortError') console.warn('Could not load stops', err);
    }
  }
}
