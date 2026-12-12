import { mergeRecords, type CursorPage } from './platform';

export function cursorUrl(path: string, cursor: string | null) {
  const suffix = cursor ? '&cursor=' + encodeURIComponent(cursor) : '';
  return path + (path.includes('?') ? '&' : '?') + 'limit=50' + suffix;
}

export function mergePage<T>(existing: T[], page: CursorPage<T>, key: (row: T) => string) {
  if (!Array.isArray(page.records) || typeof page.hasMore !== 'boolean' ||
      (page.hasMore && !page.nextCursor))
    throw new Error('分页响应不完整，请重试');
  return mergeRecords(existing, page.records, key);
}

// Refresh the same loaded history window in bounded batches, including older states.
export async function readPages<T extends { id: string }>(
  fetchPage: (beforeId: string | undefined, limit: number) => Promise<T[]>,
  pages: number,
  isCurrent: () => boolean = () => true,
) {
  const items: T[] = [];
  const target = pages * 100;
  let hasMore = false;
  while (items.length < target && isCurrent()) {
    const limit = Math.min(1000, target - items.length);
    const batch = await fetchPage(items[items.length - 1]?.id, limit);
    if (!isCurrent()) break;
    if (batch.length > limit) throw new Error('History response exceeds requested limit');
    items.push(...batch);
    hasMore = batch.length === limit;
    if (!hasMore) break;
  }
  return { items, hasMore };
}
