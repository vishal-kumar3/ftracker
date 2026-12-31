import { readFileSync } from "node:fs";
import { compile } from "svelte/compiler";
import { render } from "svelte/server";
import { expect, it } from "vitest";
import AmountText from "./AmountText.svelte";
import BudgetBar from "./BudgetBar.svelte";
import CategoryKey from "./CategoryKey.svelte";
import Segmented from "./Segmented.svelte";
import Switch from "./Switch.svelte";
import SpendRow from "./SpendRow.svelte";
import TriageCard from "./TriageCard.svelte";

function backgroundSelectors(css: string): string[] {
  const found: string[] = [];
  scan(css, found);
  return found;
}

function scan(source: string, into: string[]): void {
  let i = 0;
  while (i < source.length) {
    while (i < source.length && /\s/.test(source[i] ?? "")) i += 1;
    if (i >= source.length) return;
    const open = source.indexOf("{", i);
    if (open < 0) return;
    const head = source.slice(i, open).trim();
    const close = matchingBrace(source, open);
    const body = source.slice(open + 1, close);
    if (head.startsWith("@keyframes")) {
      i = close + 1;
      continue;
    }
    if (head.startsWith("@") || body.includes("{")) scan(body, into);
    else if (/background\s*:/.test(body)) into.push(head);
    i = close + 1;
  }
}

function matchingBrace(source: string, open: number): number {
  let depth = 0;
  for (let i = open; i < source.length; i += 1) {
    if (source[i] === "{") depth += 1;
    else if (source[i] === "}") {
      depth -= 1;
      if (depth === 0) return i;
    }
  }
  throw new Error("unbalanced CSS");
}

function classNames(selector: string): string[] {
  return [...selector.matchAll(/\.([A-Za-z0-9_-]+)/g)].map((match) => match[1] ?? "");
}

it("AmountText exposes the spoken amount", () => {
  const { body } = render(AmountText, { props: { amountMinor: 124950, tone: "debit", size: "m", signed: true } });
  expect(body).toContain('aria-label="Debit ₹1,249.50"');
  expect(body).toContain("−₹1,249");
});

it("BudgetBar over state keeps the fill background off the footer", () => {
  const source = readFileSync(new URL("./BudgetBar.svelte", import.meta.url), "utf8");
  const compiled = compile(source, { filename: "BudgetBar.svelte", css: "external" });
  const selectors = backgroundSelectors(compiled.css?.code ?? "");
  const bareOver = selectors.filter((selector) => classNames(selector).includes("over"));
  expect(bareOver).toEqual([]);
  expect(selectors.some((selector) => classNames(selector).includes("fill-over"))).toBe(true);

  const { body } = render(BudgetBar, {
    props: { categoryId: "transport", label: "Transport", spentMinor: 368500, capMinor: 300000 },
  });
  const spans = [...body.matchAll(/<span class="([^"]*)"/g)].map((match) => match[1].split(/\s+/));
  const fill = spans.find((classes) => classes.includes("fill"));
  expect(fill).toContain("fill-over");
  const foot = body.match(/<p class="([^"]*)"/);
  expect(foot).not.toBeNull();
  const classes: string[] = foot![1].split(/\s+/);
  expect(classes).toContain("foot");
  expect(classes).toContain("over");
  expect(classes).not.toContain("fill-over");
  expect(classes).not.toContain("fill-near");
  expect(classes).not.toContain("fill-under");
});

it("TriageCard credit pill follows the merchant heading", () => {
  const { body } = render(TriageCard, {
    props: {
      kind: "credit",
      bankCode: "HDFC",
      accountLabel: "HDFC ••4417",
      timeLabel: "2 Apr, 9:00 am",
      amountMinor: 240040,
      merchant: "Salary",
      meta: "Credit",
      creditPillText: "Income · not spend",
    },
  });
  const merchantAt: number = body.indexOf(">Salary<");
  const pillAt: number = body.indexOf("Income · not spend");
  expect(merchantAt).toBeGreaterThan(-1);
  expect(pillAt).toBeGreaterThan(merchantAt);
});

it("TriageCard credit with no pill text renders no pill", () => {
  const { body } = render(TriageCard, {
    props: {
      kind: "credit",
      bankCode: "HDFC",
      accountLabel: "HDFC ••4417",
      timeLabel: "2 Apr, 9:00 am",
      amountMinor: 240040,
      merchant: "Salary",
      meta: "Credit",
    },
  });
  expect(body).not.toContain('class="pill');
});

it("Switch is a real switch", () => {
  const { body } = render(Switch, { props: { checked: true, label: "Due reminders" } });
  expect(body).toContain('role="switch"');
  expect(body).toContain('aria-checked="true"');
});

it("SpendRow shows a credit with a plus sign, not colour alone", () => {
  const props = { merchant: "Amazon refund", sub: "27 Dec, Shopping", categoryId: "shopping", amountMinor: 89900 };
  expect(render(SpendRow, { props: { ...props, flow: "in" } }).body).toContain("+₹899");
  expect(render(SpendRow, { props: { ...props, flow: "out" } }).body).not.toContain("+₹");
});

it("Segmented marks exactly one tab as selected", () => {
  const options = [
    { value: "budgets", label: "Budgets" },
    { value: "rules", label: "Rules" },
  ];
  const { body } = render(Segmented, { props: { label: "Organise sections", options, value: "rules", onchange: () => {} } });
  expect(body.match(/aria-selected="true"/g)).toHaveLength(1);
  expect(body).toContain('id="organise-sections-rules"');
});

it("CategoryKey shows a custom emoji instead of the icon", () => {
  const props = { categoryId: "gym", label: "Gym", state: "default" as const, onselect: () => {} };
  const withEmoji = render(CategoryKey, { props: { ...props, emoji: "🏋️" } }).body;
  expect(withEmoji).toContain("🏋️");
  expect(withEmoji).not.toContain("<svg");
  expect(render(CategoryKey, { props }).body).toContain("<svg");
});
