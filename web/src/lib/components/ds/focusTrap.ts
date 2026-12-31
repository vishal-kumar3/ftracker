const FOCUSABLE: string = [
  "a[href]",
  "button:not([disabled])",
  "input:not([disabled]):not([type='hidden'])",
  "select:not([disabled])",
  "textarea:not([disabled])",
  "[tabindex]:not([tabindex='-1'])",
].join(",");

export type FocusTrapOptions = {
  /** Called on Escape. The key event does not reach window listeners. */
  onEscape: () => void;
  /** Modal panels and dialogs keep Tab inside the node; docked panels do not. */
  trap: boolean;
};

export function focusables(root: HTMLElement): HTMLElement[] {
  return [...root.querySelectorAll<HTMLElement>(FOCUSABLE)].filter((el) => el.offsetParent !== null || el === document.activeElement);
}

/** Svelte action: focuses the first control, traps Tab when `trap`, closes on Escape, and restores focus on destroy. */
export function focusTrap(node: HTMLElement, options: FocusTrapOptions) {
  let current: FocusTrapOptions = options;
  const returnTo: HTMLElement | null = document.activeElement instanceof HTMLElement ? document.activeElement : null;
  node.tabIndex = -1;
  (focusables(node)[0] ?? node).focus();

  function onKeydown(event: KeyboardEvent): void {
    if (event.key === "Escape") {
      event.stopPropagation();
      current.onEscape();
      return;
    }
    if (event.key !== "Tab" || !current.trap) return;
    const items: HTMLElement[] = focusables(node);
    if (items.length === 0) {
      event.preventDefault();
      node.focus();
      return;
    }
    const first: HTMLElement = items[0];
    const last: HTMLElement = items[items.length - 1];
    const active: Element | null = document.activeElement;
    if (event.shiftKey && (active === first || active === node)) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && active === last) {
      event.preventDefault();
      first.focus();
    }
  }

  node.addEventListener("keydown", onKeydown);
  return {
    update(next: FocusTrapOptions): void {
      current = next;
    },
    destroy(): void {
      node.removeEventListener("keydown", onKeydown);
      if (returnTo?.isConnected) returnTo.focus();
    },
  };
}
