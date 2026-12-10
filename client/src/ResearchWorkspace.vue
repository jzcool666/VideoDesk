<template>
  <section class="research-workspace research-ui" aria-label="研究工作区">
    <a class="back-link" href="#/workspaces" @click.prevent="$emit('back')">← 返回工作区列表</a>
    <header class="project-header">
      <div class="project-header-main">
        <p class="eyebrow">研究工作区</p>
        <h1>{{ project?.name || '研究工作区' }}</h1>
        <p v-if="project" class="project-question">{{ project.question }}</p>
      </div>
      <div class="header-actions"><button :disabled="!!busy || dirty" @click="refresh">刷新</button><button class="primary" @click="$emit('section','sources')">关联视频</button></div>
    </header>
    <div v-if="project" class="project-facts">
      <span><strong>{{ linked.length }}</strong> 份资料</span>
      <span><strong>{{ cards.length }}</strong> 条证据</span>
      <span class="fact-progress"><strong>{{ confirmedCount }}</strong> / {{ cards.length }} 条已核验</span>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="notice" class="notice" role="status">{{ notice }}</p>
    <p v-if="busy" class="muted" role="status">{{ busy }}</p>
    <template v-if="project">
      <nav class="workspace-tabs" aria-label="工作区功能">
        <a v-for="tab in workspaceTabs" :key="tab.id"
          :href="`#/workspaces/${project.id}/${tab.id}`" :class="{active:section===tab.id}" :aria-label="tab.name" :aria-current="section===tab.id?'page':undefined" @click.prevent="$emit('section',tab.id)">
          <span>{{ tab.name }}</span>
          <small v-if="tab.count !== null" class="tab-badge" aria-hidden="true">{{ tab.count }}</small>
        </a>
      </nav>
      <section v-show="section==='sources'" class="project-sources" aria-label="项目资料">
        <form class="link-form panel" @submit.prevent="link">
          <label>从我的资料库关联视频<select v-model="linkId" :disabled="!!busy || dirty"><option value="">请选择视频</option><option v-for="m in availableMedia" :key="m.id" :value="m.id">{{ mediaTitle(m) }}</option></select></label>
          <button class="primary" :disabled="!!busy || dirty || !linkId">关联到项目</button>
        </form>
        <p v-if="dirty" class="hint">请先保存编辑，再调整项目资料。</p>
        <div class="source-grid">
          <article v-for="source in linked" :key="source.id" class="panel source-entry">
            <span class="eyebrow">视频 #{{ source.id }}</span><h3 :title="source.filename">{{ mediaTitle(source) }}</h3><p class="muted">{{ source.uploadTime?.slice(0,10) }} · {{ source.status === 'COMPLETED' ? '文件已就绪' : '文件处理中' }}</p>
            <div class="row-actions"><button @click="inspect(source.id)" :disabled="!!busy">查看证据</button><button class="primary" @click="$emit('read',source.id)">图文阅读</button><button @click="analyze(source)" :disabled="!!busy || source.status !== 'COMPLETED'">Video Agent</button></div>
          </article>
        </div>
        <p v-if="!linked.length" class="empty-state">还没有关联视频。</p>
      </section>
      <div v-show="section==='evidence'" class="research-columns">
        <div class="research-source panel">
          <div class="panel-heading"><h2>来源与检索</h2><span class="muted">{{ linked.length }} 份资料</span></div>
          <div v-if="linked.length" class="source-toolbar">
            <label>视频来源<select v-model="mediaId" :disabled="!!busy" @change="changeMedia"><option v-for="m in linked" :key="m.id" :value="m.id">{{ mediaTitle(m) }}</option></select></label>
            <button class="text-button" :disabled="!!busy || dirty" @click="unlink">解除关联</button>
          </div>
          <video v-if="playback" ref="player" :src="playback" controls preload="metadata" @loadedmetadata="seekPending" />
          <p v-if="linked.length" class="hint">时间为解析片段，原文仍需核验。</p>
          <p v-else class="empty-state">请先在项目资料中关联视频。</p>
          <ProjectEvidenceSearch v-if="linked.length" :key="project.id" :project-id="project.id" :sources="linked" :current-media-id="mediaId" :disabled="!!busy" @play="play" @adopt="adopt" />
        </div>
        <div class="research-cards panel">
          <div class="panel-heading">
            <h2>已采纳证据 <span class="small-count">{{ cards.length }}</span></h2>
            <div class="pill-filter" aria-label="证据筛选">
              <button :class="{active:filter==='all'}" @click="filter='all'">全部</button>
              <button :class="{active:filter==='pending'}" @click="filter='pending'">待核验</button>
              <button :class="{active:filter==='confirmed'}" @click="filter='confirmed'">已核验</button>
            </div>
          </div>
          <div v-if="availableTags.length" class="tag-filter-bar" aria-label="按标签筛选">
            <button type="button" class="tag-chip" :class="{active: tagFilter===''}" @click="tagFilter=''">全部标签</button>
            <button v-for="t in availableTags" :key="t" type="button" class="tag-chip" :class="{active: tagFilter===t}" @click="tagFilter = tagFilter===t ? '' : t">{{ t }}</button>
          </div>
          <p v-if="!visibleCards.length" class="empty-state">{{ cards.length ? '当前筛选下没有匹配的证据。' : '采纳检索结果，保存第一条证据。' }}</p>
          <article v-for="card in visibleCards" :key="card.id" class="card evidence-card" :class="card.confirmed ? 'is-confirmed' : 'is-pending'">
            <header>
              <strong>证据 #{{ card.id }} <span class="source-type">{{ card.source }}</span></strong>
              <div class="evidence-header-right">
                <button
                  type="button"
                  class="quick-verify-btn"
                  :disabled="!!busy || dirty"
                  :title="dirty ? '请先保存编辑中的草稿' : (card.confirmed ? '点击取消核验标记' : '快速标记为已核验')"
                  @click="toggleQuickConfirm(card)"
                >
                  {{ card.confirmed ? '取消核验' : '✓ 标记已核验' }}
                </button>
                <span class="verification-badge" :class="{confirmed:card.confirmed}">{{ card.confirmed ? '已核验' : '待核验' }}</span>
              </div>
            </header>
            <p class="source-caption">{{ mediaName(card.mediaId) }} · <span class="mono-time">{{ timeLabel(card.startMs) }}–{{ timeLabel(card.endMs) }}</span></p>
            <blockquote class="quote-scroll" tabindex="0" role="region" :aria-label="`证据 #${card.id} 完整原文`">{{ card.quote }}</blockquote>
            <p v-if="card.tag" class="tag">{{ card.tag }}</p><p v-if="card.note" class="saved-note">{{ card.note }}</p>
            <div class="row-actions"><button class="text-button" :disabled="!!busy" @click="play(card.mediaId,card.startMs)">回看证据 #{{ card.id }}</button><button :aria-expanded="editingCard===card.id" @click="editingCard=editingCard===card.id?null:card.id">{{ editingCard===card.id?'收起编辑':'编辑批注' }}</button><small class="muted">版本 {{ card.version }}</small></div>
            <div v-show="editingCard===card.id" class="card-editor">
              <label>研究批注<textarea v-model="drafts[card.id].note" maxlength="4000" rows="3" /></label>
              <label>标签<input v-model="drafts[card.id].tag" maxlength="80" /></label>
              <label class="confirm"><input v-model="drafts[card.id].confirmed" type="checkbox" />我已对照视频核验这张证据卡</label>
              <div v-if="conflicts[card.id]" class="warning conflict-box" role="alert">
                <template v-if="conflicts[card.id].deleted">
                  <p>另一页面已删除这张证据。可以从上方复制本地批注。</p>
                  <button @click="dismissDeleted(card)">关闭本地草稿</button>
                </template>
                <template v-else>
                  <p><strong>版本冲突（最新为版本 {{ conflicts[card.id].version }}）</strong> · 上方保留了你的草稿。</p>
                  <div class="conflict-diff">
                    <div>
                      <small class="muted">你的草稿</small>
                      <p>批注：{{ drafts[card.id]?.note || '无' }} · 标签：{{ drafts[card.id]?.tag || '无' }} · {{ drafts[card.id]?.confirmed ? '已核验' : '待核验' }}</p>
                    </div>
                    <div>
                      <small class="muted">服务端最新</small>
                      <p>最新批注：{{ conflicts[card.id].note || '无' }} · 标签：{{ conflicts[card.id].tag || '无' }} · {{ conflicts[card.id].confirmed?'已核验':'待核验' }}</p>
                    </div>
                  </div>
                  <div class="row-actions">
                    <button @click="resolveConflict(card,false)">采用已保存内容</button>
                    <button class="primary" @click="resolveConflict(card,true)">保留我的草稿并继续编辑</button>
                  </div>
                </template>
              </div>
              <div class="row-actions"><button class="primary" :disabled="!!busy || !!conflicts[card.id]" @click="save(card)">保存证据 #{{ card.id }}</button><button class="danger" :disabled="!!busy" @click="remove(card)">删除证据 #{{ card.id }}</button></div>
            </div>
          </article>
        </div>
      </div>
      <EvidenceComparison v-if="section==='evidence' && cards.length" :cards="cards" :sources="linked" @play="play" @report="prepareReport" />
      <ReportWorkspace ref="reportPanel" :sources="linked" v-show="section==='reports'" :key="project.id" :active="section==='reports'" :project="project" :cards="cards" @editing="reportEditing=$event" />
    </template>
  </section>
