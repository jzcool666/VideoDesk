<template>
  <section class="report-review" aria-label="报告人工修订">
    <h3>人工修订与核验</h3>
    <p v-if="!latest">尚未保存人工版本。可先核对原始草稿，再进入修订。</p>
    <p v-if="shown" class="banner">
      正在查看修订版本 {{ shown.number }} · {{ shown.status === 'CONFIRMED' ? '账户所有者已标记核验' : '待人工核验' }}
      <span v-if="shown.number !== latest?.number">（历史版本）</span><br>
      {{ shown.createdAt?.replace('T', ' ') }} · {{ shown.note }}
    </p>
    <p class="hint">确认仅适用于当前版本，仍需对照原文核验。</p>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <p v-if="notice" role="status">{{ notice }}</p>
    <p v-if="busy" role="status">{{ busy }}</p>
    <template v-if="!editing">
      <button :disabled="locked" @click="begin">{{ latest ? '基于最新版本修订' : '编辑并保存人工版本' }}</button>
      <button :disabled="locked" @click="refresh">刷新修订历史</button>
      <button v-if="viewed" :disabled="locked" @click="showLatest">查看最新版本</button>
      <ul class="history"><li v-for="revision in history" :key="revision.number">
        <button :disabled="locked" @click="open(revision.number)">版本 {{ revision.number }} · {{ revision.status === 'CONFIRMED' ? '已标记核验' : '待核验' }} · {{ revision.createdAt?.replace('T', ' ') }}</button>
      </li></ul>
      <template v-if="shown">
        <ReportDocument :content="shown.content" :disabled="locked" @citation="$emit('citation', $event)" />
        <button :disabled="locked" @click="$emit('download', {format: 'markdown', revision: shown.number})">导出版本 {{ shown.number }} Markdown</button>
        <button :disabled="locked" @click="$emit('download', {format: 'html', revision: shown.number})">导出版本 {{ shown.number }} HTML</button>
        <fieldset v-if="shown.status !== 'CONFIRMED' && shown.number === latest?.number" :disabled="locked">
          <legend>确认当前修订</legend>
          <label class="check"><input v-model="checked" type="checkbox">我已逐条核对正文及引用，确认此版本可交付</label>
          <label>核验说明<textarea v-model="note" rows="2" maxlength="1000" placeholder="记录核验范围、修正内容或仍需说明的局限" /></label>
          <button :disabled="!checked || !note.trim() || locked" @click="confirm">确认版本 {{ shown.number }}</button>
        </fieldset>
      </template>
    </template>
    <form v-else @submit.prevent="save">
      <p>正在基于{{ baseRevision ? `人工版本 ${baseRevision}` : '原始 AI 草稿' }}修订。</p>
      <p v-if="(latest?.number || 0) !== baseRevision" role="alert" class="error">另一页面已保存新版本。当前编辑仍保留；请先保留需用的文字，再取消编辑、查看最新版本并重新核对。</p>
      <fieldset :disabled="locked">
        <label>报告标题<input v-model="form.title" maxlength="160" required></label>
        <section v-for="(section, i) in form.sections" :key="i" class="editor-section">
          <label>章节 {{ i + 1 }} 标题<input v-model="section.heading" maxlength="160" required></label>
          <div v-for="(claim, j) in section.claims" :key="j" class="claim-editor">
            <label>结论 {{ j + 1 }}<textarea v-model="claim.text" rows="3" maxlength="2000" required /></label>
            <p>关联冻结证据（至少一项）</p>
            <label v-for="frozen in detail.snapshot.evidence" :key="frozen.card.id" class="check">
              <input v-model="claim.evidenceIds" type="checkbox" :value="frozen.card.id">引用 #{{ frozen.card.id }} · {{ frozen.filename }}
              <button type="button" @click="$emit('citation', frozen.card.id)">回看</button>
            </label>
            <button type="button" :disabled="section.claims.length <= 1" @click="section.claims.splice(j, 1)">删除结论 {{ j + 1 }}</button>
          </div>
          <button type="button" :disabled="section.claims.length >= 10 || totalClaims >= 30" @click="section.claims.push({text: '', evidenceIds: []})">增加结论</button>
          <button type="button" :disabled="form.sections.length <= 1" @click="form.sections.splice(i, 1)">删除本章节</button>
        </section>
        <button type="button" :disabled="form.sections.length >= 8 || totalClaims >= 30" @click="form.sections.push({heading: '', claims: [{text: '', evidenceIds: []}]})">增加章节</button>
        <h4>局限与待核验</h4>
        <div v-for="(_, i) in form.limitations" :key="i">
          <label>局限 {{ i + 1 }}<textarea v-model="form.limitations[i]" rows="2" maxlength="1000" required /></label>
          <button type="button" @click="form.limitations.splice(i, 1)">删除此局限</button>
        </div>
        <button type="button" :disabled="form.limitations.length >= 12" @click="form.limitations.push('')">增加局限说明</button>
        <label>修订说明<textarea v-model="note" rows="2" maxlength="1000" required placeholder="说明本次修订或核对的内容" /></label>
        <p v-if="missingCitations" class="error">每条结论至少关联一项冻结证据。</p>
        <button type="submit" :disabled="!note.trim() || missingCitations || (latest?.number || 0) !== baseRevision">保存为待核验版本</button>
        <button type="button" @click="cancel">取消编辑</button>
      </fieldset>
    </form>
  </section>
</template>
<script setup>
// 报告人工修订界面。编辑中的副本、服务器已存版本和核验确认是三个状态，具体保存逻辑在 useReportReview。
import { computed, onMounted, onUnmounted, watch } from 'vue';
import ReportDocument from './ReportDocument.vue';
import { useReportReview } from './useReportReview.js';
const props = defineProps({detail: {type: Object, required: true}, projectId: {type: Number, required: true}, disabled: Boolean});
const emit = defineEmits(['changed', 'citation', 'download', 'editing']);
const review = useReportReview({detail: () => props.detail, projectId: () => props.projectId, changed: () => emit('changed')});
const {editing, form, baseRevision, note, checked, history, viewed, latest, shown, busy, error, notice,
  begin, cancel, save, confirm, open, refresh, showLatest} = review;
const locked = computed(() => props.disabled || !!busy.value);
const totalClaims = computed(() => form.value?.sections.reduce((n,s) => n+s.claims.length, 0) || 0);
const missingCitations = computed(() => form.value?.sections.some(s => s.claims.some(c => !c.evidenceIds.length)));
watch(editing, value => emit('editing', value));
function beforeLeave(event) { if (editing.value) { event.preventDefault(); event.returnValue = ''; } }
onMounted(() => { refresh(); window.addEventListener('beforeunload', beforeLeave); });
onUnmounted(() => { review.dispose(); window.removeEventListener('beforeunload', beforeLeave); emit('editing', false); });
</script>
