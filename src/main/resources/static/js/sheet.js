// The route panel's open/close behaviour.
// Desktop: a button slides the sidebar away. Phone: the panel is a bottom sheet you can
// drag or flick between three heights (peek, half, full).

const PHONE = window.matchMedia('(max-width: 720px)');
const REDUCED = window.matchMedia('(prefers-reduced-motion: reduce)');

export function initPanel({ panel, head, body, fab, grabber, peekAnchor }) {
  // ---------- desktop ----------

  fab.addEventListener('click', () => {
    const open = panel.classList.toggle('is-closed') === false;
    fab.setAttribute('aria-expanded', String(open));
    fab.querySelector('.visually-hidden').textContent = open ? 'Hide routes' : 'Show routes';
  });

  // ---------- phone: bottom sheet ----------
  // `y` is how many pixels the sheet is pushed down from fully open. 0 = full height.

  let stops = { full: 0, half: 0, peek: 0 };
  let at = 'peek';     // which stop the sheet is resting at (or heading to)
  let y = 0;
  let velocity = 0;    // px per second, positive = moving down
  let frame = 0;
  let drag = null;     // { startPointerY, startY, moved, history } while a finger is down
  let swallowClick = false;

  function measure() {
    // The sheet runs --under px past the bottom edge (to sit under the browser toolbar),
    // so only height - under of it can ever be on screen.
    const under = parseFloat(getComputedStyle(panel).paddingBottom) || 0;
    const height = panel.offsetHeight - under;
    // Peek shows everything down to the bottom of the anchor (the tabs).
    const peekVisible = peekAnchor.offsetTop + peekAnchor.offsetHeight + 12;
    stops = {
      full: 0,
      half: Math.max(0, height - window.innerHeight * 0.66), // the middle stop shows two thirds of the screen
      peek: Math.max(0, height - peekVisible),
    };
    document.documentElement.style.setProperty('--peek', `${peekVisible}px`);
  }

  function place(next) {
    y = next;
    panel.style.setProperty('--sheet-y', `${y}px`);
  }

  function settle(name) {
    at = name;
    panel.dataset.at = name; // lets the stylesheet react to where the sheet rests
    grabber.setAttribute('aria-expanded', String(name !== 'peek'));
    grabber.querySelector('.visually-hidden').textContent = name === 'peek' ? 'Show routes' : 'Hide routes';
    // Tells the list how much of the sheet is below the screen, so its last rows stay reachable.
    panel.style.setProperty('--sheet-rest', `${stops[name]}px`);
  }

  /**
   * Animate to a stop with a spring instead of a fixed-length CSS transition.
   * A spring starts from wherever the sheet is right now and at whatever speed the
   * finger left it, so there is no jump between dragging and animating, and a new
   * touch can interrupt it at any moment.
   */
  function springTo(name, bouncy = false) {
    settle(name);
    cancelAnimationFrame(frame);
    const target = stops[name];
    if (REDUCED.matches) return place(target);

    const response = 0.35;                 // seconds; lower is snappier
    const damping = bouncy ? 0.8 : 1;      // 1 = no overshoot; a flick earns a little bounce
    const stiffness = (2 * Math.PI / response) ** 2;
    const friction = 2 * damping * Math.sqrt(stiffness);
    let last = performance.now();

    const step = (now) => {
      const dt = Math.min(0.032, (now - last) / 1000);
      last = now;
      velocity += (-stiffness * (y - target) - friction * velocity) * dt;
      place(y + velocity * dt);
      if (Math.abs(y - target) < 0.5 && Math.abs(velocity) < 5) {
        velocity = 0;
        return place(target);
      }
      frame = requestAnimationFrame(step);
    };
    frame = requestAnimationFrame(step);
  }

  /** Past either end the sheet follows the finger less and less, instead of stopping dead. */
  function rubberBand(value) {
    const resist = (over) => (over * 300 * 0.55) / (300 + 0.55 * Math.abs(over));
    if (value < stops.full) return stops.full + resist(value - stops.full);
    if (value > stops.peek) return stops.peek + resist(value - stops.peek);
    return value;
  }

  /** Where a flick would coast to if it slowed down like a scroll does. */
  function project(pxPerSecond) {
    const decay = 0.998;
    return (pxPerSecond / 1000) * decay / (1 - decay);
  }

  function nearestStop(position) {
    return Object.keys(stops).reduce((best, name) =>
      Math.abs(stops[name] - position) < Math.abs(stops[best] - position) ? name : best);
  }

  head.addEventListener('pointerdown', (e) => {
    if (!PHONE.matches) return;
    cancelAnimationFrame(frame); // grab the sheet mid-animation, from where it is on screen
    drag = { id: e.pointerId, startPointerY: e.clientY, startY: y, moved: false, history: [] };
  });

  head.addEventListener('pointermove', (e) => {
    if (!drag || e.pointerId !== drag.id) return;
    const dy = e.clientY - drag.startPointerY;
    if (!drag.moved) {
      if (Math.abs(dy) < 8) return; // small wobble: still a tap, not a drag
      drag.moved = true;
      head.setPointerCapture(e.pointerId);
    }
    place(rubberBand(drag.startY + dy));
    drag.history.push({ y: e.clientY, t: e.timeStamp });
    if (drag.history.length > 6) drag.history.shift();
  });

  const endDrag = (e) => {
    if (!drag || e.pointerId !== drag.id) return;
    const { moved, history } = drag;
    drag = null;
    if (!moved) return springTo(at); // a tap; the grabber's click handler decides what happens

    swallowClick = true; // the click that follows a drag must not also toggle the sheet
    setTimeout(() => { swallowClick = false; }, 0);

    const first = history[0];
    const last = history[history.length - 1];
    const elapsed = last && first ? (last.t - first.t) / 1000 : 0;
    velocity = elapsed > 0 ? (last.y - first.y) / elapsed : 0;
    springTo(nearestStop(y + project(velocity)), Math.abs(velocity) > 300);
  };
  head.addEventListener('pointerup', endDrag);
  head.addEventListener('pointercancel', endDrag);

  grabber.addEventListener('click', () => {
    if (swallowClick) return;
    springTo(at === 'peek' ? 'half' : 'peek');
  });

  // ----- phone: the page itself never scrolls -----
  // The map and sheet run past the bottom of the layout viewport to sit under Safari's toolbar, which
  // makes the document taller than the screen. iOS Safari lets a touch scroll that overflow even with
  // overflow: hidden, dragging the whole UI up. Only the lists, menus and dialogs may scroll.
  const SCROLLERS = '.routes, .rank-scroll, .modal, .heat, .pick__menu, .leaflet-container';
  document.addEventListener('touchmove', (e) => {
    if (PHONE.matches && !e.target.closest(SCROLLERS)) e.preventDefault();
  }, { passive: false });
  // and if something else scrolls it anyway (focusing an input, say), put it straight back
  window.addEventListener('scroll', () => {
    if (PHONE.matches && window.scrollY !== 0) window.scrollTo(0, 0);
  });

  // Typing in the search box or tabbing into the list while only the peek shows: open up.
  body.addEventListener('focusin', () => {
    if (PHONE.matches && at === 'peek') springTo('half');
  });

  function layout() {
    cancelAnimationFrame(frame);
    velocity = 0;
    if (PHONE.matches) {
      measure();
      settle(at);
      place(stops[at]);
    } else {
      panel.style.removeProperty('--sheet-y');
      panel.style.removeProperty('--sheet-rest');
    }
  }

  // ----- desktop: drag the panel's right edge to make it wider or narrower -----
  // The width lives in the CSS variable --panel-w, so the stylesheet stays in charge of layout.
  // The phone layout ignores that variable, so nothing here needs switching off there.
  const WIDTH = { min: 360, max: 560, normal: 380, step: 16 };
  const WIDTH_KEY = 'late-again:panel-width';

  const resizer = document.createElement('div');
  resizer.className = 'panel__resize';
  resizer.tabIndex = 0;
  resizer.setAttribute('role', 'separator'); // a focusable separator is the standard "splitter" control
  resizer.setAttribute('aria-orientation', 'vertical');
  resizer.setAttribute('aria-label', 'Panel width');
  resizer.setAttribute('aria-valuemin', WIDTH.min);
  resizer.setAttribute('aria-valuemax', WIDTH.max);
  panel.append(resizer);

  function setWidth(wanted, save = true) {
    // Never wider than the limit, and never so wide that the map is squeezed off a small window.
    const most = Math.max(WIDTH.min, Math.min(WIDTH.max, window.innerWidth - 240));
    const width = Math.round(Math.min(most, Math.max(WIDTH.min, wanted)));
    document.documentElement.style.setProperty('--panel-w', `${width}px`);
    resizer.setAttribute('aria-valuenow', width);
    if (!save) return;
    try { localStorage.setItem(WIDTH_KEY, String(width)); } catch { /* private window: just not remembered */ }
  }

  let resize = null; // { startX, startWidth } while the edge is being dragged
  resizer.addEventListener('pointerdown', (e) => {
    resizer.setPointerCapture(e.pointerId); // keep getting moves when the pointer leaves the thin edge
    resize = { startX: e.clientX, startWidth: panel.offsetWidth };
    resizer.classList.add('is-dragging');
    e.preventDefault(); // no text selection while dragging
  });
  resizer.addEventListener('pointermove', (e) => {
    if (resize) setWidth(resize.startWidth + e.clientX - resize.startX, false); // follows the pointer 1:1
  });
  const endResize = () => {
    if (!resize) return;
    resize = null;
    resizer.classList.remove('is-dragging');
    setWidth(panel.offsetWidth); // remember where it was left
  };
  resizer.addEventListener('pointerup', endResize);
  resizer.addEventListener('pointercancel', endResize);
  resizer.addEventListener('dblclick', () => setWidth(WIDTH.normal));
  resizer.addEventListener('keydown', (e) => {
    if (e.key === 'ArrowRight') setWidth(panel.offsetWidth + WIDTH.step);
    else if (e.key === 'ArrowLeft') setWidth(panel.offsetWidth - WIDTH.step);
    else if (e.key === 'Home') setWidth(WIDTH.min);
    else if (e.key === 'End') setWidth(WIDTH.max);
    else return;
    e.preventDefault();
  });

  let savedWidth = NaN;
  try { savedWidth = Number(localStorage.getItem(WIDTH_KEY)); } catch { /* storage blocked */ }
  setWidth(savedWidth >= WIDTH.min ? savedWidth : WIDTH.normal, false);
  // A window made smaller may no longer have room for the chosen width.
  window.addEventListener('resize', () => { if (!PHONE.matches) setWidth(panel.offsetWidth, false); });

  window.addEventListener('resize', layout);
  PHONE.addEventListener('change', layout);
  layout();

  return {
    /** On a phone: lift a peeking sheet so its content can be read. */
    lift: () => { if (PHONE.matches && at === 'peek') springTo('half'); },
    /** On a phone: open the sheet to its full height. */
    expand: () => { if (PHONE.matches && at !== 'full') springTo('full'); },
    /** On a phone: drop the sheet out of the way so the map can be seen. */
    lower: () => { if (PHONE.matches && at !== 'peek') springTo('peek'); },
    /** The panel's current width in pixels (desktop). */
    width: () => panel.offsetWidth,
    isPhone: () => PHONE.matches,
    isOpen: () => !panel.classList.contains('is-closed'),
    /** How much of the bottom of the screen the resting sheet covers. */
    coveredBottom: () => (PHONE.matches ? panel.offsetHeight - stops[at] : 0),
  };
}

