import { readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";

const here: string = dirname(fileURLToPath(import.meta.url));
const css: string = readFileSync(resolve(here, "app.css"), "utf8");

// The first dark block holds the existing --p-/--c- palette; the v3 dark overrides come after it.
const firstDark: number = css.indexOf("@media (prefers-color-scheme: dark)");
const secondDark: number = css.indexOf("@media (prefers-color-scheme: dark)", firstDark + 1);
const lightBlock: string = css.slice(0, firstDark);
const darkBlock: string = css.slice(secondDark);

function colours(block: string): Map<string, string> {
  return new Map([...block.matchAll(/--(v3-[a-z0-9-]+):\s*(#[0-9a-fA-F]{6,8});/g)].map((m) => [m[1], m[2].toLowerCase()]));
}

const light: Map<string, string> = colours(lightBlock);
const dark: Map<string, string> = new Map([...light, ...colours(darkBlock)]);

function luminance(hex: string): number {
  const n: number = parseInt(hex.slice(1, 7), 16);
  const lin = (c: number): number => {
    const s: number = c / 255;
    return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * lin((n >> 16) & 255) + 0.7152 * lin((n >> 8) & 255) + 0.0722 * lin(n & 255);
}

function contrast(fg: string, bg: string): number {
  const [a, b] = [luminance(fg), luminance(bg)].sort((x, y) => y - x);
  return (a + 0.05) / (b + 0.05);
}

// Text and state pairs the v3 screens put on each other. Each must reach WCAG AA (4.5:1), except where
// noted: the Figma ink card (#3f7de0 in dark) gives white only 4.0:1, so its name is held to 3:1 (large text)
// until the design is adjusted. Flagged in the PR; the tile label is repeated in the account lists.
const pairs: [string, string, number][] = [
  ["v3-text-1", "v3-bg-base", 4.5],
  ["v3-text-2", "v3-surface-1", 4.5],
  ["v3-text-3", "v3-surface-1", 4.5],
  ["v3-text-1", "v3-surface-3", 4.5],
  ["v3-state-positive", "v3-surface-1", 4.5],
  ["v3-state-over", "v3-state-over-bg", 4.5],
  ["v3-state-attention", "v3-state-attention-bg", 4.5],
  ["v3-action-on", "v3-action-fill", 4.5],
  ["v3-on-card-1", "v3-card-ink", 3],
  ["v3-on-card-ink", "v3-card-paper", 4.5],
];

describe("v3 colour tokens", () => {
  it.each([
    ["light", light],
    ["dark", dark],
  ])("defines every v3 colour in %s mode", (_mode, tokens) => {
    expect(tokens.size).toBeGreaterThanOrEqual(33);
    for (const [name, value] of tokens) {
      expect(value, name).toMatch(/^#[0-9a-f]{6,8}$/);
    }
  });

  it.each([
    ["light", light],
    ["dark", dark],
  ])("keeps text and state pairs at WCAG AA in %s mode", (_mode, tokens) => {
    for (const [fg, bg, min] of pairs) {
      const ratio: number = contrast(tokens.get(fg)!, tokens.get(bg)!);
      expect(ratio, `${fg} on ${bg}`).toBeGreaterThanOrEqual(min);
    }
  });
});
