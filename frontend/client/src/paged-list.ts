import { ref, watch, onUnmounted, type Ref } from 'vue';
import { api, toast } from './api';
import { useSession } from './stores/session';
import { cursorUrl, mergePage } from '../../contracts/paging';
import type { CursorPage } from '../../contracts/platform';

/** Each list owns its cursor and ignores requests for an older account or filter. */
export function usePagedList<T>(
  path: () => string,
  key: (row: T) => string,
  active: () => boolean = () => true,
) {
  const session = useSession(),
    records = ref<T[]>([]) as Ref<T[]>;
  const loading = ref(false),
    hasMore = ref(false),
    loaded = ref(false);
  let cursor: string | null = null,
    sequence = 0,
    alive = true;
  const scope = () => (session.session?.token || '') + '|' + path();
  function clear() {
    ++sequence;
    records.value = [];
    cursor = null;
    hasMore.value = loaded.value = loading.value = false;
  }
  function cancel() {
    ++sequence;
    loading.value = false;
  }
  async function load(reset = true) {
    if (!alive || !active() || (!reset && (loading.value || !hasMore.value))) return false;
    const current = ++sequence,
      expected = scope();
    loading.value = true;
    const target = cursorUrl(path(), reset ? null : cursor);
    try {
      const page = await api<CursorPage<T>>(target);
      if (!alive || !active() || current !== sequence || expected !== scope()) return false;
      records.value = mergePage(reset ? [] : records.value, page, key);
      cursor = page.nextCursor;
      hasMore.value = page.hasMore;
      loaded.value = true;
      return true;
    } catch (error) {
      if (alive && active() && current === sequence && expected === scope()) toast(error);
      return false;
    } finally {
      if (alive && current === sequence && expected === scope()) loading.value = false;
    }
  }
  watch(scope, clear, { flush: 'sync' });
  onUnmounted(() => {
    alive = false;
    cancel();
  });
  return { records, loading, hasMore, loaded, load, clear, cancel };
}
