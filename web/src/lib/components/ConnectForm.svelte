<script lang="ts">
  import { onMount } from "svelte";

  type Props = {
    baseUrl: string;
    pin: string;
    isLoading: boolean;
    error: string | null;
    onSubmit: (baseUrl: string, pin: string) => Promise<void>;
  };

  let { baseUrl = $bindable(), pin = $bindable(), isLoading, error, onSubmit }: Props = $props();

  const URL_KEY = "ftracker.sync.baseUrl";

  onMount(() => {
    if (baseUrl.trim() !== "") {
      return;
    }
    const saved = localStorage.getItem(URL_KEY);
    if (saved !== null && saved.trim() !== "") {
      baseUrl = saved;
    }
  });

  async function handleSubmit(event: Event): Promise<void> {
    event.preventDefault();
    const nextUrl: string = baseUrl.trim();
    if (nextUrl !== "") {
      localStorage.setItem(URL_KEY, nextUrl);
    }
    await onSubmit(nextUrl, pin.trim());
  }
</script>

<section class="connect">
  <div class="card panel">
    <p class="brand">Ftracker</p>
    <h1>Connect to Sync Mode</h1>
    <p class="hint">
      Start Sync Mode on the phone, then enter the IP URL and PIN shown in Settings.
    </p>
    <form onsubmit={handleSubmit}>
      <label class="field">
        Sync URL
        <input
          type="url"
          bind:value={baseUrl}
          placeholder="http://192.168.1.20:8080"
          required
          autocomplete="off"
        />
      </label>
      <label class="field">
        PIN
        <input
          type="text"
          maxlength="4"
          bind:value={pin}
          placeholder="0427"
          required
          autocomplete="one-time-code"
        />
      </label>
      {#if error}
        <p class="error" role="alert">{error}</p>
      {/if}
      <button type="submit" class="btn btn-primary" disabled={isLoading}>
        {isLoading ? "Connecting…" : "Connect"}
      </button>
    </form>
  </div>
</section>

<style>
  .connect {
    display: grid;
    place-items: center;
    min-height: 100vh;
    min-height: 100dvh;
    padding: calc(var(--space) * 4) calc(var(--space) * 3);
    padding-bottom: max(calc(var(--space) * 4), env(safe-area-inset-bottom, 0px));
  }

  .card {
    width: 100%;
    max-width: 26rem;
  }

  .brand {
    margin: 0 0 calc(var(--space) * 2);
    color: var(--c-accent-default);
    font-size: 1.75rem;
    font-weight: 600;
    letter-spacing: -0.02em;
  }

  h1 {
    margin: 0 0 var(--space);
    font-size: 1.2rem;
    font-weight: 500;
  }

  .hint {
    margin: 0 0 calc(var(--space) * 3);
    color: var(--c-text-secondary);
  }

  form {
    display: grid;
    gap: calc(var(--space) * 2);
  }

  .btn-primary {
    margin-top: var(--space);
  }

  .error {
    margin: 0;
    color: var(--c-status-overdue);
  }
</style>
