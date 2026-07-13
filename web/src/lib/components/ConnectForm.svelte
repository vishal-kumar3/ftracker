<script lang="ts">
  type Props = {
    baseUrl: string;
    pin: string;
    isLoading: boolean;
    error: string | null;
    onSubmit: (baseUrl: string, pin: string) => Promise<void>;
  };

  let { baseUrl = $bindable(), pin = $bindable(), isLoading, error, onSubmit }: Props = $props();

  async function handleSubmit(event: Event): Promise<void> {
    event.preventDefault();
    await onSubmit(baseUrl.trim(), pin.trim());
  }
</script>

<section class="connect">
  <p class="brand">Ftracker</p>
  <h1>Connect to Sync Mode</h1>
  <p class="hint">
    Start Sync Mode on the phone, then enter the IP URL and PIN shown in Settings.
  </p>
  <form onsubmit={handleSubmit}>
    <label>
      Sync URL
      <input
        type="url"
        bind:value={baseUrl}
        placeholder="http://192.168.1.20:8080"
        required
        autocomplete="off"
      />
    </label>
    <label>
      PIN
      <input
        type="text"
        inputmode="numeric"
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
    <p>{JSON.stringify(pin)}</p>
    <button type="submit" disabled={isLoading}>
      {isLoading ? "Connecting…" : "Connect"}
    </button>
  </form>
</section>

<style>
  .connect {
    max-width: 28rem;
    margin: 0 auto;
    padding: calc(var(--space) * 6) calc(var(--space) * 3);
  }

  .brand {
    margin: 0 0 calc(var(--space) * 2);
    color: var(--brand-primary);
    font-size: 1.75rem;
    font-weight: 600;
    letter-spacing: -0.02em;
  }

  h1 {
    margin: 0 0 var(--space);
    font-size: 1.25rem;
    font-weight: 500;
  }

  .hint {
    margin: 0 0 calc(var(--space) * 3);
    color: var(--brand-on-surface-variant);
  }

  form {
    display: grid;
    gap: calc(var(--space) * 2);
  }

  label {
    display: grid;
    gap: calc(var(--space) * 0.75);
    font-size: 0.9rem;
    color: var(--brand-on-surface-variant);
  }

  input {
    padding: calc(var(--space) * 1.25) calc(var(--space) * 1.5);
    border: 1px solid var(--border);
    border-radius: 4px;
    background: var(--brand-surface);
    color: var(--brand-on-surface);
  }

  button {
    margin-top: var(--space);
    padding: calc(var(--space) * 1.5) calc(var(--space) * 2);
    border: none;
    border-radius: 4px;
    background: var(--brand-primary);
    color: var(--brand-on-primary);
    font-weight: 500;
  }

  button:disabled {
    opacity: 0.7;
  }

  .error {
    margin: 0;
    color: var(--danger);
  }
</style>
