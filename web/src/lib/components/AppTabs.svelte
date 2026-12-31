<script lang="ts">
  import { hrefFor, type NavSection } from "../router";
  import Icon from "./ds/Icon.svelte";
  import type { IconName } from "./ds/icons";

  type Props = {
    active: NavSection | null;
    inboxCount: number;
    onaddspend: () => void;
  };

  let { active, inboxCount, onaddspend }: Props = $props();

  const tabs: readonly { section: NavSection; label: string; icon: IconName; href: string }[] = [
    { section: "home", label: "Home", icon: "home", href: hrefFor({ name: "overview" }) },
    { section: "inbox", label: "Inbox", icon: "inbox", href: hrefFor({ name: "inbox" }) },
    { section: "spends", label: "Spends", icon: "receipt", href: hrefFor({ name: "ledger" }) },
    { section: "accounts", label: "Accounts", icon: "credit-card", href: hrefFor({ name: "cards" }) },
  ];
</script>

<nav class="tabs" aria-label="Main">
  {#each tabs as tab (tab.section)}
    <a href={tab.href} class:active={active === tab.section} aria-current={active === tab.section ? "page" : undefined}>
      <Icon name={tab.icon} size="sm" />
      <span>{tab.label}{#if tab.section === "inbox" && inboxCount > 0} <span class="badge" aria-label="{inboxCount} to check">{inboxCount}</span>{/if}</span>
    </a>
  {/each}
  <button type="button" class="add" aria-label="Add a spend" onclick={onaddspend}>
    <Icon name="plus" size="sm" />
  </button>
</nav>

<style>
  .tabs {
    position: fixed;
    right: 0;
    bottom: 0;
    left: 0;
    z-index: 40;
    display: none;
    align-items: center;
    gap: var(--space-4);
    padding: var(--space-8) var(--space-12) max(var(--space-8), env(safe-area-inset-bottom, 0px));
    border-top: 1px solid var(--v3-line-soft);
    background: var(--v3-surface-1);
    color: var(--v3-text-2);
  }

  a {
    display: grid;
    flex: 1;
    justify-items: center;
    gap: var(--space-2);
    min-height: var(--space-48);
    padding: var(--space-4) 0;
    border-radius: var(--radius-md);
    color: inherit;
    font: var(--v3-type-label-s);
    text-decoration: none;
  }

  .badge {
    padding: 0 var(--space-6);
    border-radius: var(--radius-full);
    background: var(--v3-state-attention-bg);
    color: var(--v3-state-attention);
  }

  a.active {
    color: var(--v3-text-1);
  }

  a:focus-visible,
  .add:focus-visible {
    outline: 2px solid var(--c-focus-ring);
    outline-offset: 2px;
  }

  .add {
    display: grid;
    place-items: center;
    width: var(--space-48);
    height: var(--space-48);
    border: 0;
    border-radius: var(--radius-full);
    background: var(--v3-action-fill);
    color: var(--v3-action-on);
    cursor: pointer;
  }

  @media (max-width: 899px) {
    .tabs {
      display: flex;
    }
  }
</style>