/**
 * Tabs that swap the panel's views. `tabs` is the role="tablist" element; every tab button
 * names its view in aria-controls. Left/Right arrows move between tabs, as screen reader users expect.
 * Returns nothing; `onShow(viewId)` is called whenever a view becomes visible.
 */
export function initTabs(tabs, onShow) {
  const buttons = [...tabs.querySelectorAll('[role="tab"]')];

  function select(button, focus = false) {
    for (const b of buttons) {
      const on = b === button;
      b.setAttribute('aria-selected', String(on));
      b.tabIndex = on ? 0 : -1; // only the current tab is a Tab stop
      document.getElementById(b.getAttribute('aria-controls')).hidden = !on;
    }
    tabs.dataset.tab = button.id.replace('tab-', ''); // CSS slides the thumb from this
    if (focus) button.focus();
    onShow(button.getAttribute('aria-controls'));
  }

  buttons.forEach((button, i) => {
    button.addEventListener('click', () => select(button));
    button.addEventListener('keydown', (e) => {
      if (e.key !== 'ArrowRight' && e.key !== 'ArrowLeft') return;
      e.preventDefault();
      const step = e.key === 'ArrowRight' ? 1 : -1;
      select(buttons[(i + step + buttons.length) % buttons.length], true);
    });
  });
}
