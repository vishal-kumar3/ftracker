export type PageSlice<T> = {
  items: T[];
  page: number;
  pageSize: number;
  total: number;
  pageCount: number;
  from: number;
  to: number;
};

export function clampPage(page: number, pageCount: number): number {
  if (pageCount <= 0) {
    return 1;
  }
  return Math.min(Math.max(1, page), pageCount);
}

export function paginate<T>(items: readonly T[], page: number, pageSize: number): PageSlice<T> {
  const size: number = Math.max(1, Math.floor(pageSize));
  const total: number = items.length;
  const pageCount: number = total === 0 ? 0 : Math.ceil(total / size);
  const safePage: number = clampPage(page, pageCount);
  const start: number = total === 0 ? 0 : (safePage - 1) * size;
  const end: number = Math.min(start + size, total);
  return {
    items: items.slice(start, end),
    page: safePage === 0 ? 1 : safePage,
    pageSize: size,
    total,
    pageCount,
    from: total === 0 ? 0 : start + 1,
    to: end,
  };
}
