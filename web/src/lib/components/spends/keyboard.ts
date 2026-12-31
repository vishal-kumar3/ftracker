/** True when a shortcut should be ignored: the user is typing in a field, or holds a modifier. */
export function keyboardTarget(event: KeyboardEvent): boolean {
  if (event.metaKey || event.ctrlKey || event.altKey) {
    return true;
  }
  const target: EventTarget | null = event.target;
  if (!(target instanceof HTMLElement)) {
    return false;
  }
  return target.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(target.tagName);
}

/** Page shortcuts also stay quiet behind any modal panel or dialog, so they cannot act on a hidden row. */
export function shortcutBlocked(event: KeyboardEvent): boolean {
  return keyboardTarget(event) || document.querySelector('[aria-modal="true"]') !== null;
}
