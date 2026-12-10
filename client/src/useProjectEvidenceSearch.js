// 为一次项目检索记住所选来源，取消过期请求。用户点击采纳时仍使用命中自带的媒体 ID，播放器当前视频可以不同。
import {ref} from 'vue';
import {apiRequest, captureAuthSession} from './api.js';

export function useProjectEvidenceSearch({projectId, sources, request = apiRequest}) {
  const selected = ref([]), query = ref(''), result = ref(null), busy = ref(false), error = ref('');
  let revision = 0, controller = null, alive = true;
  function reset() {
    revision++; controller?.abort(); controller = null;
    result.value = null; busy.value = false; error.value = '';
    const ids = sources().map(m => m.id);
    selected.value = ids.length <= 5 ? ids : [];
  }
  async function search() {
    if (busy.value) return;
    if (!query.value.trim() || !selected.value.length || selected.value.length > 5) {
      error.value = '请输入问题并选择1–5个项目视频'; return;
    }
    const run = ++revision, project = projectId(), session = captureAuthSession();
    const valid = () => alive && revision === run && projectId() === project && session();
    controller = new AbortController();
    busy.value = true; error.value = ''; result.value = null;
    try {
      const response = await request(`/research/projects/${project}/search`, {
        method: 'POST', headers: {'Content-Type':'application/json'}, signal: controller.signal,
        body: JSON.stringify({query: query.value.trim(), mediaIds: [...selected.value]}),
      });
      if (!response.ok) throw new Error(await response.text());
      const value = await response.json();
      if (valid()) result.value = value;
    } catch (e) {
      if (valid() && e.name !== 'AbortError') error.value = e.message;
    } finally {
      if (valid()) {busy.value = false; controller = null;}
    }
  }
  function dispose() {alive = false;revision++;controller?.abort();}
  return {selected,query,result,busy,error,reset,search,dispose};
}

// Playback is independently selectable; adoption always uses the result's immutable source.
export function projectHitAdoption(hit, source, quote) {
  return {mediaId:hit.mediaId,hit:hit.evidence,source,quote};
}
