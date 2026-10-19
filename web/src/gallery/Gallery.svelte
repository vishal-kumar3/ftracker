<script lang="ts">
  import AccountTile from "../lib/components/ds/AccountTile.svelte";
  import AmountText from "../lib/components/ds/AmountText.svelte";
  import BankMark from "../lib/components/ds/BankMark.svelte";
  import BudgetBar from "../lib/components/ds/BudgetBar.svelte";
  import Button from "../lib/components/ds/Button.svelte";
  import CategoryChip from "../lib/components/ds/CategoryChip.svelte";
  import CategoryKey from "../lib/components/ds/CategoryKey.svelte";
  import EmptyPanel from "../lib/components/ds/EmptyPanel.svelte";
  import Field from "../lib/components/ds/Field.svelte";
  import FilterChip from "../lib/components/ds/FilterChip.svelte";
  import ListRow from "../lib/components/ds/ListRow.svelte";
  import Pill from "../lib/components/ds/Pill.svelte";
  import SheetHeader from "../lib/components/ds/SheetHeader.svelte";
  import Switch from "../lib/components/ds/Switch.svelte";
  import ToastHost from "../lib/components/ds/ToastHost.svelte";
  import TriageCard from "../lib/components/ds/TriageCard.svelte";
  import TxnRow from "../lib/components/ds/TxnRow.svelte";
  import { toasts } from "../lib/components/ds/toast.svelte";
  import { applyTheme, type ThemeMode } from "./theme";

  const tones = ["debit", "credit", "neutral", "overdue"] as const;
  const sizes = ["hero", "l", "m", "s"] as const;
  const banks = ["HDFC", "ICICI", "AXIS", "SBI", "KOTAK", "SLICE", "CASH", null, "YES"] as const;
  const cats: readonly (readonly [string | null, string])[] = [
    ["dining", "Dining"],
    ["groceries", "Groceries"],
    ["transport", "Transport"],
    ["shopping", "Shopping"],
    ["bills", "Bills"],
    ["health", "Health"],
    ["entertainment", "Entertainment"],
    ["transfer", "Transfer"],
    ["income", "Income"],
    ["other", "Other"],
    ["refund", "Refund"],
    ["cashback", "Cashback"],
    ["repayment", "Repayment"],
    [null, "Uncategorised"],
  ];
  const keys: readonly (readonly [string, string])[] = [
    ["dining", "Dining"],
    ["groceries", "Groceries"],
    ["transport", "Transport"],
    ["shopping", "Shopping"],
    ["bills", "Bills"],
    ["health", "Health"],
    ["entertainment", "Entertainment"],
    ["transfer", "Transfer"],
  ];

  let mode = $state<ThemeMode>("system");
  let amount = $state("1249.50");
  let reminders = $state(true);
  let filterOpen = $state(false);
  let monthOn = $state(true);
  let chip = $state("dining");
  let keyState = $state<Record<string, "default" | "suggested" | "selected">>({
    dining: "suggested",
    groceries: "selected",
  });
  let lastKey = $state("none");
  let merchantName = $state("");
  let alertOpen = $state(false);
  let dueReminders = $state(false);
  let merchantNote = $state("none");
  let loading = $state(false);

  function setMode(next: ThemeMode): void {
    mode = next;
    applyTheme(next);
  }

  function selectKey(id: string): void {
    const next: Record<string, "default" | "suggested" | "selected"> = { ...keyState };
    for (const key of Object.keys(next)) {
      if (key !== id && next[key] === "selected") next[key] = "default";
    }
    next[id] = "selected";
    keyState = next;
  }

  function onKeys(event: KeyboardEvent): void {
    const index: number = Number(event.key) - 1;
    const row = keys[index];
    if (row === undefined) return;
    event.preventDefault();
    lastKey = event.key;
    selectKey(row[0]);
  }
</script>

