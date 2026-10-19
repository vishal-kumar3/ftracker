export type ToastKind = "undo" | "success" | "error";
export type ToastInput = {
  kind: ToastKind;
  message: string;
  actionLabel?: string;
  onAction?: () => void;
  onExpire?: () => void;
};
export type DsToast = ToastInput & { id: number };

// Same value as --motion-duration-toast-hold.
export const TOAST_HOLD_MS: number = 5000;

class ToastStore {
  current = $state<DsToast | null>(null);
  #timer: ReturnType<typeof setTimeout> | undefined;
  #deadline: number = 0;
  #remaining: number = 0;
  #nextId: number = 1;

  show(input: ToastInput): void {
    this.#settle();
    this.current = { ...input, id: this.#nextId++ };
    if (input.kind !== "error") {
      this.#arm(TOAST_HOLD_MS);
    }
  }

  action(): void {
    const toast: DsToast | null = this.current;
    this.#clear();
    toast?.onAction?.();
  }

  dismiss(): void {
    this.#settle();
  }

  pause(): void {
    if (this.#timer === undefined) return;
    clearTimeout(this.#timer);
    this.#timer = undefined;
    this.#remaining = Math.max(0, this.#deadline - Date.now());
  }

  resume(): void {
    if (this.current !== null && this.current.kind !== "error" && this.#timer === undefined) {
      this.#arm(this.#remaining);
    }
  }

  #arm(ms: number): void {
    this.#deadline = Date.now() + ms;
    this.#timer = setTimeout(() => this.#settle(), ms);
  }

  #settle(): void {
    const toast: DsToast | null = this.current;
    this.#clear();
    toast?.onExpire?.();
  }

  #clear(): void {
    clearTimeout(this.#timer);
    this.#timer = undefined;
    this.current = null;
  }
}

export const toasts: ToastStore = new ToastStore();
