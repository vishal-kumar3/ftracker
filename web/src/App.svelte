<script lang="ts">
  import { onMount } from "svelte";
  import AddSpendPanel from "./lib/components/AddSpendPanel.svelte";
  import AppRail from "./lib/components/AppRail.svelte";
  import AppTabs from "./lib/components/AppTabs.svelte";
  import CardDetailView from "./lib/components/CardDetailView.svelte";
  import CardsView from "./lib/components/CardsView.svelte";
  import ConnectView from "./lib/components/ConnectView.svelte";
  import HomeView from "./lib/components/HomeView.svelte";
  import ImportView from "./lib/components/ImportView.svelte";
  import InboxView from "./lib/components/InboxView.svelte";
  import LedgerView from "./lib/components/LedgerView.svelte";
  import MerchantView from "./lib/components/MerchantView.svelte";
  import MonthView from "./lib/components/MonthView.svelte";
  import OrganiseView from "./lib/components/OrganiseView.svelte";
  import SettingsView from "./lib/components/SettingsView.svelte";
  import Button from "./lib/components/ds/Button.svelte";
  import UndoBar from "./lib/components/ds/UndoBar.svelte";
  import Icon from "./lib/components/ds/Icon.svelte";
  import { formatClockTime } from "./lib/format/money";
  import { inbox } from "./lib/inbox/inbox.svelte";
  import { canonicalizeLocation, hrefFor, sectionFor, type Route } from "./lib/router";
  import { ledger } from "./lib/store/ledger.svelte";
  import { shellUi } from "./lib/store/shellUi.svelte";

  let baseUrl: string = $state(
    typeof window !== "undefined" && window.location.port !== "5173" ? window.location.origin : "",
  );
  let route: Route = $state(canonicalizeLocation());
  const section = $derived(sectionFor(route));

  function titleForRoute(current: Route): string {
    switch (current.name) {
      case "overview":
        return "Home";
      case "inbox":
        return "Inbox";
      case "ledger":
        return "Spends";
      case "month":
        return "Month";
      case "import":
        return "Import";
      case "cards":
        return "Accounts";
      case "card":
        return ledger.accountName(current.accountId) ?? "Card";
      case "organise":
        return "Organise";
      case "merchant":
        return ledger.counterparties.find((item) => item.id === current.counterpartyId)?.displayName ?? "Merchant";
      case "settings":
        return "Settings";
    }
  }

  $effect(() => {
    document.title = ledger.session === null ? "Connect · Ftracker" : `${titleForRoute(route)} · Ftracker`;
  });

  onMount(() => {
    const onHashChange = (): void => {
      route = canonicalizeLocation();
      window.scrollTo(0, 0);
    };
    window.addEventListener("hashchange", onHashChange);
    return () => window.removeEventListener("hashchange", onHashChange);
  });

  function runToastAction(): void {
    const action: (() => void) | undefined = ledger.toast?.onAction;
    ledger.dismissToast();
    action?.();
  }
</script>

