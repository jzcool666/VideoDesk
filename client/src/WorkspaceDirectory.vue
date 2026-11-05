<template>
  <section class="workspace-directory research-ui" aria-label="工作区列表">
    <header class="directory-heading">
      <div class="library-title"><h2>研究工作区</h2><span class="count-chip">{{ projects.length }} 个工作区</span></div>
      <div class="directory-toolbar">
      <label class="directory-search"><span aria-hidden="true">⌕</span><input v-model="query" type="search" placeholder="搜索工作区" aria-label="搜索工作区"></label>
      <button class="primary" @click="creating = !creating" :aria-expanded="creating">{{ creating ? '收起' : '＋ 新建工作区' }}</button>
      <button :disabled="busy" @click="reload" aria-label="刷新工作区列表">刷新</button>
      </div>
    </header>
    <form v-if="creating" class="workspace-create" @submit.prevent="create">
      <label>工作区名称<input v-model="name" maxlength="120" required placeholder="例如：用户访谈研究"></label>
      <label>研究问题<input v-model="question" maxlength="2000" required placeholder="希望通过这些资料回答什么问题？"></label>
      <button class="primary" :disabled="busy || !name.trim() || !question.trim()">创建工作区</button>
    </form>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="busy" class="muted" role="status">正在加载…</p>
    <p v-if="!busy && !projects.length" class="empty-state">还没有研究工作区。</p>
    <p v-else-if="!busy && !visible.length" class="empty-state">没有匹配的工作区。</p>
    <div class="workspace-grid">
      <a v-for="project in visible" :key="project.id" class="workspace-entry" :title="project.name" :href="`#/workspaces/${project.id}/evidence`" @click.prevent="$emit('open',project.id)">
        <span class="workspace-entry-icon" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"><path d="M3 7V5a2 2 0 0 1 2-2h5l3 3h6a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V7Z"/><path d="M8 11h3v4H8m6-4h3v4h-3"/></svg></span>
        <h3>{{ project.name }}</h3>
        <p>{{ project.question }}</p>
        <div class="workspace-entry-footer"><time>{{ project.createdAt?.slice(0,10) }}</time><span>进入工作区 <span aria-hidden="true">↗</span></span></div>
      </a>
    </div>
  </section>
</template>
<script setup>
import {computed,onMounted,onUnmounted,ref} from 'vue';
import {captureAuthSession} from './api.js';
import {researchRequest} from './researchApi.js';
const emit=defineEmits(['open']);
const projects=ref([]),query=ref(''),name=ref(''),question=ref(''),creating=ref(false),busy=ref(false),error=ref('');
const visible=computed(()=>projects.value.filter(p=>(p.name+' '+p.question).toLocaleLowerCase().includes(query.value.trim().toLocaleLowerCase())));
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
