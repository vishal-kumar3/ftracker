<script lang="ts">
  import { formatClockTime } from "../format/money";
  import { hrefFor, type NavSection } from "../router";
  import Button from "./ds/Button.svelte";
  import Icon from "./ds/Icon.svelte";
  import type { IconName } from "./ds/icons";

  type Props = {
    active: NavSection | null;
    inboxCount: number;
    uncategorisedCount: number;
    lastSyncedAtEpochMs: number | null;
    unreachable: boolean;
    refreshing: boolean;
    onrefresh: () => void;
    ondisconnect: () => void;
    onaddspend: () => void;
  };

  let {
    active,
    inboxCount,
    uncategorisedCount,
    lastSyncedAtEpochMs,
    unreachable,
    refreshing,
    onrefresh,
    ondisconnect,
    onaddspend,
  }: Props = $props();

  type Item = { section: NavSection; label: string; icon: IconName; badge: number; badgeText?: string };

  const items: readonly Item[] = $derived([
    { section: "home", label: "Home", icon: "home", badge: 0 },
    { section: "inbox", label: "Inbox", icon: "inbox", badge: inboxCount, badgeText: "to check" },
    { section: "spends", label: "Spends", icon: "receipt", badge: uncategorisedCount, badgeText: "to categorise" },
    { section: "accounts", label: "Accounts", icon: "credit-card", badge: 0 },
    { section: "organise", label: "Organise", icon: "sliders-horizontal", badge: 0 },
    { section: "settings", label: "Settings", icon: "settings-2", badge: 0 },
  ]);

  const hrefs: Record<NavSection, string> = {
    home: hrefFor({ name: "overview" }),
    inbox: hrefFor({ name: "inbox" }),
    spends: hrefFor({ name: "ledger" }),
    accounts: hrefFor({ name: "cards" }),
    organise: hrefFor({ name: "organise", tab: "budgets" }),
    settings: hrefFor({ name: "settings" }),
  };
</script>

<aside class="rail" aria-label="App navigation">
  <p class="brand">Ftracker</p>
  <nav aria-label="Primary">
    {#each items as item (item.section)}
      <a href={hrefs[item.section]} class="item" class:active={active === item.section} aria-current={active === item.section ? "page" : undefined}>
        <Icon name={item.icon} size="sm" />
        <span class="label">{item.label}</span>
        {#if item.badge > 0}<span class="badge" aria-label="{item.badge} {item.badgeText}">{item.badge}</span>{/if}
      </a>
    {/each}
  </nav>

  <div class="foot">
    <Button variant="primary" size="l" icon="plus" onclick={onaddspend}>Add a spend</Button>
    <div class="phone" class:unreachable>
      <p class="status">
        <Icon name={unreachable ? "wifi-off" : "monitor-smartphone"} size="xs" />
        {unreachable ? "Phone not answering" : "Phone connected"}
      </p>
      {#if lastSyncedAtEpochMs !== null}
        <p class="note">
          {unreachable ? "Last synced" : "Synced"} {formatClockTime(lastSyncedAtEpochMs)}. Nothing is kept in this browser.
        </p>
      {/if}
      <div class="links">
        <button type="button" onclick={onrefresh} disabled={refreshing}>
          {refreshing ? "Refreshing…" : unreachable ? "Try again" : "Refresh"}
        </button>
        <button type="button" onclick={ondisconnect}>Disconnect</button>
      </div>
    </div>
  </div>
</aside>

<style>
  .rail {
    position: sticky;
    top: 0;
    display: flex;
    flex-direction: column;
    gap: var(--space-24);
    height: 100vh;
    padding: var(--space-24) var(--space-16);
    border-right: 1px solid var(--v3-line-soft);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
  }

  .brand {
    margin: 0 var(--space-12);
    font: var(--v3-type-title-l);
    letter-spacing: var(--v3-track-title-l);
  }

  nav {
    display: grid;
    gap: var(--space-4);
  }

  .item {
    display: flex;
    align-items: center;
    gap: var(--space-12);
    min-height: var(--space-48);
    padding: 0 var(--space-12);
    border-radius: var(--radius-md);
    color: var(--v3-text-2);
    font: var(--v3-type-body-l);
    letter-spacing: var(--v3-track-body-l);
    text-decoration: none;
  }

  .item:hover {
    background: var(--v3-surface-2);
    color: var(--v3-text-1);
  }

  .item.active {
    background: var(--v3-surface-3);
    color: var(--v3-text-1);
  }

  .item:focus-visible {
    outline: 2px solid var(--c-focus-ring);
    outline-offset: 2px;
  }

  .label {
    flex: 1;
  }

  .badge {
    min-width: var(--space-24);
    padding: 0 var(--space-8);
    border-radius: var(--radius-full);
    background: var(--v3-state-attention-bg);
    color: var(--v3-state-attention);
    font: var(--v3-type-label-s);
    text-align: center;
  }

  .foot {
    display: grid;
    gap: var(--space-16);
    margin-top: auto;
  }

  .phone {
    display: grid;
    gap: var(--space-8);
    padding: var(--space-16);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-lg);
    background: var(--v3-surface-2);
  }

  .phone.unreachable {
    background: var(--v3-state-attention-bg);
  }

  .status {
    display: flex;
    align-items: center;
    gap: var(--space-8);
    margin: 0;
    font: var(--v3-type-label-m);
  }

  .note {
    margin: 0;
    color: var(--v3-text-2);
    font: var(--v3-type-body-s);
  }

  .links {
    display: flex;
    gap: var(--space-16);
  }

  .links button {
    min-height: var(--space-40);
    padding: 0;
    border: 0;
    background: none;
    color: var(--v3-text-1);
    font: var(--v3-type-label-m);
    text-decoration: underline;
    cursor: pointer;
  }

  .links button:disabled {
    opacity: 0.6;
    cursor: progress;
  }

  @media (max-width: 899px) {
    .rail {
      display: none;
    }
  }
</style>
