export type ThemeMode = "system" | "light" | "dark";

function rootRules(): { base: CSSStyleDeclaration | null; dark: CSSStyleDeclaration | null } {
  let base: CSSStyleDeclaration | null = null;
  let dark: CSSStyleDeclaration | null = null;
  for (const sheet of Array.from(document.styleSheets)) {
    for (const rule of Array.from(sheet.cssRules)) {
      if (rule instanceof CSSStyleRule && rule.selectorText === ":root" && rule.style.getPropertyValue("--c-surface-canvas") !== "") {
        base = rule.style;
      }
      if (rule instanceof CSSMediaRule && rule.conditionText.includes("prefers-color-scheme: dark")) {
        const inner: CSSRule | undefined = Array.from(rule.cssRules).find(
          (r: CSSRule): boolean => r instanceof CSSStyleRule && r.selectorText === ":root",
        );
        dark = inner instanceof CSSStyleRule ? inner.style : dark;
      }
    }
  }
  return { base, dark };
}

export function applyTheme(mode: ThemeMode): void {
  const { base, dark } = rootRules();
  const root: CSSStyleDeclaration = document.documentElement.style;
  if (base === null || dark === null) return;
  for (const name of Array.from(dark)) {
    if (mode === "system") root.removeProperty(name);
    else root.setProperty(name, (mode === "dark" ? dark : base).getPropertyValue(name));
  }
  root.colorScheme = mode === "system" ? "" : mode;
}
