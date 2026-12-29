import { readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { describe, expect, it } from "vitest";

const here: string = dirname(fileURLToPath(import.meta.url));
const read = (rel: string): string => readFileSync(resolve(here, rel), "utf8");

type Tokens = Map<string, string>;
type Mode = "light" | "dark";

/** Resolve one-level-at-a-time aliases to a lowercase #rrggbb or #rrggbbaa. Keys use the web form: p-lapis-50. */
function resolveAll(raw: Tokens): Tokens {
  const out: Tokens = new Map();
  const resolveOne = (key: string, depth: number): string => {
    const value: string | undefined = raw.get(key);
    if (value === undefined || depth > 4) {
      throw new Error(`Unresolved token ${key}`);
    }
    return value.startsWith("#") ? value : resolveOne(value, depth + 1);
  };
  for (const key of raw.keys()) {
    out.set(key, resolveOne(key, 0));
  }
  return out;
}

function parseCssBlock(block: string): Tokens {
  const raw: Tokens = new Map();
  for (const m of block.matchAll(/--((?:p|c)-[a-z0-9-]+):\s*(#[0-9a-fA-F]{8}|#[0-9a-fA-F]{6}|var\(--([a-z0-9-]+)\));/g)) {
    raw.set(m[1], (m[3] ?? m[2]).toLowerCase());
  }
  return raw;
}

function androidHex(value: string): string {
  const hex: string = value.toLowerCase();
  if (/^#[0-9a-f]{8}$/.test(hex)) {
    return `#${hex.slice(3)}${hex.slice(1, 3)}`;
  }
  return hex;
}

function parseXml(xml: string): Tokens {
  const raw: Tokens = new Map();
  for (const m of xml.matchAll(/<color name="((?:p|c)_[a-z0-9_]+)">([^<]+)<\/color>/g)) {
    const value: string = m[2].trim();
    const stored: string = value.startsWith("@color/")
      ? value.slice(7).replaceAll("_", "-")
      : androidHex(value);
    raw.set(m[1].replaceAll("_", "-"), stored);
  }
  return raw;
}

const css: string = read("app.css");
const darkStart: number = css.indexOf("@media (prefers-color-scheme: dark)");
const lightCss: Tokens = parseCssBlock(css.slice(0, darkStart));
const darkCssOnly: Tokens = parseCssBlock(css.slice(darkStart));

const androidLight: Tokens = parseXml(read("../../mobile/app/src/main/res/values/colors.xml"));
const androidDarkOnly: Tokens = parseXml(read("../../mobile/app/src/main/res/values-night/colors.xml"));

function merged(base: Tokens, over: Tokens): Tokens {
  return resolveAll(new Map([...base, ...over]));
}

const web: Record<Mode, Tokens> = { light: resolveAll(lightCss), dark: merged(lightCss, darkCssOnly) };
const android: Record<Mode, Tokens> = { light: resolveAll(androidLight), dark: merged(androidLight, androidDarkOnly) };

function channel(c: number): number {
  const s: number = c / 255;
  return s <= 0.03928 ? s / 12.92 : ((s + 0.055) / 1.055) ** 2.4;
}
function luminance(hex: string): number {
  const n: number = parseInt(hex.slice(1), 16);
  return 0.2126 * channel((n >> 16) & 255) + 0.7152 * channel((n >> 8) & 255) + 0.0722 * channel(n & 255);
}
function contrast(fg: string, bg: string): number {
  const [a, b] = [luminance(fg), luminance(bg)].sort((x, y) => y - x);
  return (a + 0.05) / (b + 0.05);
}

// Figma B1 pairs: [foreground, background, light ratio, dark ratio]
const pairs: [string, string, number, number][] = [
  ["text-primary", "surface-canvas", 16.4, 17.2],
  ["text-secondary", "surface-canvas", 7.8, 10.4],
  ["text-tertiary", "surface-raised", 6.3, 6.5],
  ["money-credit", "surface-raised", 6.5, 10.6],
  ["money-debit", "surface-raised", 17.7, 16.0],
  ["status-overdue", "surface-raised", 6.4, 8.6],
  ["accent-default", "surface-canvas", 15.1, 16.2],
  ["text-on-accent", "accent-default", 15.0, 15.1],
  ["accent-on-subtle", "accent-subtle", 13.3, 12.0],
  ["text-on-hero", "surface-hero", 15.0, 14.3],
  ["text-on-hero-muted", "surface-hero", 8.7, 8.6],
  ["status-overdue", "status-overdue-subtle", 5.1, 7.1],
  ["status-warning", "status-warning-subtle", 5.6, 8.0],
  ["status-duplicate", "status-duplicate-subtle", 5.6, 8.0],
  ["cat-dining", "cat-dining-bg", 5.2, 9.4],
  ["cat-transport", "cat-transport-bg", 6.5, 7.4],
];

describe("design tokens", () => {
  it("has 69 primitives and 55 semantic colours per mode", () => {
    for (const mode of ["light", "dark"] as const) {
      for (const platform of [web, android]) {
        const keys: string[] = [...platform[mode].keys()];
        expect(keys.filter((k) => k.startsWith("p-"))).toHaveLength(69);
        expect(keys.filter((k) => k.startsWith("c-"))).toHaveLength(55);
      }
    }
  });

  it.each(["light", "dark"] as const)("web and Android match in %s", (mode) => {
    expect([...web[mode].entries()].sort()).toEqual([...android[mode].entries()].sort());
  });

  it.each(["light", "dark"] as const)("contrast pairs hold in %s", (mode) => {
    for (const [fg, bg, light, dark] of pairs) {
      const ratio: number = contrast(web[mode].get(`c-${fg}`)!, web[mode].get(`c-${bg}`)!);
      expect(ratio, `${fg} on ${bg} (${mode})`).toBeGreaterThanOrEqual(4.5);
      expect(Math.abs(ratio - (mode === "light" ? light : dark)), `${fg} on ${bg} vs Figma`).toBeLessThanOrEqual(0.2);
    }
  });
});