</template>

<script setup>
// 项目详情把关联资料、已采纳证据和报告连起来。打开项目先读 load，点击采纳跟 adopt，编辑冲突跟 save。
import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import { apiRequest, captureAuthSession } from "./api";
import { evidenceInput, researchRequest, timeLabel } from "./researchApi";
import {mediaTitle} from './mediaTitle.js';
import EvidenceComparison from './EvidenceComparison.vue';
import ReportWorkspace from "./ReportWorkspace.vue";
import ProjectEvidenceSearch from "./ProjectEvidenceSearch.vue";
const props = defineProps({
  media: { type: Array, default: () => [] },
  userId: { type: [Number, String], required: true },
  projectId: { type: Number, required: true },
  section: { type: String, default: "evidence" },
});
const emit = defineEmits(['back','section','dirty','analyze','read']);
const reportPanel=ref(null);
const reportEditing = ref(false);
const projects = ref([]), projectId = ref(props.projectId), linked = ref([]), mediaId = ref(''), linkId = ref('');
const cards = ref([]), drafts = ref({}), filter = ref('all'), tagFilter = ref(''), editingCard = ref(null);
const confirmedCount = computed(() => cards.value.filter(c => c.confirmed).length);
const availableTags = computed(() => [...new Set(cards.value.map(c => c.tag).filter(Boolean))].sort());
const workspaceTabs = computed(() => [
  { id: 'sources', name: '项目资料', count: linked.value.length },
  { id: 'evidence', name: '证据工作区', count: cards.value.length },
  { id: 'reports', name: '报告交付', count: null },
]);
const visibleCards = computed(() => cards.value.filter(c => {
  if (filter.value === 'pending' && c.confirmed) return false;
  if (filter.value === 'confirmed' && !c.confirmed) return false;
  if (tagFilter.value && c.tag !== tagFilter.value) return false;
  return true;
}));
const conflicts = ref({});
const evidenceDirty = computed(() => cards.value.some(c => {
  const draft = drafts.value[c.id];
  return draft && (draft.note !== c.note || draft.tag !== c.tag || draft.confirmed !== c.confirmed);
}));
const dirty = computed(() => evidenceDirty.value || reportEditing.value);
watch(dirty, value => emit('dirty',value), {immediate:true});
function beforeLeave(event) {if (dirty.value) {event.preventDefault();event.returnValue='';}}
watch(() => props.section, value => {if (value !== 'evidence') player.value?.pause();});
function prepareReport(ids) {
  if(reportPanel.value?.chooseEvidence(ids)) emit('section','reports');
}
function inspect(id) {play(id,0);emit('section','evidence');}
function analyze(source) {emit('analyze',props.media.find(m => m.id === source.id) || source);}
const busy = ref(""),
  error = ref(""),
  notice = ref(""),
  playback = ref(""),
  player = ref(null);
