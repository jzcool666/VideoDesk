<template>
  <section class="workspace-directory research-ui" aria-label="工作区列表">
    <header class="directory-heading">
      <div><h1>研究工作区</h1><p class="workspace-flow">资料池 → 证据工作台 → 报告交付</p></div>
      <button class="primary" @click="creating = !creating" :aria-expanded="creating">{{ creating ? '收起' : '＋ 新建工作区' }}</button>
    </header>
    <div class="directory-toolbar">
      <label class="library-search directory-search">
        <svg aria-hidden="true" width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="11" cy="11" r="8"></circle><line x1="21" y1="21" x2="16.65" y2="16.65"></line></svg>
        <input ref="searchInput" v-model="query" type="search" placeholder="搜索工作区" aria-label="搜索工作区">
      </label>
      <label><input type="checkbox" v-model="archived"> 已归档</label>
      <button :disabled="busy" @click="reload" aria-label="刷新工作区列表">刷新</button>
    </div>
    <form v-if="creating" class="workspace-create" @submit.prevent="create">
      <label>工作区名称<input v-model="name" maxlength="120" required placeholder="例如：用户访谈研究"></label>
      <label>研究问题<input v-model="question" maxlength="2000" required placeholder="希望通过这些资料回答什么问题？"></label>
      <button class="primary" :disabled="busy || !name.trim() || !question.trim()">创建工作区</button>
    </form>
    <p v-if="error && !settings" class="error" role="alert">{{ error }}</p>
    <p v-if="busy" class="muted" role="status">正在加载…</p>
    <p v-if="!busy && !projects.length" class="empty-state">还没有研究工作区。</p>
    <p v-else-if="!busy && !visible.length" class="empty-state">没有匹配的工作区。</p>
    <div class="workspace-grid">
      <article v-for="project in visible" :key="project.id" class="workspace-card">
        <div class="workspace-card-top">
          <span class="workspace-entry-icon" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M3 7V5a2 2 0 0 1 2-2h5l3 3h6a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7Z"/><path d="M8 11h3v4H8m6-4h3v4h-3"/></svg></span>
          <button class="workspace-settings-trigger" aria-haspopup="dialog" @click="beginSettings(project)" :disabled="busy">项目设置</button>
        </div>
        <a class="workspace-entry" :title="project.name" :href="`#/workspaces/${project.id}/evidence`" @click.prevent="$emit('open',project.id)">
          <h3>{{ project.name }}</h3>
          <p :title="project.question">{{ project.question }}</p>
          <div class="workspace-entry-footer"><time>{{ project.createdAt?.slice(0,10) }}</time><span>进入工作区 <span aria-hidden="true">↗</span></span></div>
        </a>
      </article>
    </div>
    <dialog ref="settingsDialog" class="workspace-settings-dialog" aria-labelledby="workspace-settings-title"
      @cancel="preventCloseWhileSaving" @close="onSettingsClosed">
      <form v-if="settings" @submit.prevent="saveSettings">
        <h2 id="workspace-settings-title">项目设置</h2>
        <label>项目名称<input v-model.trim="settings.name" maxlength="120" required autofocus></label>
        <label>研究问题<textarea v-model.trim="settings.question" rows="4" maxlength="2000" required></textarea></label>
        <label class="workspace-archive-option">
          <input v-model="settings.archived" type="checkbox">
          <span>归档项目<small>归档后，仍可在已归档列表中查看资料与报告。</small></span>
        </label>
        <p v-if="error" class="error" role="alert">{{ error }}</p>
        <footer>
          <button type="button" :disabled="busy" @click="settingsDialog.close()">取消</button>
          <button class="primary" :disabled="busy || !settings.name || !settings.question">{{ busy ? '保存中…' : '保存设置' }}</button>
        </footer>
      </form>
    </dialog>
  </section>
</template>
<script setup>
// 列出研究项目，处理新建、归档和设置修改。打开项目后，资料和证据的操作由 ResearchWorkspace 接管。
import {computed,nextTick,onMounted,onUnmounted,ref} from 'vue';
import {captureAuthSession} from './api.js';
import {researchRequest} from './researchApi.js';
const emit=defineEmits(['open']);
const projects=ref([]),query=ref(''),name=ref(''),question=ref(''),creating=ref(false),busy=ref(false),error=ref('');
const archived=ref(false),settings=ref(null);
const settingsDialog=ref(null),searchInput=ref(null);
async function beginSettings(project){
  settings.value={...project};
  error.value='';
  await nextTick();
  settingsDialog.value?.showModal();
}
function preventCloseWhileSaving(event){
  if(busy.value) event.preventDefault();
}
function onSettingsClosed(){
  settings.value=null;
  error.value='';
  if(document.activeElement===document.body) searchInput.value?.focus({preventScroll:true});
}
function saveSettings(){
  return action(async valid=>{
    const draft=settings.value;
    const saved=await researchRequest('/'+draft.id,'PATCH',{
      details:{name:draft.name,question:draft.question},archived:draft.archived,version:draft.version
    });
    if(valid()){
      projects.value=projects.value.map(p=>p.id===saved.id?saved:p);
      settingsDialog.value.close();
    }
  });
}
const visible=computed(()=>projects.value.filter(p=>Boolean(p.archived)===archived.value && (p.name+' '+p.question).toLocaleLowerCase().includes(query.value.trim().toLocaleLowerCase())));
let alive=true;
async function action(work) {
  if(busy.value)return;
  const session=captureAuthSession(),valid=()=>alive&&session();busy.value=true;error.value='';
  try{await work(valid);}catch(e){if(valid())error.value=e.message;}finally{if(valid())busy.value=false;}
}
function reload(){return action(async valid=>{const values=await researchRequest();if(valid())projects.value=values;});}
function create(){return action(async valid=>{
  const value=await researchRequest('','POST',{name:name.value.trim(),question:question.value.trim()});
  if(valid()){projects.value.unshift(value);name.value='';question.value='';creating.value=false;emit('open',value.id);}
});}
onMounted(reload);onUnmounted(()=>{alive=false;});
</script>
