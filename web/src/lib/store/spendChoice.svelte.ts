import {
  DEFAULT_SPEND_CHOICE,
  parseStoredSpendChoice,
  type SpendChoice,
} from "../analytics/spendChoice";

// Overview's own choice, kept across restarts. Never synced from the phone.
const STORAGE_KEY = "ftracker.overview.spendChoice";

function readInitial(): SpendChoice {
  try {
    return parseStoredSpendChoice(localStorage.getItem(STORAGE_KEY));
  } catch {
    return structuredClone(DEFAULT_SPEND_CHOICE);
  }
}

function createSpendChoiceStore() {
  let choice: SpendChoice = $state(readInitial());
  return {
    get choice(): SpendChoice {
      return choice;
    },
    set(next: SpendChoice): void {
      choice = next;
      try {
        localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
      } catch {
        // Storage can be blocked; the choice still applies for this session.
      }
    },
  };
}

export const spendChoice = createSpendChoiceStore();
