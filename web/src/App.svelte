<script lang="ts">
  import BudgetsView from "./lib/components/BudgetsView.svelte";
  import CardDetailView from "./lib/components/CardDetailView.svelte";
  import CardsView from "./lib/components/CardsView.svelte";
  import ConnectForm from "./lib/components/ConnectForm.svelte";
  import LedgerView from "./lib/components/LedgerView.svelte";
  import OverviewView from "./lib/components/OverviewView.svelte";
  import ReviewView from "./lib/components/ReviewView.svelte";
  import RulesView from "./lib/components/RulesView.svelte";
  import Toast from "./lib/components/Toast.svelte";
  import { hrefFor, readRoute, type Route } from "./lib/router";
  import { ledger } from "./lib/store/ledger.svelte";
  import { onMount } from "svelte";

  let baseUrl = $state(
    typeof window !== "undefined" && window.location.port !== "5173"
      ? window.location.origin
      : ""
  );
  let pin = $state("");
  let route = $state<Route>(readRoute());

  const nav: { name: Route["name"]; label: string; href: string }[] = [
    { name: "overview", label: "Overview", href: hrefFor({ name: "overview" }) },
    { name: "review", label: "Review", href: hrefFor({ name: "review" }) },
    { name: "ledger", label: "Ledger", href: hrefFor({ name: "ledger" }) },
    { name: "cards", label: "Cards", href: hrefFor({ name: "cards" }) },
    { name: "budgets", label: "Budgets", href: hrefFor({ name: "budgets" }) },
    { name: "rules", label: "Rules", href: hrefFor({ name: "rules" }) },
  ];

  function isNavActive(name: Route["name"]): boolean {
    if (name === "cards") {
      return route.name === "cards" || route.name === "card";
    }
    return route.name === name;
  }

  onMount(() => {
    const onHashChange = (): void => {
      route = readRoute();
    };
    window.addEventListener("hashchange", onHashChange);
    return () => window.removeEventListener("hashchange", onHashChange);
  });
</script>

{#if ledger.session === null}
  <ConnectForm
    bind:baseUrl
    bind:pin
    isLoading={ledger.isLoading}
    error={ledger.error}
    onSubmit={async (nextUrl, nextPin) => {
      await ledger.connect(nextUrl, nextPin);
    }}
  />
{:else}
  <div class="shell">
    <aside>
      <p class="brand">Ftracker</p>
      <nav aria-label="Primary">
        {#each nav as item}
          <a href={item.href} class:active={isNavActive(item.name)}>
            {item.label}
            {#if item.name === "review" && ledger.pendingReview.length > 0}
              <span class="count">{ledger.pendingReview.length}</span>
            {/if}
            {#if item.name === "cards" && ledger.needsApprovalAccounts.length > 0}
              <span class="count">{ledger.needsApprovalAccounts.length}</span>
            {/if}
          </a>
        {/each}
      </nav>
      <div class="session">
        {#if ledger.lastSyncedAtEpochMs !== null}
          <p class="synced">
            Last synced {new Date(ledger.lastSyncedAtEpochMs).toLocaleTimeString("en-IN", {
              hour: "2-digit",
              minute: "2-digit",
            })}
          </p>
        {/if}
        <button type="button" class="link" onclick={() => void ledger.refresh()} disabled={ledger.isLoading}>
          {ledger.isLoading ? "Refreshing…" : "Refresh"}
        </button>
        <button type="button" class="link" onclick={() => ledger.clearSession()}>Disconnect</button>
      </div>
    </aside>
    <main>
      {#if ledger.error}
        <p class="banner" role="alert">{ledger.error}</p>
      {/if}
      {#if route.name === "overview"}
        <OverviewView />
      {:else if route.name === "review"}
        <ReviewView />
      {:else if route.name === "ledger"}
        <LedgerView />
      {:else if route.name === "cards"}
        <CardsView />
      {:else if route.name === "card"}
        <CardDetailView accountId={route.accountId} />
      {:else if route.name === "budgets"}
        <BudgetsView />
      {:else}
        <RulesView />
      {/if}
    </main>
  </div>
{/if}

<Toast toast={ledger.toast} onDismiss={() => ledger.dismissToast()} />

<style>
  .shell {
    display: grid;
    grid-template-columns: 12rem 1fr;
    min-height: 100vh;
  }

  aside {
    display: flex;
    flex-direction: column;
    gap: calc(var(--space) * 2);
    padding: calc(var(--space) * 3);
    border-right: 1px solid var(--border);
  }

  .brand {
    margin: 0 0 calc(var(--space) * 2);
    color: var(--brand-primary);
    font-size: 1.35rem;
    font-weight: 600;
    letter-spacing: -0.02em;
  }

  nav {
    display: grid;
    gap: calc(var(--space) * 0.5);
  }

  nav a {
    display: flex;
    justify-content: space-between;
    align-items: center;
    width: 100%;
    padding: calc(var(--space) * 1.25) calc(var(--space) * 1.5);
    border-radius: 4px;
    color: inherit;
    text-decoration: none;
  }

  nav a.active,
  nav a:hover {
    background: color-mix(in srgb, var(--brand-primary) 12%, transparent);
  }

  .count {
    min-width: 1.4rem;
    padding: 0 0.35rem;
    border-radius: 999px;
    background: var(--brand-surface-variant);
    color: var(--brand-on-surface);
    font-size: 0.75rem;
    text-align: center;
  }

  .session {
    margin-top: auto;
    display: grid;
    gap: var(--space);
  }

  .synced {
    margin: 0;
    color: var(--brand-on-surface-variant);
    font-size: 0.75rem;
  }

  .link {
    border: none;
    background: transparent;
    color: var(--brand-on-surface-variant);
    text-align: left;
    padding: 0;
  }

  main {
    padding: calc(var(--space) * 3) calc(var(--space) * 4);
  }

  .banner {
    margin: 0 0 calc(var(--space) * 2);
    padding: calc(var(--space) * 1.5);
    border: 1px solid color-mix(in srgb, var(--danger) 35%, transparent);
    border-radius: 4px;
    color: var(--danger);
  }

  @media (max-width: 800px) {
    .shell {
      grid-template-columns: 1fr;
    }

    aside {
      border-right: none;
      border-bottom: 1px solid var(--border);
    }

    nav {
      grid-auto-flow: column;
      grid-auto-columns: max-content;
      overflow-x: auto;
    }

    .session {
      margin-top: 0;
      grid-auto-flow: column;
      justify-content: start;
    }

    main {
      padding: calc(var(--space) * 3);
    }
  }
</style>
