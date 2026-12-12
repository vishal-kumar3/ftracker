export type Route =
  | { name: "overview" }
  | { name: "review" }
  | { name: "ledger" }
  | { name: "import" }
  | { name: "cards" }
  | { name: "card"; accountId: string }
  | { name: "budgets" }
  | { name: "rules" }
  | { name: "counterparties" };

export function parseHash(hash: string): Route {
  const raw: string = hash.replace(/^#\/?/, "").replace(/\/$/, "");
  const parts: string[] = raw === "" ? [] : raw.split("/");
  if (parts.length === 0 || parts[0] === "overview") {
    return { name: "overview" };
  }
  if (parts[0] === "review") {
    return { name: "review" };
  }
  if (parts[0] === "ledger") {
    return { name: "ledger" };
  }
  if (parts[0] === "import") {
    return { name: "import" };
  }
  if (parts[0] === "budgets") {
    return { name: "budgets" };
  }
  if (parts[0] === "rules") {
    return { name: "rules" };
  }
  if (parts[0] === "counterparties") {
    return { name: "counterparties" };
  }
  if (parts[0] === "cards" && parts.length === 1) {
    return { name: "cards" };
  }
  if (parts[0] === "cards" && parts.length >= 2 && parts[1].length > 0) {
    return { name: "card", accountId: decodeURIComponent(parts[1]) };
  }
  return { name: "overview" };
}

export function hrefFor(route: Route): string {
  switch (route.name) {
    case "overview":
      return "#/overview";
    case "review":
      return "#/review";
    case "ledger":
      return "#/ledger";
    case "import":
      return "#/import";
    case "cards":
      return "#/cards";
    case "card":
      return `#/cards/${encodeURIComponent(route.accountId)}`;
    case "budgets":
      return "#/budgets";
    case "rules":
      return "#/rules";
    case "counterparties":
      return "#/counterparties";
  }
}

export function navigate(route: Route): void {
  const next: string = hrefFor(route);
  if (window.location.hash !== next) {
    window.location.hash = next;
  }
}

export function readRoute(): Route {
  return parseHash(window.location.hash);
}
