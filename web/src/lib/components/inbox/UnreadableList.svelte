<script lang="ts">
  import type { UnreadableAlert } from "../../api/parity/alerts";
  import { formatOccurredAt } from "../../format/money";
  import { inbox } from "../../inbox/inbox.svelte";
  import { ledger } from "../../store/ledger.svelte";
  import Button from "../ds/Button.svelte";
  import EmptyPanel from "../ds/EmptyPanel.svelte";

  async function copy(alert: UnreadableAlert): Promise<void> {
    try {
      await navigator.clipboard.writeText(alert.text);
      ledger.showToast({ message: "Copied the bank message." });
    } catch {
      ledger.showToast({ message: "Could not copy. Select the text and copy it by hand." });
    }
  }
</script>

<section class="unreadable" aria-label="Alerts we could not read">
  <header class="head">
    <p class="text-body-m">
      We could not read these bank alerts. Teach a format once, or set an alert aside if it is not a spend.
    </p>
    <Button variant="secondary" size="m" onclick={() => void inbox.reparse()}>Check alerts again</Button>
  </header>

  {#if inbox.alerts.length === 0}
    <EmptyPanel kind="inboxZero" title="Nothing to teach" body="Every bank alert we have was read." />
  {:else}
    <ul class="cards">
      {#each inbox.alerts as alert (alert.alertId)}
        <li class="card">
          <p class="text-label-m">
            {alert.sourceBankCode ?? "Bank alert"} · {formatOccurredAt(alert.postedAtEpochMs)}
          </p>
          <p class="text-body-m message">{alert.text}</p>
          <p class="text-body-s">
            {#if alert.isTeachable}
              Teach it: tap the amount and the direction.
            {:else if alert.blockedReason === "foreign_amount"}
              Foreign amount. We cannot teach this one yet.
            {:else}
              This one cannot be taught. Set it aside, or check it on your phone.
            {/if}
          </p>
          <div class="actions">
            <Button variant="primary" size="m" disabled={!alert.isTeachable} onclick={() => inbox.open({ kind: "teach", alert })}>
              Teach the parser
            </Button>
            <Button variant="secondary" size="m" onclick={() => void inbox.dismissUnreadable(alert)}>Not a spend</Button>
            <Button variant="ghost" size="m" onclick={() => void copy(alert)}>Copy message</Button>
          </div>
        </li>
      {/each}
    </ul>
  {/if}
</section>

<style>
  .unreadable {
    display: grid;
    gap: var(--space-16);
  }

  .head {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-12);
    align-items: center;
    justify-content: space-between;
  }

  .head p,
  .card p {
    margin: 0;
  }

  .cards {
    display: grid;
    gap: var(--space-12);
    margin: 0;
    padding: 0;
    list-style: none;
  }

  .card {
    display: grid;
    gap: var(--space-8);
    padding: var(--space-16) var(--space-20);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--comp-radius-card);
    background: var(--v3-surface-1);
  }

  .message {
    overflow-wrap: anywhere;
    color: var(--v3-text-2);
  }

  .actions {
    display: flex;
    flex-wrap: wrap;
    gap: var(--space-8);
  }
</style>