{#snippet screen()}
  {#if route.name === "overview"}
    <HomeView />
  {:else if route.name === "inbox"}
    <InboxView />
  {:else if route.name === "ledger"}
    <LedgerView />
  {:else if route.name === "month"}
    <MonthView />
  {:else if route.name === "import"}
    <ImportView />
  {:else if route.name === "cards"}
    <CardsView />
  {:else if route.name === "card"}
    <CardDetailView accountId={route.accountId} />
  {:else if route.name === "organise"}
    <OrganiseView tab={route.tab} />
  {:else if route.name === "merchant"}
    <MerchantView counterpartyId={route.counterpartyId} />
  {:else}
    <SettingsView />
  {/if}
{/snippet}

{#if ledger.session === null}
  <ConnectView
    bind:baseUrl
    isLoading={ledger.isLoading}
    failure={ledger.failure}
    error={ledger.error}
    lockedUntilEpochMs={ledger.lockedUntilEpochMs}
    onSubmit={(nextUrl: string, nextPin: string) => ledger.connect(nextUrl, nextPin)}
  />
{:else}
  <a class="skip-link" href="#main-content">Skip to content</a>
  <div class="shell" class:is-loading={ledger.isLoading}>
    <AppRail
      active={section}
      inboxCount={inbox.count}
      uncategorisedCount={ledger.pendingReview.length}
      lastSyncedAtEpochMs={ledger.lastSyncedAtEpochMs}
      unreachable={ledger.error !== null}
      refreshing={ledger.isLoading}
      onrefresh={() => void ledger.refresh()}
      ondisconnect={() => ledger.clearSession()}
      onaddspend={() => shellUi.openAddSpend()}
    />

    <div class="column">
      <header class="topbar">
        <p class="brand">Ftracker</p>
        <p class="sync">
          <Icon name="monitor-smartphone" size="xs" />
          {#if ledger.lastSyncedAtEpochMs !== null}Synced {formatClockTime(ledger.lastSyncedAtEpochMs)}{:else}Connected{/if}
        </p>
        <div class="top-links">
          <a href={hrefFor({ name: "organise", tab: "budgets" })} aria-label="Organise">
            <Icon name="sliders-horizontal" size="sm" />
          </a>
          <a href={hrefFor({ name: "settings" })} aria-label="Settings">
            <Icon name="settings-2" size="sm" />
          </a>
        </div>
      </header>

      <main id="main-content" tabindex="-1">
        {#if ledger.error}
          <div class="banner" role="alert">
            <div class="banner-text">
              <p class="banner-title">Couldn't refresh from your phone</p>
              <p class="banner-body">{ledger.error}. Nothing is lost.</p>
            </div>
            <Button variant="secondary" size="m" onclick={() => void ledger.refresh()}>Try again</Button>
          </div>
        {/if}
        {@render screen()}
      </main>
    </div>
  </div>

  <AppTabs active={section} inboxCount={inbox.count} onaddspend={() => shellUi.openAddSpend()} />
  <AddSpendPanel open={shellUi.addSpendOpen} onclose={() => shellUi.closeAddSpend()} />
{/if}

{#if ledger.toast}
  {#key ledger.toast}
    <UndoBar
      message={ledger.toast.message}
      actionLabel={ledger.toast.actionLabel}
      onAction={ledger.toast.onAction ? runToastAction : undefined}
      onDismiss={() => ledger.dismissToast()}
    />
  {/key}
{/if}

<style>
  .shell {
    position: relative;
    display: grid;
    grid-template-columns: 232px minmax(0, 1fr);
    min-height: 100vh;
    background: var(--v3-bg-base);
    color: var(--v3-text-1);
  }

  .column {
    min-width: 0;
  }

  .shell::before {
    position: fixed;
    top: 0;
    left: 0;
    z-index: 90;
    width: 100%;
    height: 2px;
    background: transparent;
    content: "";
    pointer-events: none;
  }

  .shell.is-loading::before {
    background: var(--v3-text-2);
  }

  @media (prefers-reduced-motion: reduce) {
    .shell.is-loading::before {
      opacity: 0.6;
    }
  }

  .topbar {
    display: none;
  }

  main {
    min-width: 0;
    padding: var(--space-32);
    padding-bottom: var(--space-32);
  }

  .banner {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--space-16);
    margin-bottom: var(--space-24);
    padding: var(--space-16) var(--space-20);
    border-radius: var(--radius-lg);
    background: var(--v3-state-attention-bg);
    color: var(--v3-state-attention);
  }

  .banner-text {
    display: grid;
    gap: var(--space-4);
    min-width: 0;
  }

  .banner-title,
  .banner-body {
    margin: 0;
  }

  .banner-title {
    font: var(--v3-type-label-l);
  }

  .banner-body {
    color: var(--v3-text-1);
    font: var(--v3-type-body-s);
  }

  @media (max-width: 899px) {
    .shell {
      grid-template-columns: minmax(0, 1fr);
    }

    .topbar {
      position: sticky;
      top: 0;
      z-index: 30;
      display: grid;
      grid-template-columns: auto minmax(0, 1fr) auto;
      gap: var(--space-12);
      align-items: center;
      min-height: calc(var(--space-48) + var(--space-8));
      padding: var(--space-8) var(--space-16);
      border-bottom: 1px solid var(--v3-line-soft);
      background: var(--v3-surface-1);
    }

    .brand {
      margin: 0;
      font: var(--v3-type-title-m);
      letter-spacing: var(--v3-track-title-m);
    }

    .sync {
      display: flex;
      align-items: center;
      justify-content: center;
      gap: var(--space-4);
      margin: 0;
      color: var(--v3-text-2);
      font: var(--v3-type-body-s);
      white-space: nowrap;
    }

    .top-links {
      display: flex;
      gap: var(--space-4);
    }

    .top-links a {
      display: grid;
      place-items: center;
      width: var(--space-48);
      height: var(--space-48);
      border-radius: var(--radius-full);
      color: var(--v3-text-1);
    }

    main {
      padding: var(--space-16);
      padding-bottom: calc(var(--space-64) + var(--space-32) + env(safe-area-inset-bottom, 0px));
    }
  }
</style>
