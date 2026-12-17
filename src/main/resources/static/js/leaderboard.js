// The "On-time rankings" tab: every route ranked by how often it ran on time.
// The server sends finished sums (see /api/v1/routes/stats/leaderboard); this file only filters, sorts and draws.
import { initPick } from './pick.js';
import { el, getJson, routeColor, formatDelay, badgeText, routeName, forAgency } from './util.js';

const MIN_SAMPLES = 20;      // fewer checks than this is too little to rank a route fairly
const STALE_AFTER = 60_000;  // reload when the tab is opened and the numbers are older than a minute
const BEST = { onTime: 'desc', delay: 'asc' };  // the direction that puts the best route first
const FIRST = BEST; // the first click on a column puts its best route on top
const DAYS = { all: null, weekdays: false, weekends: true }; // matches the server's `weekend` field

export function initLeaderboard({ els, labelFor, onPick, onMenuOpen }) {
  let rows = [];        // everything the server sent
  let loadedAt = 0;
  let loading = null;   // the agency being loaded, or null
  const sort = { by: 'onTime', dir: 'desc' };

  const period = initPick(els.period, { onChange: render, onOpen: onMenuOpen });
  const days = initPick(els.days, { onChange: render, onOpen: onMenuOpen });
  els.retry.addEventListener('click', load);
  for (const [by, button] of [['onTime', els.sortOnTime], ['delay', els.sortDelay]]) {
    button.addEventListener('click', () => {
      // First click on a column puts its best first; a second click flips it.
      sort.dir = sort.by === by ? (sort.dir === 'asc' ? 'desc' : 'asc') : FIRST[by];
      sort.by = by;
      render();
    });
  }

  async function load() {
    const url = forAgency('/api/v1/routes/stats/leaderboard');
    if (loading === url) return;
    loading = url;
    if (rows.length === 0) showMessage('Loading rankings…');
    try {
      const answer = await getJson(url);
      if (loading !== url) return; // the city changed while this was loading
      rows = answer;
      loadedAt = Date.now();
      render();
    } catch (err) {
      if (loading !== url) return;
      console.warn('Could not load the rankings', err);
      // Old numbers are better than none: only replace the list when there is nothing to show.
      if (rows.length === 0) showMessage("Couldn't load the rankings. Check your connection and try again.", true);
    } finally {
      if (loading === url) loading = null;
    }
  }

  function render() {
    const wantedPeriod = period.value === 'all' ? null : period.value;
    const weekend = DAYS[days.value];
    // null is a real value here ("whole day" / "every day"), so compare exactly.
    const matching = rows
      .filter((r) => r.period === wantedPeriod && r.weekend === weekend)
      .map((r) => ({ ...r, share: r.onTime / r.samples }));

    const ranked = matching.filter((r) => r.samples >= MIN_SAMPLES);
    const thin = matching.filter((r) => r.samples < MIN_SAMPLES);

    // "Best" delay is the one closest to the schedule: running early is not better than running late.
    const off = (r) => Math.abs(r.medianSeconds);
    ranked.sort((a, b) => (sort.by === 'onTime'
      ? b.share - a.share || off(a) - off(b)
      : off(a) - off(b) || b.share - a.share));
    if (sort.dir !== BEST[sort.by]) ranked.reverse();

    // "Most consistent": the smallest spread of delays. Only worth saying when there is a field to compare.
    const steadiest = ranked.length >= 3
      ? ranked.reduce((best, r) => (r.spreadSeconds < best.spreadSeconds ? r : best))
      : null;

    els.sortOnTime.dataset.dir = sort.by === 'onTime' ? sort.dir : '';
    els.sortDelay.dataset.dir = sort.by === 'delay' ? sort.dir : '';
    els.sortOnTime.setAttribute('aria-pressed', String(sort.by === 'onTime'));
    els.sortDelay.setAttribute('aria-pressed', String(sort.by === 'delay'));

    els.list.replaceChildren(...ranked.map((r, i) => buildRow(r, i + 1, r === steadiest)));
    els.cols.hidden = ranked.length === 0;

    els.thin.hidden = thin.length === 0;
    els.thinSummary.textContent = `Not enough data yet (${thin.length} ${thin.length === 1 ? 'route' : 'routes'})`;
    els.thinText.textContent = `${thin.map((r) => labelFor(r.routeId)).join(', ')}. `
      + `A route needs ${MIN_SAMPLES} checks in this filter before it is ranked.`;

    if (ranked.length > 0) hideMessage();
    else if (rows.length === 0) showMessage('No rankings yet. They appear once vehicles have been tracked for a while.');
    else showMessage('Not enough data for this filter yet. Try "All day" and "Every day".');
  }

  function buildRow(r, place, isSteadiest) {
    const label = labelFor(r.routeId);
    const percent = Math.round(r.share * 100);
    const delay = formatDelay(r.medianSeconds);

    const li = el('li', 'rank');
    li.style.setProperty('--c', routeColor(r.routeId));
    li.style.setProperty('--fill', `${percent}%`);

    // A real <button>, so the row works with Tab, Enter and Space without extra code.
    const button = el('button', 'rank__row');
    button.type = 'button';
    button.setAttribute('aria-label',
      `Number ${place}: ${label}. On time ${percent}% of the time. Usually runs ${delay.toLowerCase()}. `
      + `${isSteadiest ? 'Most consistent. ' : ''}Show on the map.`);

    const name = el('span', 'rank__name');
    name.append(el('span', 'rank__label', routeName(label)));
    if (isSteadiest) name.append(el('span', 'rank__award', 'Most consistent'));

    button.append(
      el('span', 'rank__place', String(place)),
      el('span', 'badge', badgeText(label)),
      name,
      el('span', 'rank__share', `${percent}%`),
      el('span', 'rank__delay', delay),
    );
    button.dataset.route = r.routeId;
    button.setAttribute('aria-pressed', String(shown.has(String(r.routeId))));
    button.addEventListener('click', () => onPick(r.routeId));
    li.append(button);
    return li;
  }

  function showMessage(text, withRetry = false) {
    els.messageText.textContent = text;
    els.retry.hidden = !withRetry;
    els.message.hidden = false;
  }

  function hideMessage() {
    els.message.hidden = true;
  }

  let shown = new Set(); // routes on the map right now, so their rows can say so

  return {
    /** The map's route selection changed: mark the rows whose route is showing. */
    mark(selected) {
      shown = new Set([...selected].map(String));
      for (const b of els.list.querySelectorAll('[data-route]')) b.setAttribute('aria-pressed', String(shown.has(b.dataset.route)));
    },
    /** Another city was picked: forget the old numbers. They load again when the tab is next shown. */
    reset() {
      rows = [];
      loadedAt = 0;
      loading = null;
      els.list.replaceChildren();
      els.cols.hidden = true;
      els.thin.hidden = true;
    },
    /** Called every time the tab is opened. */
    show() {
      if (Date.now() - loadedAt > STALE_AFTER) load();
    },
  };
}
