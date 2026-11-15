// A small dropdown that replaces the browser's own <select>: a button plus a glass menu.
// Built as a "listbox", the pattern screen readers and keyboards already know:
// Up/Down move, Enter or Space choose, Escape closes.
import { el } from './util.js';

const CHEVRON = '<svg class="pick__chevron" width="12" height="12" viewBox="0 0 12 12" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m2.5 4.5 3.5 3.5 3.5-3.5"/></svg>';
let count = 0; // gives every option a unique id

/**
 * Turns `<div class="pick" data-label="…">` holding `<span data-value data-hint>` choices into a dropdown.
 * `onChange(value)` runs when a different choice is made; `onOpen()` runs each time the menu opens.
 * Returns an object whose `value` is the current choice.
 */
export function initPick(root, { onChange, onOpen = () => {} }) {
  const choices = [...root.children].map((s) => ({ value: s.dataset.value, text: s.textContent.trim(), hint: s.dataset.hint }));
  const id = `pick-${count++}`;
  let chosen = 0; // index of the selected choice
  let active = 0; // index of the choice the keyboard or pointer is on

  const button = el('button', 'pick__button');
  button.type = 'button';
  button.setAttribute('aria-haspopup', 'listbox');
  button.setAttribute('aria-expanded', 'false');
  button.innerHTML = CHEVRON; // fixed markup from this file, never user text
  const value = el('span', 'pick__value');
  button.prepend(value);

  const menu = el('ul', 'pick__menu');
  menu.setAttribute('role', 'listbox');
  menu.setAttribute('aria-label', root.dataset.label);
  menu.tabIndex = -1; // focusable from code, so it can receive the arrow keys
  menu.hidden = true;

  const items = choices.map((choice, i) => {
    const li = el('li', 'pick__option', choice.text);
    li.id = `${id}-${i}`;
    li.setAttribute('role', 'option');
    if (choice.hint) li.append(el('small', '', choice.hint));
    li.addEventListener('click', () => choose(i));
    li.addEventListener('pointermove', () => setActive(i));
    menu.append(li);
    return li;
  });
  root.replaceChildren(button, menu);

  function paint() {
    value.textContent = choices[chosen].text;
    button.setAttribute('aria-label', `${root.dataset.label}: ${choices[chosen].text}`);
    items.forEach((li, i) => li.setAttribute('aria-selected', String(i === chosen)));
  }

  function setActive(i) {
    active = (i + items.length) % items.length; // wraps round at both ends
    items.forEach((li, n) => li.classList.toggle('is-active', n === active));
    menu.setAttribute('aria-activedescendant', items[active].id);
  }

  function open() {
    menu.hidden = false;
    button.setAttribute('aria-expanded', 'true');
    setActive(chosen);
    menu.focus({ preventScroll: true });
    onOpen();
  }

  function close(refocus = true) {
    if (menu.hidden) return;
    menu.hidden = true;
    button.setAttribute('aria-expanded', 'false');
    if (refocus) button.focus({ preventScroll: true });
  }

  function choose(i) {
    const changed = i !== chosen;
    chosen = i;
    paint();
    close();
    if (changed) onChange(choices[i].value);
  }

  button.addEventListener('click', () => (menu.hidden ? open() : close()));
  button.addEventListener('keydown', (e) => {
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      open();
    }
  });
  menu.addEventListener('keydown', (e) => {
    if (e.key === 'ArrowDown') setActive(active + 1);
    else if (e.key === 'ArrowUp') setActive(active - 1);
    else if (e.key === 'Home') setActive(0);
    else if (e.key === 'End') setActive(items.length - 1);
    else if (e.key === 'Enter' || e.key === ' ') choose(active);
    else if (e.key === 'Escape') close();
    else if (e.key === 'Tab') return close(false); // let Tab move on as usual
    else return;
    e.preventDefault();
  });
  // A click or tap anywhere else closes the menu.
  document.addEventListener('pointerdown', (e) => {
    if (!root.contains(e.target)) close(false);
  });

  paint();
  return {
    get value() { return choices[chosen].value; },
  };
}
