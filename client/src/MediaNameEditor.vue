<template>
  <div class="media-name-editor">
    <div v-if="!editing" class="media-title-row">
      <div class="filename-mask" :title="media.displayName ? `${mediaTitle(media)}\n原文件：${media.filename}` : media.filename">{{ mediaTitle(media) }}</div>
      <button class="rename-button" type="button" :aria-label="`修改 ${mediaTitle(media)} 的显示名称`" title="修改显示名称" @click="begin">
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" aria-hidden="true"><path d="m15 4 5 5M4 20l5-1L21 7a2 2 0 0 0-5-5L4 14v6Z"/></svg>
      </button>
    </div>
    <form v-else class="rename-form" @submit.prevent="save" @keydown.esc.stop="cancel">
      <label>视频显示名称<input ref="input" v-model="draft" maxlength="120" :placeholder="media.filename" :disabled="busy" aria-label="视频显示名称"></label>
      <small :title="media.filename">原文件：{{ media.filename }}</small>
      <p v-if="error" class="rename-error" role="alert">{{ error }}</p>
      <div class="rename-actions"><button type="submit" :disabled="busy">{{ busy ? '保存中…' : '保存' }}</button><button type="button" :disabled="busy" @click="cancel">取消</button><button v-if="media.displayName" type="button" :disabled="busy" @click="draft = ''; save()">恢复原名</button></div>
    </form>
  </div>
</template>
<script setup>
// 重命名时先在输入框中编辑，保存后再使用服务端确认的名称。取消操作只需退出本地编辑状态。
import {nextTick, onUnmounted, ref} from 'vue';
import {apiRequest, captureAuthSession} from './api.js';
import {mediaTitle} from './mediaTitle.js';
const props = defineProps({media: {type: Object, required: true}});
const emit = defineEmits(['saved']);
const editing = ref(false), draft = ref(''), busy = ref(false), error = ref(''), input = ref(null);
let alive = true, controller;
async function begin() {
  draft.value = props.media.displayName || ''; error.value = ''; editing.value = true;
  await nextTick(); input.value?.focus();
}
function cancel() {if (!busy.value) editing.value = false;}
async function save() {
  if (busy.value) return;
  const session = captureAuthSession(); controller = new AbortController(); busy.value = true; error.value = '';
  try {
    const response = await apiRequest(`/media/${props.media.id}/display-name`, {method:'PATCH', headers:{'Content-Type':'application/json'}, body:JSON.stringify({displayName:draft.value.trim()}), signal:controller.signal});
    if (!response.ok) throw new Error(await response.text());
    const updated = await response.json();
    if (alive && session()) {emit('saved', updated); editing.value = false;}
  } catch (e) {if (alive && session() && e.name !== 'AbortError') error.value = e.message;}
  finally {if (alive && session()) busy.value = false;}
}
onUnmounted(() => {alive = false; controller?.abort();});
</script>
