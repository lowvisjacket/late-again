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
    const height = panel.offsetHeight;
    // Peek shows everything down to the bottom of the search box.
    const peekVisible = peekAnchor.offsetTop + peekAnchor.offsetHeight + 12;
    stops = {
      full: 0,
      half: Math.max(0, height - window.innerHeight * 0.5),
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

  window.addEventListener('resize', layout);
  PHONE.addEventListener('change', layout);
  layout();

  return {
    isPhone: () => PHONE.matches,
    isOpen: () => !panel.classList.contains('is-closed'),
    /** How much of the bottom of the screen the resting sheet covers. */
    coveredBottom: () => (PHONE.matches ? panel.offsetHeight - stops[at] : 0),
  };
}
