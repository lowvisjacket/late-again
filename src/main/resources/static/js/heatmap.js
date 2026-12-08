// The "trouble spots" map layer: a heatmap of where vehicles got stuck or bunched up.
// The server sends [[lat, lon, weight], ...]; Leaflet.heat (loaded by a <script> tag) draws it.
/* global L */
import { forAgency, currentAgency } from './util.js';

const KINDS = {
  stall: { name: 'Stuck spots', gradient: { 0.25: '#ffd24a', 0.55: '#ff8a1f', 1: '#e5352b' } },
  bunch: { name: 'Bunching', gradient: { 0.25: '#5fd4e6', 0.55: '#3d7df5', 1: '#6d3bf5' } },
};
const PERIOD = { 1: 'last 24 hours', 7: 'last 7 days', 30: 'last 30 days' };

// The legend bar is the same colours the layer is drawn with.
const ramp = (gradient) => `linear-gradient(90deg, ${Object.values(gradient).join(', ')})`;

// Weights are raw seconds or counts with a long tail, and Leaflet.heat wants 0 to 1.
// Scaling against the 95th percentile stops one extreme cell washing out all the others.
function normalise(points) {
  const sorted = points.map((p) => p[2]).sort((a, b) => a - b);
  const top = sorted[Math.floor(sorted.length * 0.95)] || 1;
  return points.map(([lat, lon, weight]) => [lat, lon, Math.sqrt(Math.min(weight / top, 1))]);
}

export function initHeatmap({ map, els }) {
  const { toggle, pop, key, keyText, legend, note, noteText, retry } = els;
  const checked = (name) => pop.querySelector(`[name="${name}"]:checked`).value;
  let layer = null;
  let request = 0; // goes up with every choice, so a slow answer to an old choice is ignored

  function clear() {
    if (layer) layer.remove();
    layer = null;
    key.hidden = true;
    legend.hidden = true;
  }

  function say(text, canRetry = false) {
    note.hidden = !text;
    noteText.textContent = text;
    retry.hidden = !canRetry;
  }

  async function show() {
    const kind = checked('heat-kind');
    const days = Number(checked('heat-days'));
    const mine = ++request;
    const on = kind !== 'off';
    pop.querySelectorAll('[name="heat-days"]').forEach((radio) => { radio.disabled = !on; });
    toggle.dataset.on = String(on);
    if (!on) {
      clear();
      say('');
      return;
    }

    const { name, gradient } = KINDS[kind];
    say('Loading…');
    let points = null;
    try {
      const response = await fetch(forAgency(`/api/v1/heatmap?kind=${kind}&days=${days}`));
      if (response.ok) points = await response.json();
    } catch {
      // handled below: points stays null
    }
    if (mine !== request) return;

    clear();
    if (!Array.isArray(points)) {
      say('Could not load this layer.', true);
      return;
    }
    if (points.length === 0) {
      say(`Nothing recorded in the ${PERIOD[days]} yet. This fills in while the app runs.`);
      return;
    }
    layer = L.heatLayer(normalise(points), {
      radius: 14, blur: 18, max: 1, maxZoom: 12, minOpacity: 0.35, gradient,
    }).addTo(map);
    pop.style.setProperty('--ramp', ramp(gradient));
    key.style.setProperty('--ramp', ramp(gradient));
    keyText.textContent = `${name}, ${PERIOD[days]}`;
    key.hidden = false;
    legend.hidden = false;
    say(`Based on vehicle positions this app has recorded. Unofficial, not affiliated with ${currentAgency().operator}.`);
  }

  function setOpen(open) {
    pop.hidden = !open;
    toggle.setAttribute('aria-expanded', String(open));
    if (open) pop.querySelector('[name="heat-kind"]:checked').focus({ preventScroll: true });
  }

  toggle.addEventListener('click', () => setOpen(pop.hidden));
  pop.addEventListener('change', show);
  retry.addEventListener('click', show);
  pop.addEventListener('keydown', (e) => {
    if (e.key !== 'Escape') return;
    setOpen(false);
    toggle.focus();
  });
  // A click or tap anywhere else closes the popover.
  document.addEventListener('pointerdown', (e) => {
    if (!pop.hidden && !pop.contains(e.target) && !toggle.contains(e.target)) setOpen(false);
  });

  return {
    /** Another city was picked: redraw the layer that is on, for that city. */
    reload: show,
  };
}