const project = computed(() =>
  projects.value.find((p) => p.id === Number(projectId.value)),
);
const availableMedia = computed(() =>
  props.media.filter((m) => !linked.value.some((item) => item.id === m.id)),
);
let alive = true,
  pendingMs = 0;
onUnmounted(() => {
  alive = false;
  window.removeEventListener('beforeunload',beforeLeave);
  emit('dirty',false);
});
async function run(label, action) {
  if (busy.value) return;
  const session = captureAuthSession();
  busy.value = label;
  error.value = "";
  notice.value = "";
  const valid = () => alive && session();
  try {
    await action(valid);
  } catch (e) {
    if (valid()) error.value = e.message;
  } finally {
    if (valid()) busy.value = "";
  }
}
async function load(valid) {
  const id = projectId.value;
  linked.value = [];
  cards.value = [];
  drafts.value = {};
  conflicts.value = {};
  playback.value = "";
  if (!id) {
    linked.value = [];
    cards.value = [];
    playback.value = "";
    return;
  }
  const [videos, evidence] = await Promise.all([
    researchRequest(`/${id}/media`),
    researchRequest(`/${id}/evidence`),
  ]);
  if (!valid()) return;
  linked.value = videos;
  cards.value = evidence;
  drafts.value = Object.fromEntries(
    evidence.map((c) => [
      c.id,
      { note: c.note, tag: c.tag, confirmed: c.confirmed },
    ]),
  );
  if (!videos.some((m) => m.id === Number(mediaId.value)))
    mediaId.value = videos[0]?.id || "";
  playback.value = "";
  if (mediaId.value) await loadPlayback(mediaId.value, 0, valid);
}
function refresh() {
  return run("正在加载研究项目", async (valid) => {
    const data = await researchRequest();
    if (!valid()) return;
    projects.value = data;
    if (!project.value) throw new Error('工作区不存在或无权访问');
    await load(valid);
  });
}
function link() {
  return run("正在关联视频", async (valid) => {
    await researchRequest(`/${projectId.value}/media`, "POST", {
      mediaId: Number(linkId.value),
    });
    if (!valid()) return;
    mediaId.value = linkId.value;
    linkId.value = "";
    await load(valid);
    notice.value = "视频已关联";
  });
}
function unlink() {
  return run("正在解除关联", async (valid) => {
    await researchRequest(
      `/${projectId.value}/media/${mediaId.value}`,
      "DELETE",
    );
    if (valid()) await load(valid);
  });
}
async function loadPlayback(id, ms, valid) {
  const r = await apiRequest(`/media/playback?id=${id}`);
  if (!r.ok) throw new Error(await r.text());
  const source = await r.json();
  if (!valid()) return;
  pendingMs = ms;
  playback.value = source;
  mediaId.value = id;
  seekPending();
}
function seekPending() {
  if (player.value && player.value.readyState >= 1) {
    player.value.currentTime = pendingMs / 1000;
  }
}
function changeMedia() {
  playback.value = "";
  return run("正在加载视频", (valid) => loadPlayback(mediaId.value, 0, valid));
}
function play(id, ms) {
  return run("正在定位视频", (valid) => loadPlayback(id, ms, valid));
}
function adopt({mediaId: sourceMediaId, hit, source, quote}) {
  return run("正在采纳证据", async (valid) => {
    const card = await researchRequest(
      `/${projectId.value}/evidence`,
      "POST",
      evidenceInput(sourceMediaId, hit, source, quote),
    );
    if (!valid()) return;
    if (!cards.value.some((c) => c.id === card.id)) {
      cards.value.unshift(card);
      drafts.value[card.id] = {
        note: card.note,
        tag: card.tag,
        confirmed: card.confirmed,
      };
    }
    notice.value = `证据 #${card.id} 已保存；重复采纳会复用原卡`;
  });
}
function dismissDeleted(card) {
  cards.value=cards.value.filter(c=>c.id!==card.id);
  delete drafts.value[card.id];
  delete conflicts.value[card.id];
}
function resolveConflict(card, keepDraft) {
  const latest=conflicts.value[card.id];
  cards.value=cards.value.map(c=>c.id===card.id?latest:c);
  if(!keepDraft) drafts.value[card.id]={note:latest.note,tag:latest.tag,confirmed:latest.confirmed};
  delete conflicts.value[card.id];
}
function toggleQuickConfirm(card) {
  const nextConfirmed = !card.confirmed;
  return run(nextConfirmed ? "正在确认证据" : "正在取消核验", async (valid) => {
    const path=`/${projectId.value}/evidence/${card.id}`;
    try {
      const updated = await researchRequest(path+'/edit', 'POST', {
        note: card.note,
        tag: card.tag,
        confirmed: nextConfirmed,
        version: card.version
      });
      if (valid()) {
        cards.value = cards.value.map((c) => (c.id === card.id ? updated : c));
        drafts.value[card.id] = { note: updated.note, tag: updated.tag, confirmed: updated.confirmed };
        notice.value = nextConfirmed ? `证据 #${card.id} 已核验` : `证据 #${card.id} 已设为待核验`;
      }
    } catch (e) {
      if (e.status===404 && valid()) {
        conflicts.value[card.id]={deleted:true};
        editingCard.value=card.id;
        return;
      }
      if (e.status!==409) throw e;
      const latest=await researchRequest(path);
      if (valid()) {
        conflicts.value[card.id]=latest;
        editingCard.value=card.id;
      }
    }
  });
}
function save(card) {
  return run("正在保存证据", async (valid) => {
    let updated;
    const path=`/${projectId.value}/evidence/${card.id}`;
    try {
      updated = await researchRequest(path+'/edit', 'POST', {...drafts.value[card.id], version:card.version});
    } catch (e) {
      if (e.status===404) {
        if(valid()) conflicts.value[card.id]={deleted:true};
        return;
      }
      if(e.status!==409) throw e;
      try {
        const latest=await researchRequest(path);
        if(valid()) conflicts.value[card.id]=latest;
      } catch (lookupError) {
        if(lookupError.status!==404) throw lookupError;
        if(valid()) conflicts.value[card.id]={deleted:true};
      }
      return;
    }
    if (valid()) {
      cards.value = cards.value.map((c) => (c.id === card.id ? updated : c));
      notice.value = `证据 #${card.id} 已保存`;
    }
  });
}
function remove(card) {
  return run("正在删除证据卡", async (valid) => {
    await researchRequest(
      `/${projectId.value}/evidence/${card.id}?version=${card.version}`,
      "DELETE",
    );
    if (valid()) {
      cards.value = cards.value.filter((c) => c.id !== card.id);
      delete drafts.value[card.id];
    }
  });
}
function mediaName(id) {
  const source = linked.value.find((m) => m.id === id);
  return source ? mediaTitle(source) : `视频 #${id}`;
}
onMounted(() => {window.addEventListener('beforeunload',beforeLeave);refresh();});
</script>
