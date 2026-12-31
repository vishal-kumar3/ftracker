<script lang="ts">
  import { ledger } from "../store/ledger.svelte";
  import Button from "./ds/Button.svelte";
  import PageHeader from "./ds/PageHeader.svelte";
</script>

<PageHeader title="Settings" sub="This browser only shows your data. Phone settings stay on the phone." />

<section class="panel" aria-labelledby="phone-only">
  <h2 id="phone-only">Only on your phone</h2>
  <p>Android does not let this browser change these, so do them on the phone:</p>
  <ul>
    <li><strong>Notification access</strong>: Settings, then Notification access. Ftracker reads bank alerts so they can reach your Inbox.</li>
    <li><strong>Battery optimisation</strong>: turn it off for Ftracker so capture keeps running.</li>
    <li><strong>Sync Mode and PIN</strong>: open Ftracker, then Start sharing. A new PIN is made each time.</li>
  </ul>
</section>

<section class="panel" aria-labelledby="this-browser">
  <h2 id="this-browser">This browser</h2>
  <p>Nothing is kept here except the phone address. The PIN is never saved.</p>
  <div class="actions">
    <Button variant="secondary" size="m" onclick={() => ledger.clearSession()}>Disconnect</Button>
  </div>
</section>

<style>
  .panel {
    display: grid;
    gap: var(--space-12);
    margin-top: var(--space-24);
    padding: var(--space-20) var(--space-24);
    border: 1px solid var(--v3-line-soft);
    border-radius: var(--radius-xl);
    background: var(--v3-surface-1);
    color: var(--v3-text-1);
  }

  h2 {
    margin: 0;
    font: var(--v3-type-title-m);
    letter-spacing: var(--v3-track-title-m);
  }

  p,
  li {
    margin: 0;
    color: var(--v3-text-2);
    font: var(--v3-type-body-m);
  }

  ul {
    display: grid;
    gap: var(--space-8);
    margin: 0;
    padding-left: var(--space-20);
  }

  .actions {
    display: flex;
    justify-content: flex-start;
  }
</style>