<div class="page">
  <header class="top">
    <h1 class="text-title-l">Components</h1>
    <fieldset>
      <legend class="text-label-m">Theme</legend>
      {#each ["system", "light", "dark"] as const as option}
        <label class="text-label-m">
          <input type="radio" name="theme" value={option} checked={mode === option} onchange={() => setMode(option)} />
          {option}
        </label>
      {/each}
    </fieldset>
  </header>

  <section>
    <h2 class="text-title-m">Button</h2>
    <div class="row">
      {#each ["primary", "secondary", "tonal", "ghost", "danger"] as const as variant}
        <Button {variant} onclick={() => (loading = !loading)}>{variant}</Button>
        <Button {variant} size="m">{variant} M</Button>
        <Button {variant} disabled>{variant} off</Button>
        <Button {variant} loading={variant === "primary" && loading} icon="plus">{variant} wait</Button>
      {/each}
    </div>
  </section>

  <section>
    <h2 class="text-title-m">Category chip</h2>
    <div class="row">
      {#each cats as [id, label]}
        <CategoryChip categoryId={id} {label} selected={chip === (id ?? "none")} onclick={() => (chip = id ?? "none")} />
      {/each}
      <CategoryChip categoryId="dining" label="Dining" />
    </div>
  </section>

  <section>
    <h2 class="text-title-m">Category key</h2>
    <!-- svelte-ignore a11y_no_noninteractive_element_interactions -->
    <div class="row" role="group" aria-label="Category shortcuts" onkeydown={onKeys} tabindex="-1">
      {#each keys as [id, label], index}
        <CategoryKey
          categoryId={id}
          {label}
          shortcut={index + 1}
          state={keyState[id] ?? "default"}
          onselect={() => selectKey(id)}
        />
      {/each}
    </div>
    <p class="text-body-s">Last number key: {lastKey}</p>
  </section>

  <section>
    <h2 class="text-title-m">Status pill</h2>
    <div class="row">
      {#each ["neutral", "accent", "credit", "warning", "overdue", "duplicate"] as const as tone}
        <Pill {tone} label={tone} />
      {/each}
    </div>
  </section>

  <section>
    <h2 class="text-title-m">Amount</h2>
    {#each tones as tone}
      <div class="row">
        {#each sizes as size}
          <AmountText amountMinor={124950} {tone} {size} signed />
        {/each}
        <AmountText amountMinor={124950} {tone} size="m" signed struck />
      </div>
    {/each}
  </section>

  <section>
    <h2 class="text-title-m">Input</h2>
    <Field label="Amount" bind:value={amount} prefix="₹" helper="Paise included" inputmode="decimal" />
    <Field label="Merchant" value="Zomato" error="Enter a merchant name" />
  </section>

  <section>
    <h2 class="text-title-m">Switch</h2>
    <Switch bind:checked={reminders} label="Due reminders" labelVisible />
    <Switch checked={false} label="Hidden label" />
    <Switch checked={true} label="Disabled" disabled />
  </section>

  <section>
    <h2 class="text-title-m">Filter chip</h2>
    <div class="row">
      <FilterChip label="This month" dropdown expanded={filterOpen} onclick={() => (filterOpen = !filterOpen)} />
      <FilterChip label="Dining" selected={monthOn} onclick={() => (monthOn = !monthOn)} />
      <FilterChip label="Cards" selected={false} onclick={() => {}} />
    </div>
  </section>

  <section>
    <h2 class="text-title-m">Bank mark</h2>
    <div class="row">
      {#each banks as code}
        {#each ["sm", "md", "lg"] as const as size}
          <BankMark bankCode={code} {size} />
          <span class="text-body-s">{code ?? "unknown"}</span>
        {/each}
      {/each}
    </div>
  </section>

  <section>
    <h2 class="text-title-m">Transaction row</h2>
    <TxnRow kind="default" merchant="Zomato" meta="AXIS ••1234" amountMinor={124950} categoryId="dining" categoryLabel="Dining" onopen={() => {}} />
    <TxnRow kind="default" merchant="Corner store" meta="Cash" amountMinor={4500} categoryId={null} categoryLabel="Uncategorised" onopen={() => {}} />
    <TxnRow kind="credit" merchant="Salary" meta="HDFC ••4417" amountMinor={240040} categoryId="income" categoryLabel="Income" onopen={() => {}} />
    <TxnRow kind="refund" merchant="Swiggy" meta="AXIS ••1234" amountMinor={18900} categoryId="refund" categoryLabel="Refund" onopen={() => {}} />
    <TxnRow kind="duplicate" merchant="Zomato" meta="AXIS ••1234" amountMinor={124950} categoryId="dining" categoryLabel="Dining" onopen={() => {}} />
    <TxnRow kind="unknown" merchant="UPI payment" meta="AXIS ••1234" amountMinor={49900} categoryId={null} categoryLabel="Uncategorised" onopen={() => {}} onaddmerchant={() => (merchantNote = "opened")} />
    <p class="text-body-s">Add merchant: {merchantNote}</p>
    <TxnRow kind="pending" merchant="UPI payment" meta="Needs a category" amountMinor={32000} categoryId={null} categoryLabel="Uncategorised" onopen={() => {}} />
  </section>

  <section>
    <h2 class="text-title-m">Triage card</h2>
    <TriageCard
      kind="default"
      bankCode="AXIS"
      accountLabel="AXIS ••1234"
      timeLabel="12 Apr, 8:41 pm"
      amountMinor={124950}
      merchant="Zomato"
      meta="UPI · dining"
      rawAlert="INR 1249.50 spent at Zomato via UPI"
      alertSource="Sample alert"
      bind:alertExpanded={alertOpen}
    >
      {#snippet actions()}
        <Button>Approve</Button>
        <Button variant="secondary">Discard</Button>
      {/snippet}
    </TriageCard>
    <TriageCard kind="duplicate" bankCode="AXIS" accountLabel="AXIS ••1234" timeLabel="12 Apr, 8:41 pm" amountMinor={124950} merchant="Zomato" meta="Same amount" duplicateBody="A reviewed Zomato spend for ₹1,249.50 is already on this card." onkeepboth={() => {}} ondiscardduplicate={() => {}} />
    <TriageCard kind="credit" bankCode="HDFC" accountLabel="HDFC Card ••4417" timeLabel="2 Apr, 9:00 am" amountMinor={240040} merchant="Salary" meta="Credit" creditPillText="Income · not spend" />
    <TriageCard kind="unknown" bankCode={null} accountLabel="AXIS ••1234" timeLabel="Today, 1:05 pm" amountMinor={49900} merchant="UPI payment" meta="No merchant" bind:merchantName />
  </section>

  <section>
    <h2 class="text-title-m">Account tile</h2>
    <div class="grid">
      <AccountTile state="upcoming" bankCode="HDFC" name="HDFC Card ••4417" subtitle="Statement" statusText="Upcoming" dueMinor={13633200} minLine="Min due ₹3,500.00" usedMinor={412000} limitMinor={600000} onmarkpaid={() => {}} ondetails={() => {}} />
      <AccountTile state="dueSoon" bankCode="AXIS" name="AXIS ••1234" subtitle="Due 12 Apr" statusText="Due soon" dueMinor={842000} usedMinor={844900} limitMinor={1000000} onmarkpaid={() => {}} ondetails={() => {}} />
      <AccountTile state="overdue" bankCode="KOTAK" name="Kotak ••9090" subtitle="Past due" statusText="Overdue" dueMinor={34900} usedMinor={368500} limitMinor={300000} onmarkpaid={() => {}} ondetails={() => {}} />
      <AccountTile state="paid" bankCode="SBI" name="SBI ••2201" subtitle="Paid 2 Apr" statusText="Paid" dueMinor={500000} usedMinor={100000} limitMinor={200000} onundopaid={() => {}} />
      <AccountTile state="needsLimit" bankCode="SLICE" name="Slice ••1008" subtitle="No limit yet" statusText="Needs limit" dueMinor={0} usedMinor={0} limitMinor={null} onaddlimit={() => {}} ondetails={() => {}} />
    </div>
  </section>

  <section>
    <h2 class="text-title-m">Budget bar</h2>
    <BudgetBar categoryId="dining" label="Dining" spentMinor={412000} capMinor={600000} pacePercent={55} caption="22 days to go" />
    <BudgetBar categoryId="shopping" label="Shopping" spentMinor={8450} capMinor={10000} />
    <BudgetBar categoryId="transport" label="Transport" spentMinor={368500} capMinor={300000} pacePercent={70} />
  </section>

  <section>
    <h2 class="text-title-m">Toast</h2>
    <div class="row">
      <Button onclick={() => toasts.show({ kind: "undo", message: "Removed Zomato", actionLabel: "Undo", onExpire: () => {} })}>Undo toast</Button>
      <Button variant="secondary" onclick={() => toasts.show({ kind: "success", message: "Category saved" })}>Success toast</Button>
      <Button variant="danger" onclick={() => toasts.show({ kind: "error", message: "Could not save", actionLabel: "Retry", onAction: () => {} })}>Error toast</Button>
    </div>
    <ToastHost />
  </section>

  <section>
    <h2 class="text-title-m">Empty state</h2>
    <EmptyPanel kind="inboxZero" title="Inbox zero" body="Nothing waiting for review." />
    <EmptyPanel kind="noResults" title="No matches" body="No spends match these filters." actionLabel="Clear filters" onaction={() => {}} />
    <EmptyPanel kind="captureOff" title="Capture is off" body="Turn on notification access to catch new spends." actionLabel="Open settings" onaction={() => {}} />
  </section>

  <section>
    <h2 class="text-title-m">Sheet header</h2>
    <SheetHeader title="Filters" titleId="filters-title" onclose={() => {}} />
    <SheetHeader title="Add a spend" titleId="spend-title" handle onclose={() => {}} />
  </section>

  <section>
    <h2 class="text-title-m">List row</h2>
    <ListRow icon="bell" title="Due reminders" subtitle="On the due date" trailing="switch" bind:checked={dueReminders} />
    <ListRow icon="monitor-smartphone" title="Sync Mode" subtitle="Attended LAN session" trailing="chevron" onclick={() => {}} />
    <ListRow icon="target" title="Dining cap" trailing="value" value="₹6,000.00" />
  </section>
</div>

<style>
  .page {
    display: flex;
    flex-direction: column;
    gap: var(--space-32);
    max-width: calc(var(--space-64) * 16);
    margin: 0 auto;
    padding: var(--space-24);
    background: var(--c-surface-canvas);
    color: var(--c-text-primary);
  }
  section, .top { display: flex; flex-direction: column; gap: var(--space-12); }
  h2 { margin: 0; }
  fieldset { display: flex; gap: var(--space-16); border: 1px solid var(--c-border-subtle); border-radius: var(--radius-sm); padding: var(--space-12); }
  .row, .grid { display: flex; flex-wrap: wrap; gap: var(--space-12); align-items: center; }
  .grid { align-items: stretch; }
  .grid > :global(article) { flex: 1 1 calc(var(--space-64) * 4); }
</style>
