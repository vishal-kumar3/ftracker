<script lang="ts">
  import { onMount } from "svelte";
  import type { ConnectFailure } from "../store/ledger.svelte";
  import { formatClockTime } from "../format/money";
  import Icon from "./ds/Icon.svelte";

  type Props = {
    baseUrl: string;
    isLoading: boolean;
    failure: ConnectFailure | null;
    error: string | null;
    lockedUntilEpochMs: number | null;
    onSubmit: (baseUrl: string, pin: string) => Promise<void>;
  };

  let { baseUrl = $bindable(), isLoading, failure, error, lockedUntilEpochMs, onSubmit }: Props = $props();

  const URL_KEY: string = "ftracker.sync.baseUrl";
  const PIN_LENGTH: number = 4;

  let pins: string[] = $state(Array.from({ length: PIN_LENGTH }, () => ""));
  let pinInputs: (HTMLInputElement | undefined)[] = [];
  let localError: string | null = $state(null);
  let now: number = $state(Date.now());

  onMount(() => {
    if (baseUrl.trim() !== "") return;
    const saved: string | null = localStorage.getItem(URL_KEY);
    if (saved !== null && saved.trim() !== "") baseUrl = saved;
  });

  const isLocked: boolean = $derived(lockedUntilEpochMs !== null && now < lockedUntilEpochMs);

  $effect(() => {
    if (!isLocked) return;
    const timer: ReturnType<typeof setInterval> = setInterval(() => (now = Date.now()), 1000);
    return () => clearInterval(timer);
  });

  const notice: { title: string; body: string } | null = $derived.by(() => {
    switch (failure) {
      case "wrong-pin":
        return {
          title: "That PIN doesn't match",
          body: "Copy the PIN shown in Sync Mode on your phone. A new PIN is made each time you start sharing.",
        };
      case "locked":
        return {
          title: "Too many wrong tries",
          body: `Five wrong tries in a row lock it for 30 seconds. Try again after ${
            lockedUntilEpochMs === null ? "a moment" : formatClockTime(lockedUntilEpochMs)
          }.`,
        };
      case "unreachable":
        return {
          title: "Can't reach your phone",
          body: "Check that Sync Mode is on, the address is right, and both devices are on the same Wi-Fi.",
        };
      case "session-ended":
        return {
          title: "Sharing stopped",
          body: "Sync Mode was turned off or restarted on your phone, so this session ended. Start sharing again and enter the new PIN. Nothing was saved in this browser.",
        };
      case "other":
        return { title: "Couldn't connect", body: error ?? "Try again in a moment." };
      case null:
        return null;
    }
  });

  function setDigits(start: number, digits: string): void {
    const next: string[] = [...pins];
    for (let i = 0; i < digits.length && start + i < PIN_LENGTH; i += 1) {
      next[start + i] = digits[i];
    }
    pins = next;
    const focusAt: number = Math.min(start + digits.length, PIN_LENGTH - 1);
    pinInputs[focusAt]?.focus();
  }

  function onPinInput(index: number, event: Event): void {
    const input = event.currentTarget as HTMLInputElement;
    const digits: string = input.value.replace(/\D/g, "");
    setDigits(index, digits.slice(-1));
  }

  function onPinKeydown(index: number, event: KeyboardEvent): void {
    if (event.key === "Backspace" && pins[index] === "" && index > 0) {
      event.preventDefault();
      setDigits(index - 1, "");
      pinInputs[index - 1]?.focus();
    }
    if (event.key === "ArrowLeft" && index > 0) pinInputs[index - 1]?.focus();
    if (event.key === "ArrowRight" && index < PIN_LENGTH - 1) pinInputs[index + 1]?.focus();
  }

  function onPinPaste(index: number, event: ClipboardEvent): void {
    const text: string = event.clipboardData?.getData("text") ?? "";
    const digits: string = text.replace(/\D/g, "");
    if (digits === "") return;
    event.preventDefault();
    setDigits(index, digits.slice(0, PIN_LENGTH - index));
  }

  async function handleSubmit(event: SubmitEvent): Promise<void> {
    event.preventDefault();
    const pin: string = pins.join("");
    if (!/^\d{4}$/.test(pin)) {
      localError = "Enter the 4-digit PIN shown on your phone.";
      pinInputs.find((input, i) => pins[i] === "")?.focus();
      return;
    }
    localError = null;
    const nextUrl: string = baseUrl.trim();
    if (nextUrl !== "") localStorage.setItem(URL_KEY, nextUrl);
    try {
      await onSubmit(nextUrl, pin);
    } catch {
      // The store already holds the classified failure and message; the form shows it.
    }
  }
