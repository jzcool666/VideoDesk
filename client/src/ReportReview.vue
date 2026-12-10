<template>
  <section class="report-review" aria-label="报告人工修订">
    <header class="review-header">
      <div>
        <h3>人工修订与核验</h3>
        <p class="hint">确认仅适用于当前版本，仍需对照右侧冻结证据与原视频核验。</p>
      </div>
      <div v-if="!editing" class="review-header-actions">
        <button class="primary" :disabled="locked" @click="begin">{{ latest ? '基于最新版本修订' : '编辑并保存人工版本' }}</button>
        <button :disabled="locked" @click="refresh">刷新修订历史</button>
        <button v-if="viewed" :disabled="locked" @click="showLatest">查看最新版本</button>
      </div>
    </header>

    <p v-if="!latest && !editing" class="hint">尚未保存人工版本。可先对照右侧来源核对原始草稿，再进入修订。</p>
    <p v-if="shown && !editing" class="banner">
      <strong>修订版本 {{ shown.number }}</strong> ·
      <span class="verification-badge" :class="{ confirmed: shown.status === 'CONFIRMED' }">
        {{ shown.status === 'CONFIRMED' ? '账户所有者已标记核验' : '待人工核验' }}
      </span>
      <span v-if="shown.number !== latest?.number">（历史版本）</span>
      <br />
      <span class="muted">{{ shown.createdAt?.replace('T', ' ') }} · {{ shown.note }}</span>
    </p>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <p v-if="notice" role="status" class="notice">{{ notice }}</p>
    <p v-if="busy" role="status" class="muted">{{ busy }}</p>

    <template v-if="!editing">
      <ul v-if="history.length" class="history">
        <li v-for="revision in history" :key="revision.number">
          <button
            :class="{ 'is-current': shown?.number === revision.number }"
            :disabled="locked"
            @click="open(revision.number)"
          >
            版本 {{ revision.number }} · {{ revision.status === 'CONFIRMED' ? '已标记核验' : '待核验' }} · {{ revision.createdAt?.replace('T', ' ') }}
          </button>
        </li>
      </ul>
      <template v-if="shown">
        <ReportDocument :content="shown.content" :disabled="locked" @citation="$emit('citation', $event)" />
        <div class="row-actions">
          <button :disabled="locked" @click="$emit('download', {format: 'markdown', revision: shown.number})">导出版本 {{ shown.number }} Markdown</button>
          <button :disabled="locked" @click="$emit('download', {format: 'html', revision: shown.number})">导出版本 {{ shown.number }} HTML</button>
        </div>
        <fieldset v-if="shown.status !== 'CONFIRMED' && shown.number === latest?.number" class="signoff-box" :disabled="locked">
          <legend>确认当前修订</legend>
          <label class="check"><input v-model="checked" type="checkbox">我已逐条核对正文及引用，确认此版本可交付</label>
          <label>核验说明<textarea v-model="note" rows="2" maxlength="1000" placeholder="记录核验范围、修正内容或仍需说明的局限" /></label>
          <button class="primary" :disabled="!checked || !note.trim() || locked" @click="confirm">确认版本 {{ shown.number }}</button>
        </fieldset>
      </template>
    </template>

    <form v-else class="revision-form" @submit.prevent="save">
      <p class="banner">正在基于 <strong>{{ baseRevision ? `人工版本 ${baseRevision}` : '原始 AI 草稿' }}</strong> 修订。</p>
      <p v-if="(latest?.number || 0) !== baseRevision" role="alert" class="error">另一页面已保存新版本。当前编辑仍保留；请先保留需用的文字，再取消编辑、查看最新版本并重新核对。</p>
      <fieldset :disabled="locked">
        <label>报告标题<input v-model="form.title" maxlength="160" required></label>

        <section v-for="(section, i) in form.sections" :key="i" class="editor-section">
          <div class="editor-section-head">
            <label>章节 {{ i + 1 }} 标题<input v-model="section.heading" maxlength="160" required></label>
            <button type="button" class="danger" :disabled="form.sections.length <= 1" @click="form.sections.splice(i, 1)">删除本章节</button>
          </div>

          <div v-for="(claim, j) in section.claims" :key="j" class="claim-editor">
            <div class="claim-editor-head">
              <label>结论 {{ j + 1 }}<textarea v-model="claim.text" rows="3" maxlength="2000" required /></label>
            </div>

            <div class="claim-linked-bar">
              <span class="muted">已关联冻结证据：</span>
              <span v-if="!claim.evidenceIds.length" class="hint">尚未关联（每条结论至少一项）</span>
              <span v-for="eid in claim.evidenceIds" :key="eid" class="linked-evidence-chip">
                <button type="button" class="text-button" @click="$emit('citation', eid)">引用 #{{ eid }}</button>
                <button type="button" class="chip-remove" :aria-label="`移除引用 #${eid}`" @click="removeEvidenceId(claim, eid)">×</button>
              </span>
            </div>

            <details class="evidence-picker">
              <summary>选择 / 调整关联冻结证据（已选 {{ claim.evidenceIds.length }} 项）</summary>
              <div class="evidence-picker-grid">
                <div v-for="frozen in detail.snapshot.evidence" :key="frozen.card.id" class="evidence-picker-item">
                  <label class="check">
                    <input v-model="claim.evidenceIds" type="checkbox" :value="frozen.card.id">
                    <span>引用 #{{ frozen.card.id }} · {{ frozen.filename }}</span>
                  </label>
                  <button type="button" class="text-button" @click="$emit('citation', frozen.card.id)">回看</button>
                </div>
              </div>
            </details>

            <div class="row-actions">
              <button type="button" class="text-button danger" :disabled="section.claims.length <= 1" @click="section.claims.splice(j, 1)">删除结论 {{ j + 1 }}</button>
            </div>
          </div>

          <div class="row-actions">
            <button type="button" :disabled="section.claims.length >= 10 || totalClaims >= 30" @click="section.claims.push({text: '', evidenceIds: []})">＋ 增加结论</button>
          </div>
        </section>

        <div class="row-actions">
          <button type="button" :disabled="form.sections.length >= 8 || totalClaims >= 30" @click="form.sections.push({heading: '', claims: [{text: '', evidenceIds: []}]})">＋ 增加章节</button>
        </div>

        <h4>局限与待核验</h4>
        <div v-for="(_, i) in form.limitations" :key="i" class="limitation-row">
          <label>局限 {{ i + 1 }}<textarea v-model="form.limitations[i]" rows="2" maxlength="1000" required /></label>
          <button type="button" class="text-button danger" @click="form.limitations.splice(i, 1)">删除此局限</button>
        </div>
        <button type="button" :disabled="form.limitations.length >= 12" @click="form.limitations.push('')">＋ 增加局限说明</button>

        <label>修订说明<textarea v-model="note" rows="2" maxlength="1000" required placeholder="说明本次修订或核对的内容" /></label>
        <p v-if="missingCitations" class="error">每条结论至少关联一项冻结证据。</p>
        <div class="row-actions">
          <button type="submit" class="primary" :disabled="!note.trim() || missingCitations || (latest?.number || 0) !== baseRevision">保存为待核验版本</button>
          <button type="button" @click="cancel">取消编辑</button>
        </div>
      </fieldset>
    </form>
  </section>
</template>
<script setup>
// 报告人工修订界面。支持紧凑的已关联证据标签与按需展开的网格勾选器。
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
function removeEvidenceId(claim, id) {
  claim.evidenceIds = claim.evidenceIds.filter(item => item !== id);
}
watch(editing, value => emit('editing', value));
function beforeLeave(event) { if (editing.value) { event.preventDefault(); event.returnValue = ''; } }
onMounted(() => { refresh(); window.addEventListener('beforeunload', beforeLeave); });
onUnmounted(() => { review.dispose(); window.removeEventListener('beforeunload', beforeLeave); emit('editing', false); });
</script>
