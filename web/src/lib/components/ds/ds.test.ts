import { render } from "svelte/server";
import { expect, it } from "vitest";
import AmountText from "./AmountText.svelte";
import BudgetBar from "./BudgetBar.svelte";
import Switch from "./Switch.svelte";

it("AmountText exposes the spoken amount", () => {
  const { body } = render(AmountText, { props: { amountMinor: 124950, tone: "debit", size: "m", signed: true } });
  expect(body).toContain('aria-label="Debit ₹1,249.50"');
  expect(body).toContain("−₹1,249");
});

it("BudgetBar over state keeps the fill background off the footer", () => {
  const { body } = render(BudgetBar, {
    props: { categoryId: "transport", label: "Transport", spentMinor: 368500, capMinor: 300000 },
  });
  const foot = body.match(/<p class="([^"]*)"/);
  expect(foot).not.toBeNull();
  const classes: string[] = foot![1].split(/\s+/);
  expect(classes).toContain("foot");
  expect(classes).toContain("over");
  expect(classes).not.toContain("fill-over");
  expect(classes).not.toContain("fill-near");
  expect(classes).not.toContain("fill-under");
});

it("Switch is a real switch", () => {
  const { body } = render(Switch, { props: { checked: true, label: "Due reminders" } });
  expect(body).toContain('role="switch"');
  expect(body).toContain('aria-checked="true"');
});
