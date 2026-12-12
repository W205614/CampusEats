import { onUnmounted, ref, watch } from 'vue';
import { useSession } from './stores/session';
import { notifyError } from './api';

export function useEvidencePreview() {
  const session = useSession();
  const imageUrl = ref('');
  let sequence = 0;
  function release() {
    if (imageUrl.value) URL.revokeObjectURL(imageUrl.value);
    imageUrl.value = '';
  }
  function closeEvidence() {
    sequence++;
    release();
  }
  watch(() => session.session?.token, closeEvidence, { flush: 'sync' });
  onUnmounted(closeEvidence);

  async function viewEvidence(id: string) {
    const current = ++sequence;
    try {
      const response = await fetch('/api/v1/evidence/' + id, {
        headers: { Authorization: 'Bearer ' + session.session?.token },
      });
      if (!response.ok) {
        const result = await response.json().catch(() => null);
        const fallback =
          response.status === 429 || response.status === 503
            ? '举证读取繁忙，请稍后重试'
            : '无法读取该图片，请确认权限或稍后重试';
        throw new Error(
          typeof result?.message === 'string' && result.message ? result.message : fallback,
        );
      }
      const blob = await response.blob();
      if (current !== sequence) return;
      release();
      imageUrl.value = URL.createObjectURL(blob);
    } catch (e) {
      if (current === sequence) notifyError(e);
    }
  }
  return { imageUrl, viewEvidence, closeEvidence };
}
