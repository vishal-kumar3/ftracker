import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { TOAST_HOLD_MS, toasts } from "./toast.svelte";

describe("toasts", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    toasts.dismiss();
  });

  afterEach(() => {
    toasts.dismiss();
    vi.useRealTimers();
  });

  it("expires an undo toast after 5000 ms and calls onExpire once", () => {
    const onExpire = vi.fn();
    toasts.show({ kind: "undo", message: "Removed Zomato", onExpire });
    vi.advanceTimersByTime(TOAST_HOLD_MS - 1);
    expect(onExpire).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1);
    expect(onExpire).toHaveBeenCalledOnce();
    expect(toasts.current).toBeNull();
  });

  it("commits the previous toast when show runs again", () => {
    const first = vi.fn();
    const second = vi.fn();
    toasts.show({ kind: "success", message: "Saved", onExpire: first });
    toasts.show({ kind: "undo", message: "Removed", onExpire: second });
    expect(first).toHaveBeenCalledOnce();
    expect(toasts.current?.message).toBe("Removed");
  });

  it("runs onAction and not onExpire", () => {
    const onAction = vi.fn();
    const onExpire = vi.fn();
    toasts.show({ kind: "undo", message: "Removed", actionLabel: "Undo", onAction, onExpire });
    toasts.action();
    expect(onAction).toHaveBeenCalledOnce();
    expect(onExpire).not.toHaveBeenCalled();
    expect(toasts.current).toBeNull();
  });

  it("never auto-dismisses an error, and pause/resume keep the remaining time", () => {
    const onExpire = vi.fn();
    toasts.show({ kind: "undo", message: "Removed", onExpire });
    vi.advanceTimersByTime(2000);
    toasts.pause();
    vi.advanceTimersByTime(10000);
    expect(toasts.current).not.toBeNull();
    expect(onExpire).not.toHaveBeenCalled();
    toasts.resume();
    vi.advanceTimersByTime(2999);
    expect(onExpire).not.toHaveBeenCalled();
    vi.advanceTimersByTime(1);
    expect(onExpire).toHaveBeenCalledOnce();

    const errorExpire = vi.fn();
    toasts.show({ kind: "error", message: "Could not save", onExpire: errorExpire });
    toasts.pause();
    toasts.resume();
    vi.advanceTimersByTime(20000);
    expect(toasts.current?.kind).toBe("error");
    expect(errorExpire).not.toHaveBeenCalled();
  });
});
