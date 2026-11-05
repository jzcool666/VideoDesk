import { computed, ref } from 'vue';
import { captureAuthSession } from './api.js';
import { researchRequest } from './researchApi.js';

export function useReportReview({ detail, projectId, changed = () => {}, request = researchRequest }) {
  const editing = ref(false), form = ref(null), baseRevision = ref(0),
    note = ref(''), checked = ref(false), history = ref([]), viewed = ref(null),
    busy = ref(''), error = ref(''), notice = ref(''), committed = ref(null);
  let alive = true;
  const latest = computed(() => (committed.value?.number || 0) > (detail().review?.number || 0)
    ? committed.value : detail().review);
  const shown = computed(() => viewed.value || latest.value);
  const prefix = () => `/${projectId()}/reports/${detail().task.id}`;
  async function action(label, work) {
    if (busy.value) return;
    const session = captureAuthSession(), id = detail().task.id;
    const valid = () => alive && session() && detail().task.id === id;
    busy.value = label; error.value = ''; notice.value = '';
    try { await work(valid); }
    catch (e) { if (valid()) error.value = e.message; }
    finally { if (valid()) busy.value = ''; }
  }
  async function loadHistory(valid) {
    const value = await request(`${prefix()}/revisions`);
    if (valid()) history.value = value;
  }
  function refresh() { return action('正在读取修订历史', loadHistory); }
  function begin() {
    if (busy.value) return;
    form.value = JSON.parse(JSON.stringify(latest.value?.content || detail().result));
    baseRevision.value = latest.value?.number || 0;
    viewed.value = null; editing.value = true; checked.value = false;
    note.value = ''; error.value = ''; notice.value = '';
  }
  function cancel() { editing.value = false; form.value = null; error.value = ''; }
  function save() {
    return action('正在保存修订', async valid => {
      const value = await request(`${prefix()}/revisions`, 'POST', {
        baseRevision: baseRevision.value, content: form.value, note: note.value,
      });
      if (!valid()) return;
      editing.value = false; form.value = null; checked.value = false; note.value = '';
      committed.value = value; viewed.value = null;
      notice.value = `已保存修订版本 ${value.number}，待人工核验`;
      changed();
      await loadHistory(valid);
    });
  }
  function confirm() {
    return action('正在确认指定版本', async valid => {
      const value = await request(`${prefix()}/confirm`, 'POST', {
        baseRevision: shown.value.number, checked: checked.value, note: note.value,
      });
      if (!valid()) return;
      committed.value = value; viewed.value = null; checked.value = false; note.value = '';
      notice.value = `版本 ${value.number} 已记录账户核验标记`;
      changed();
      await loadHistory(valid);
    });
  }
  function open(number) {
    return action('正在打开修订版本', async valid => {
      const value = await request(`${prefix()}/revisions/${number}`);
      if (valid()) { viewed.value = value; checked.value = false; note.value = ''; }
    });
  }
  function showLatest() { viewed.value = null; checked.value = false; note.value = ''; }
  function dispose() { alive = false; }
  return { editing, form, baseRevision, note, checked, history, viewed, latest, shown,
    busy, error, notice, begin, cancel, save, confirm, open, refresh, showLatest, dispose };
}

// Task version does not advance when human revisions are appended.
export function reportDetailIsCurrent(current, incoming) {
  if (!current || current.task.id !== incoming.task.id) return true;
  return incoming.task.version >= current.task.version
    && (incoming.review?.number || 0) >= (current.review?.number || 0);
}