</script>

<main class="connect">
  <p class="brand">Ftracker</p>
  <div class="columns">
    <section class="intro" aria-labelledby="connect-intro">
      <h1 id="connect-intro">See your spends on a big screen</h1>
      <p class="lead">Your phone shares them with this browser over your Wi-Fi. It works only while sharing is on.</p>
      <ol class="steps">
        <li>
          <span class="num" aria-hidden="true">1</span>
          <span><strong>Open Ftracker on your phone</strong><small>Go to This phone, then Open on laptop</small></span>
        </li>
        <li>
          <span class="num" aria-hidden="true">2</span>
          <span><strong>Tap Start sharing</strong><small>Keep phone and laptop on the same Wi-Fi</small></span>
        </li>
        <li>
          <span class="num" aria-hidden="true">3</span>
          <span><strong>Type the address and PIN here</strong><small>Both are shown on your phone</small></span>
        </li>
      </ol>
      <p class="fine"><Icon name="lock" size="xs" /> A new PIN every time. This browser never saves it.</p>
      <p class="fine"><Icon name="shield-check" size="xs" /> The link is not encrypted. Use Wi-Fi you trust, not a café or office.</p>
    </section>

    <section class="card" aria-labelledby="connect-title">
      <h2 id="connect-title">Connect to your phone</h2>
      {#if notice}
        <div class="notice" class:warn={failure !== "other"} role="alert">
          <p class="notice-title">{notice.title}</p>
          <p class="notice-body">{notice.body}</p>
        </div>
      {/if}
      <form onsubmit={handleSubmit}>
        <label class="field">
          <span>Address shown on your phone</span>
          <input
            type="url"
            bind:value={baseUrl}
            placeholder="http://192.168.1.20:8080"
            required
            autocomplete="off"
            spellcheck="false"
          />
        </label>

        <fieldset class="pin">
          <legend>4-digit PIN from your phone</legend>
          <div class="pin-boxes">
            {#each pins as digit, index (index)}
              <input
                bind:this={pinInputs[index]}
                class="pin-box"
                type="text"
                inputmode="numeric"
                autocomplete={index === 0 ? "one-time-code" : "off"}
                maxlength="1"
                value={digit}
                aria-label={`PIN digit ${index + 1} of ${PIN_LENGTH}`}
                oninput={(event) => onPinInput(index, event)}
                onkeydown={(event) => onPinKeydown(index, event)}
                onpaste={(event) => onPinPaste(index, event)}
              />
            {/each}
          </div>
        </fieldset>

        {#if localError}<p class="field-error" role="alert">{localError}</p>{/if}

        <button type="submit" class="connect-btn" disabled={isLoading || isLocked}>
          {#if isLoading}
            Connecting…
          {:else if isLocked}
            Locked until {formatClockTime(lockedUntilEpochMs ?? now)}
          {:else}
            Connect
          {/if}
        </button>
        <p class="footnote">Your phone stays in charge. There is no account and no cloud.</p>
      </form>
    </section>
  </div>
</main>

<style>
  .connect {
    display: grid;
    align-content: center;
    gap: var(--space-48);
    min-height: 100vh;
    min-height: 100dvh;
    padding: var(--space-32);
    background: var(--v3-bg-base);
    color: var(--v3-text-1);
  }

  .brand {
    position: absolute;
    top: var(--space-32);
    left: var(--space-32);
    margin: 0;
    font: var(--v3-type-title-l);
    letter-spacing: var(--v3-track-title-l);
  }

  .columns {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(0, 420px);
    gap: var(--space-64);
    align-items: center;
    width: min(960px, 100%);
    margin: 0 auto;
  }

  h1 {
    margin: 0 0 var(--space-12);
    font: var(--v3-type-title-l);
    letter-spacing: var(--v3-track-title-l);
    font-size: 32px;
    line-height: 38px;
  }

  .lead {
    margin: 0 0 var(--space-24);
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  .steps {
    display: grid;
    gap: var(--space-12);
    margin: 0 0 var(--space-24);
    padding: var(--space-16);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-lg);
    background: var(--v3-surface-1);
    list-style: none;
  }

  .steps li {
    display: grid;
    grid-template-columns: var(--space-32) 1fr;
    gap: var(--space-12);
    align-items: center;
  }

  .steps strong,
  .steps small {
    display: block;
  }

  .steps strong {
    font: var(--v3-type-label-l);
  }

  .steps small {
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }

  .num {
    display: grid;
    place-items: center;
    width: var(--space-32);
    height: var(--space-32);
    border-radius: var(--radius-full);
    background: var(--v3-surface-3);
    font: var(--v3-type-label-s);
  }

  .fine {
    display: flex;
    align-items: center;
    gap: var(--space-8);
    margin: var(--space-4) 0;
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }

  .card {
    display: grid;
    gap: var(--space-16);
    padding: var(--space-24);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xl);
    background: var(--v3-surface-1);
  }

  h2 {
    margin: 0;
    font: var(--v3-type-title-m);
    letter-spacing: var(--v3-track-title-m);
  }

  .notice {
    display: grid;
    gap: var(--space-4);
    padding: var(--space-12) var(--space-16);
    border-radius: var(--radius-md);
    background: var(--v3-surface-2);
  }

  .notice.warn {
    background: var(--v3-state-attention-bg);
    color: var(--v3-state-attention);
  }

  .notice-title,
  .notice-body {
    margin: 0;
  }

  .notice-title {
    font: var(--v3-type-label-m);
  }

  .notice-body {
    color: var(--v3-text-1);
    font: var(--v3-type-body-s);
  }

  form {
    display: grid;
    gap: var(--space-16);
  }

  .field {
    display: grid;
    gap: var(--space-4);
  }

  .field span,
  legend {
    color: var(--v3-text-2);
    font: var(--v3-type-label-s);
  }

  input[type="url"] {
    min-height: var(--space-48);
    padding: 0 var(--space-16);
    border: 1px solid var(--v3-line-control);
    border-radius: var(--radius-md);
    background: var(--v3-surface-2);
    color: var(--v3-text-1);
    font: var(--v3-type-body-l);
  }

  .pin {
    margin: 0;
    padding: 0;
    border: 0;
    display: grid;
    gap: var(--space-8);
  }

  .pin-boxes {
    display: grid;
    grid-template-columns: repeat(4, 1fr);
    gap: var(--space-12);
  }

  .pin-box {
    width: 100%;
    height: var(--space-64);
    border: 1px solid var(--v3-line-control);
    border-radius: var(--radius-md);
    background: var(--v3-surface-2);
    color: var(--v3-text-1);
    font: var(--v3-type-amount-l);
    text-align: center;
  }

  .pin-box:focus,
  input[type="url"]:focus {
    outline: 2px solid var(--c-focus-ring);
    outline-offset: 2px;
  }

  .field-error {
    margin: 0;
    color: var(--v3-state-over);
    font: var(--v3-type-body-s);
  }

  .connect-btn {
    min-height: var(--space-48);
    border: 0;
    border-radius: var(--radius-full);
    background: var(--v3-action-fill);
    color: var(--v3-action-on);
    font: var(--v3-type-label-l);
    cursor: pointer;
  }

  .connect-btn:disabled {
    opacity: 0.6;
    cursor: not-allowed;
  }

  .footnote {
    margin: 0;
    color: var(--v3-text-3);
    font: var(--v3-type-body-s);
    text-align: center;
  }

  @media (max-width: 899px) {
    .columns {
      grid-template-columns: 1fr;
      gap: var(--space-32);
    }

    .brand {
      position: static;
    }
  }
</style>
