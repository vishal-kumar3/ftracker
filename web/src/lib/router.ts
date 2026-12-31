export type OrganiseTab = "budgets" | "rules" | "categories" | "merchants";

export type Route =
  | { name: "overview" }
  | { name: "inbox" }
  | { name: "ledger" }
  | { name: "month"; month: string | null }
  | { name: "import" }
  | { name: "cards" }
  | { name: "card"; accountId: string }
  | { name: "organise"; tab: OrganiseTab }
  | { name: "merchant"; counterpartyId: string }
  | { name: "settings" };

const ORGANISE_TABS: readonly OrganiseTab[] = ["budgets", "rules", "categories", "merchants"];
const MONTH_PATTERN: RegExp = /^\d{4}-(0[1-9]|1[0-2])$/;

/** Hashes from earlier builds map to today's screens; canonicalizeLocation() rewrites the URL to match. */
export function parseHash(hash: string): Route {
  const raw: string = hash.replace(/^#\/?/, "").replace(/\/$/, "");
  const parts: string[] = raw === "" ? [] : raw.split("/").map(safeDecode);
  const [head, second, third] = parts;
  switch (head) {
    case undefined:
    case "overview":
      return { name: "overview" };
    case "inbox":
    case "review":
      return { name: "inbox" };
    case "ledger":
      if (second === "month") {
        const month: string | null = third !== undefined && MONTH_PATTERN.test(third) ? third : null;
        return { name: "month", month };
      }
      return { name: "ledger" };
    case "import":
      return { name: "import" };
    case "cards":
      return second !== undefined && second !== "" ? { name: "card", accountId: second } : { name: "cards" };
    case "settings":
      return { name: "settings" };
    case "organise":
      return organiseRoute(second, third);
    case "budgets":
    case "rules":
      return organiseRoute(head, undefined);
    case "counterparties":
      return organiseRoute("merchants", second);
    default:
      return { name: "overview" };
  }
}

function safeDecode(part: string): string {
  try {
    return decodeURIComponent(part);
  } catch {
    return part;
  }
}

function organiseRoute(tab: string | undefined, detailId: string | undefined): Route {
  if (tab === "merchants" && detailId !== undefined && detailId !== "") {
    return { name: "merchant", counterpartyId: detailId };
  }
  const found: OrganiseTab | undefined = ORGANISE_TABS.find((known: OrganiseTab): boolean => known === tab);
  return { name: "organise", tab: found ?? "budgets" };
}

export function hrefFor(route: Route): string {
  switch (route.name) {
    case "overview":
      return "#/overview";
    case "inbox":
      return "#/inbox";
    case "ledger":
      return "#/ledger";
    case "month":
      return route.month === null ? "#/ledger/month" : `#/ledger/month/${route.month}`;
    case "import":
      return "#/import";
    case "cards":
      return "#/cards";
    case "card":
      return `#/cards/${encodeURIComponent(route.accountId)}`;
    case "organise":
      return `#/organise/${route.tab}`;
    case "merchant":
      return `#/organise/merchants/${encodeURIComponent(route.counterpartyId)}`;
    case "settings":
      return "#/settings";
  }
}

export type NavSection = "home" | "inbox" | "spends" | "accounts" | "organise" | "settings";

export function sectionFor(route: Route): NavSection {
  switch (route.name) {
    case "overview":
      return "home";
    case "inbox":
      return "inbox";
    case "ledger":
    case "month":
      return "spends";
    case "import":
    case "cards":
    case "card":
      return "accounts";
    case "organise":
    case "merchant":
      return "organise";
    case "settings":
      return "settings";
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

/** Rewrites a legacy hash in place (no new history entry) and returns the canonical route. */
export function canonicalizeLocation(): Route {
  const route: Route = readRoute();
  const href: string = hrefFor(route);
  if (window.location.hash !== href) {
    window.history.replaceState(null, "", href);
  }
  return route;
}
