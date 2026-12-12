<script lang="ts">
  import BudgetsView from "./lib/components/BudgetsView.svelte";
  import CardDetailView from "./lib/components/CardDetailView.svelte";
  import CardsView from "./lib/components/CardsView.svelte";
  import ConnectForm from "./lib/components/ConnectForm.svelte";
  import ImportView from "./lib/components/ImportView.svelte";
  import LedgerView from "./lib/components/LedgerView.svelte";
  import OverviewView from "./lib/components/OverviewView.svelte";
  import ReviewView from "./lib/components/ReviewView.svelte";
  import RulesView from "./lib/components/RulesView.svelte";
  import CounterpartiesView from "./lib/components/CounterpartiesView.svelte";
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
  let isNavOpen = $state(false);

  type NavItem = { name: Route["name"]; label: string; href: string };
  type NavGroup = { id: string; label: string; items: NavItem[] };

  const navGroups: NavGroup[] = [
    {
      id: "work",
      label: "Work",
      items: [
        { name: "overview", label: "Overview", href: hrefFor({ name: "overview" }) },
        { name: "review", label: "Review", href: hrefFor({ name: "review" }) },
        { name: "ledger", label: "Ledger", href: hrefFor({ name: "ledger" }) },
        { name: "import", label: "Import", href: hrefFor({ name: "import" }) },
      ],
    },
    {
      id: "manage",
      label: "Manage",
      items: [
        { name: "cards", label: "Cards", href: hrefFor({ name: "cards" }) },
        { name: "budgets", label: "Budgets", href: hrefFor({ name: "budgets" }) },
        { name: "rules", label: "Rules", href: hrefFor({ name: "rules" }) },
        { name: "counterparties", label: "Counterparties", href: hrefFor({ name: "counterparties" }) },
      ],
    },
  ];

  function isNavActive(name: Route["name"]): boolean {
    if (name === "cards") {
      return route.name === "cards" || route.name === "card";
    }
    return route.name === name;
  }

  function setNavOpen(next: boolean): void {
    isNavOpen = next;
    document.body.style.overflow = next ? "hidden" : "";
  }

  function closeNav(): void {
    setNavOpen(false);
  }

  $effect(() => {
    return () => {
      document.body.style.overflow = "";
    };
  });

  function titleForRoute(current: Route): string {
    switch (current.name) {
      case "overview":
        return "Overview";
      case "review":
        return "Review";
      case "ledger":
        return "Ledger";
      case "import":
        return "Import";
      case "cards":
        return "Cards";
      case "card":
        return ledger.accountName(current.accountId) ?? "Card";
      case "budgets":
        return "Budgets";
      case "rules":
        return "Rules";
      case "counterparties":
        return "Counterparties";
    }
  }

  $effect(() => {
    if (ledger.session === null) {
      document.title = "Connect · Ftracker";
      return;
    }
    document.title = `${titleForRoute(route)} · Ftracker`;
  });

  onMount(() => {
    const onHashChange = (): void => {
      route = readRoute();
      closeNav();
      window.scrollTo(0, 0);
    };
    const onKeyDown = (event: KeyboardEvent): void => {
      if (event.key === "Escape") {
        closeNav();
      }
    };
    window.addEventListener("hashchange", onHashChange);
    window.addEventListener("keydown", onKeyDown);
    return () => {
      window.removeEventListener("hashchange", onHashChange);
      window.removeEventListener("keydown", onKeyDown);
    };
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
  <a class="skip-link" href="#main-content">Skip to content</a>
  <div class="shell" class:nav-open={isNavOpen} class:is-loading={ledger.isLoading}>
    <div class="progress" aria-hidden={!ledger.isLoading}></div>
    <header class="topbar">
      <button
        type="button"
        class="menu btn btn-ghost"
        aria-expanded={isNavOpen}
        aria-controls="primary-nav"
        onclick={() => setNavOpen(!isNavOpen)}
      >
        {isNavOpen ? "Close" : "Menu"}
      </button>
      <p class="brand">Ftracker</p>
      <div class="top-actions">
        <button
          type="button"
          class="btn btn-ghost"
          onclick={() => void ledger.refresh()}
          disabled={ledger.isLoading}
        >
          {ledger.isLoading ? "Refreshing…" : "Refresh"}
        </button>
      </div>
    </header>

    {#if isNavOpen}
      <button type="button" class="scrim" aria-label="Close menu" onclick={closeNav}></button>
    {/if}

    <aside id="primary-nav" aria-label="App navigation">
      <p class="brand desktop-brand">Ftracker</p>
      <nav aria-label="Primary">
        {#each navGroups as group}
          <div class="nav-group">
            <p class="nav-label">{group.label}</p>
            {#each group.items as item}
              <a
                href={item.href}
                class:active={isNavActive(item.name)}
                aria-current={isNavActive(item.name) ? "page" : undefined}
                onclick={closeNav}
              >
                <span>{item.label}</span>
                {#if item.name === "review" && ledger.pendingReview.length > 0}
                  <span class="count">{ledger.pendingReview.length}</span>
                {/if}
                {#if item.name === "cards" && ledger.needsApprovalAccounts.length > 0}
                  <span class="count">{ledger.needsApprovalAccounts.length}</span>
                {/if}
              </a>
            {/each}
          </div>
        {/each}
      </nav>
      <div class="session">
        {#if ledger.lastSyncedAtEpochMs !== null}
          <p class="synced">
            Synced {new Date(ledger.lastSyncedAtEpochMs).toLocaleTimeString("en-IN", {
              hour: "2-digit",
              minute: "2-digit",
            })}
          </p>
        {/if}
        <button
          type="button"
          class="btn btn-ghost session-btn"
          onclick={() => void ledger.refresh()}
          disabled={ledger.isLoading}
        >
          {ledger.isLoading ? "Refreshing…" : "Refresh"}
        </button>
        <button type="button" class="btn btn-ghost session-btn" onclick={() => ledger.clearSession()}>
          Disconnect
        </button>
      </div>
    </aside>

    <main id="main-content" tabindex="-1">
      <div class="page">
        {#if ledger.error}
          <p class="banner" role="alert">{ledger.error}</p>
        {/if}
        {#if route.name === "overview"}
          <OverviewView />
        {:else if route.name === "review"}
          <ReviewView />
        {:else if route.name === "ledger"}
          <LedgerView />
        {:else if route.name === "import"}
          <ImportView />
        {:else if route.name === "cards"}
          <CardsView />
        {:else if route.name === "card"}
          <CardDetailView accountId={route.accountId} />
        {:else if route.name === "budgets"}
          <BudgetsView />
        {:else if route.name === "rules"}
          <RulesView />
        {:else}
          <CounterpartiesView />
        {/if}
      </div>
    </main>
  </div>
{/if}

<Toast toast={ledger.toast} onDismiss={() => ledger.dismissToast()} />

<style>
  .shell {
    position: relative;
    display: grid;
    grid-template-columns: var(--nav-width) 1fr;
    min-height: 100vh;
  }

  .progress {
    position: fixed;
    top: 0;
    left: 0;
    z-index: 80;
    width: 100%;
    height: 2px;
    background: transparent;
    pointer-events: none;
    opacity: 0;
    transition: opacity var(--ease);
  }

  .shell.is-loading .progress {
    opacity: 1;
    background: linear-gradient(
      90deg,
      transparent 0%,
      var(--c-accent-default) 40%,
      var(--c-accent-default) 60%,
      transparent 100%
    );
    background-size: 40% 100%;
    animation: progress-slide 1.1s linear infinite;
  }

  @keyframes progress-slide {
    from {
      background-position: -40% 0;
    }
    to {
      background-position: 140% 0;
    }
  }

  .topbar {
    display: none;
  }

  .scrim {
    display: none;
  }

  aside {
    position: sticky;
    top: 0;
    display: flex;
    flex-direction: column;
    gap: calc(var(--space) * 2);
    height: 100vh;
    padding: calc(var(--space) * 3) calc(var(--space) * 2);
    border-right: 1px solid var(--c-border-subtle);
    background: var(--c-surface-raised);
  }

  .brand {
    margin: 0;
    color: var(--c-accent-default);
    font-size: 1.25rem;
    font-weight: 600;
    letter-spacing: -0.02em;
  }

  .desktop-brand {
    padding: 0 calc(var(--space) * 1.25);
    margin-bottom: calc(var(--space) * 0.5);
  }

  nav {
    display: grid;
    gap: calc(var(--space) * 2);
  }

  .nav-group {
    display: grid;
    gap: calc(var(--space) * 0.35);
  }

  .nav-label {
    margin: 0;
    padding: 0 calc(var(--space) * 1.25);
    color: var(--c-text-secondary);
    font-size: 0.7rem;
    font-weight: 600;
    letter-spacing: 0.06em;
    text-transform: uppercase;
  }

  nav a {
    display: flex;
    justify-content: space-between;
    align-items: center;
    width: 100%;
    min-height: 40px;
    padding: calc(var(--space) * 1) calc(var(--space) * 1.25);
    border-left: 2px solid transparent;
    border-radius: var(--radius-xs);
    color: inherit;
    text-decoration: none;
    transition: background-color var(--ease), color var(--ease), border-color var(--ease);
  }

  nav a:hover {
    background: color-mix(in srgb, var(--c-accent-default) 8%, transparent);
  }

  nav a.active {
    border-left-color: var(--c-accent-default);
    background: color-mix(in srgb, var(--c-accent-default) 14%, transparent);
    color: var(--c-accent-default);
    font-weight: 500;
  }

  .count {
    min-width: 1.4rem;
    padding: 0.1rem 0.4rem;
    border-radius: 999px;
    background: var(--c-surface-sunken);
    color: var(--c-text-primary);
    font-size: 0.75rem;
    font-weight: 500;
    text-align: center;
  }

  nav a.active .count {
    background: color-mix(in srgb, var(--c-accent-default) 22%, transparent);
    color: var(--c-accent-default);
  }

  .session {
    margin-top: auto;
    display: grid;
    gap: calc(var(--space) * 0.25);
    padding-top: calc(var(--space) * 2);
    border-top: 1px solid var(--c-border-subtle);
  }

  .synced {
    margin: 0 0 calc(var(--space) * 0.5);
    padding: 0 calc(var(--space) * 0.75);
    color: var(--c-text-secondary);
    font-size: 0.75rem;
  }

  .session-btn {
    justify-content: flex-start;
    width: 100%;
  }

  main {
    min-width: 0;
    padding: var(--page-pad-y) var(--page-pad-x);
    padding-bottom: max(var(--page-pad-y), env(safe-area-inset-bottom, 0px));
  }

  .banner {
    margin: 0 0 calc(var(--space) * 2);
    padding: calc(var(--space) * 1.5);
    border: 1px solid color-mix(in srgb, var(--c-status-overdue) 35%, transparent);
    border-radius: var(--radius-xs);
    background: color-mix(in srgb, var(--c-status-overdue) 8%, var(--c-surface-raised));
    color: var(--c-status-overdue);
  }

  @media (prefers-reduced-motion: reduce) {
    .shell.is-loading .progress {
      animation: none;
      background: var(--c-accent-default);
      background-size: 100% 100%;
    }
  }

  @media (max-width: 900px) {
    .shell {
      grid-template-columns: 1fr;
      grid-template-rows: auto 1fr;
    }

    .topbar {
      position: sticky;
      top: 0;
      z-index: 30;
      display: grid;
      grid-template-columns: auto 1fr auto;
      gap: var(--space);
      align-items: center;
      padding: calc(var(--space) * 1.25) var(--page-pad-x);
      border-bottom: 1px solid var(--c-border-subtle);
      background: color-mix(in srgb, var(--c-surface-raised) 92%, transparent);
      backdrop-filter: blur(8px);
    }

    .topbar .brand {
      font-size: 1.1rem;
      text-align: center;
    }

    .menu {
      justify-self: start;
    }

    .top-actions {
      justify-self: end;
    }

    .desktop-brand,
    aside .session .session-btn:first-of-type {
      display: none;
    }

    .scrim {
      display: block;
      position: fixed;
      inset: 0;
      z-index: 40;
      border: none;
      background: color-mix(in srgb, var(--c-text-primary) 35%, transparent);
      min-height: unset;
    }

    aside {
      position: fixed;
      top: 0;
      left: 0;
      z-index: 50;
      width: min(18rem, 86vw);
      height: 100vh;
      transform: translateX(-105%);
      transition: transform var(--ease);
      box-shadow: none;
    }

    .shell.nav-open aside {
      transform: translateX(0);
      box-shadow: 8px 0 24px color-mix(in srgb, var(--c-text-primary) 18%, transparent);
    }

    aside .session {
      display: grid;
    }

    main {
      padding-top: calc(var(--space) * 2.5);
    }
  }
</style>
