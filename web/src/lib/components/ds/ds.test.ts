import { render } from "svelte/server";
import { expect, it } from "vitest";
import AmountText from "./AmountText.svelte";
import Switch from "./Switch.svelte";

it("AmountText exposes the spoken amount", () => {
  const { body } = render(AmountText, { props: { amountMinor: 124950, tone: "debit", size: "m", signed: true } });
  expect(body).toContain('aria-label="Debit ₹1,249.50"');
  expect(body).toContain("−₹1,249");
});

it("Switch is a real switch", () => {
  const { body } = render(Switch, { props: { checked: true, label: "Due reminders" } });
  expect(body).toContain('role="switch"');
  expect(body).toContain('aria-checked="true"');
});
