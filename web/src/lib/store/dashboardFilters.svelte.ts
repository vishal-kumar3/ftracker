import {
  DEFAULT_DASHBOARD_FILTERS,
  parseStoredFilters,
  type DashboardFilters,
} from "../analytics/dashboardFilters";

const STORAGE_KEY = "ftracker.dashboard.filters";

function readInitial(): DashboardFilters {
  if (typeof sessionStorage === "undefined") {
    return { ...DEFAULT_DASHBOARD_FILTERS };
  }
  return parseStoredFilters(sessionStorage.getItem(STORAGE_KEY));
}

function createDashboardFiltersStore() {
  let filters: DashboardFilters = $state(readInitial());

  function persist(): void {
    if (typeof sessionStorage === "undefined") {
      return;
    }
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(filters));
  }

  return {
    get filters(): DashboardFilters {
      return filters;
    },
    setFilters(next: DashboardFilters): void {
      filters = next;
      persist();
    },
    patch(partial: Partial<DashboardFilters>): void {
      filters = { ...filters, ...partial };
      persist();
    },
    clear(): void {
      filters = { ...DEFAULT_DASHBOARD_FILTERS };
      persist();
    },
  };
}

export const dashboardFilters = createDashboardFiltersStore();
