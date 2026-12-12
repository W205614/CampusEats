import { ref, watch, type Ref } from 'vue';
import { api, toast } from '../../api';
import { mergeRecords, type Store } from '../../../../contracts/platform';

export function useStoreReviews(store: Ref<Store | undefined>, currentSession: () => string) {
  const reviews = ref<{ id: string; rating: number; content: string; reply?: string }[]>([]),
    reviewsMore = ref(false),
    reviewsLoading = ref(false),
    reviewsFailed = ref(false),
    showReviews = ref(false);
  let reviewSequence = 0;
  function closeReviews() {
    reviewSequence++;
    showReviews.value = false;
    reviewsLoading.value = false;
  }
  watch(
    () => store.value?.id,
    () => {
      closeReviews();
      reviews.value = [];
      reviewsMore.value = false;
    },
  );
  async function openReviews(more = false) {
    if (!store.value || (more && (reviewsLoading.value || !reviewsMore.value))) return;
    const targetStore = store.value.id,
      token = currentSession(),
      sequence = ++reviewSequence;
    reviewsLoading.value = true;
    reviewsFailed.value = false;
    showReviews.value = true;
    if (!more) {
      reviews.value = [];
      reviewsMore.value = false;
    }
    try {
      const before = more ? reviews.value.at(-1)?.id : undefined;
      const result = await api<{ records: typeof reviews.value }>(
        '/stores/' +
          targetStore +
          '/reviews?limit=100' +
          (before ? '&beforeId=' + encodeURIComponent(before) : ''),
      );
      if (
        sequence !== reviewSequence ||
        store.value?.id !== targetStore ||
        token !== currentSession()
      )
        return;
      reviews.value = more
        ? mergeRecords(reviews.value, result.records, (row) => row.id)
        : result.records;
      reviewsMore.value = result.records.length === 100;
    } catch (e) {
      if (
        sequence === reviewSequence &&
        store.value?.id === targetStore &&
        token === currentSession()
      ) {
        reviewsFailed.value = true;
        toast(e);
      }
    } finally {
      if (sequence === reviewSequence) reviewsLoading.value = false;
    }
  }
  return {
    reviews,
    reviewsMore,
    reviewsLoading,
    reviewsFailed,
    showReviews,
    openReviews,
    closeReviews,
  };
}
