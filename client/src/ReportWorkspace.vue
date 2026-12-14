<template>
  <section class="reports" aria-label="研究报告">
    <h3>基于证据的研究报告</h3>
    <p>选择已保存并确认的证据卡。提交后，原文、批注和版本会固定在报告中。</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="pollError" class="error" role="alert">{{ pollError }}</p>
    <p v-if="notice" role="status">{{ notice }}</p>
    <p v-if="!confirmed.length">
      还没有已确认的证据卡。请先回看视频、核验原文并保存确认标记。
    </p>
    <p v-if="confirmed.length" role="status">已选 {{ selected.length }}/20 张 · {{ evidenceLength }}/40000 字</p>
    <p v-if="evidenceLength>40000" class="warning">所选原文与批注超出字数限制，请减少证据。</p>
    <div v-if="confirmed.length" class="report-choices">
      <label v-for="card in confirmed" :key="card.id" class="choice">
        <input
          v-model="selected"
          type="checkbox"
          :value="card.id"
          :disabled="!!busy || !!pending || (!selected.includes(card.id) && selected.length>=20)"
        />
        <span class="choice-body">
          <span class="choice-heading">
            <strong>使用证据 #{{ card.id }}</strong>
            <span>{{ mediaTitle(sources.find(m=>m.id===card.mediaId) || {}) }}</span>
            <time>{{ timeLabel(card.startMs) }}</time>
            <span class="tag">{{ card.tag || card.source }}</span>
            <small>版本 {{ card.version }}</small>
          </span>
          <span class="choice-quote">{{ card.quote }}</span>
        </span>
      </label>
    </div>
    <div class="row-actions">
      <button class="primary"
        :disabled="!!busy || (!pending && (!selected.length || evidenceLength>40000))"
        @click="submit"
      >
        {{ pending ? "重试上次提交" : "生成研究报告" }}
      </button>
      <button :disabled="!!busy" @click="reload">刷新报告历史</button>
      <button v-if="pending" :disabled="!!busy" @click="pending = null">
        放弃提交重试，重新选择
      </button>
    </div>
    <p v-if="pending" class="hint">
      上次提交状态可能尚未确定；重试使用同一提交标识，不会新建重复任务。
    </p>
    <p v-if="busy" role="status">{{ busy }}</p>
    <h4>报告历史</h4>
    <p v-if="!history.length">尚无报告。</p>
    <ul class="report-history">
      <li v-for="report in history" :key="report.id">
        <button :aria-current="detail?.task.id === report.id ? 'true' : undefined" :disabled="!!busy" @click="open(report.id)">
          报告 #{{ report.id }} · {{ statusLabel(report.status) }} ·
          {{ report.createdAt?.replace("T", " ") }}
        </button>
      </li>
    </ul>
    <article v-if="detail" class="report-detail">
      <h4>
        报告 #{{ detail.task.id }} · {{ statusLabel(detail.task.status) }}
      </h4>
      <p>冻结研究问题：{{ detail.snapshot.question }}</p>
      <p
        v-if="
          detail.task.status === 'QUEUED' || detail.task.status === 'RUNNING'
        "
        role="status"
      >
        后台处理中，可离开页面。刷新后会恢复任务状态；已尝试
        {{ detail.task.attempts }} 次。
      </p>
      <p v-if="detail.task.errorMessage" class="error">
        {{ detail.task.errorMessage }}
      </p>
      <button
        v-if="detail.task.status === 'FAILED'"
        :disabled="!!busy"
        @click="retry"
      >
        按原冻结证据重试报告
      </button>
      <template v-if="detail.result">
        <p class="review-warning">
          原始生成内容为 AI 草稿；人工核验状态以各修订版本为准。时间为片段区间。
        </p>
        <ReportReview
          :key="detail.task.id"
          :detail="detail"
          :project-id="project.id"
          :disabled="!!busy"
          @changed="reload"
          @citation="citation"
          @download="download"
          @editing="reviewEditing = $event"
        />
        <details>
          <summary>查看原始 AI 草稿（保留生成结果）</summary>
          <ReportDocument :content="detail.result" :disabled="!!busy" @citation="citation" />
          <button :disabled="!!busy" @click="download({format: 'markdown'})">导出原始草稿 Markdown</button>
          <button :disabled="!!busy" @click="download({format: 'html'})">导出原始草稿 HTML</button>
        </details>
        <details class="generation-info"><summary>生成信息</summary><p class="hint">
          模型：{{ detail.model }} · 输入 {{ detail.inputTokens ?? "未提供" }} /
          输出 {{ detail.outputTokens ?? "未提供" }} tokens；以平台账单为准。
        </p></details>
      </template>
      <video
        v-if="playback"
        ref="player"
        :src="playback"
        controls
        preload="metadata"
        @loadedmetadata="seek"
      />
      <h4>提交时的证据快照</h4>
      <details
        v-for="frozen in detail.snapshot.evidence"
        :key="frozen.card.id"
        :open="focused === frozen.card.id"
      >
        <summary>
          冻结证据 #{{ frozen.card.id }} · 版本 {{ frozen.card.version }} ·
          {{ frozen.filename }}
        </summary>
        <p v-if="hasChanged(frozen.card)" class="hint">
          当前证据卡已修改或删除，此处保留提交时的版本。
        </p>
        <p>
          {{ timeLabel(frozen.card.startMs) }}–{{
            timeLabel(frozen.card.endMs)
          }}
          · {{ frozen.card.source }}
        </p>
        <blockquote>{{ frozen.card.quote }}</blockquote>
        <p>冻结批注：{{ frozen.card.note || "无" }}</p>
        <p>标签：{{ frozen.card.tag || "无" }} · 提交时已确认</p>
        <button :disabled="!!busy" @click="citation(frozen.card.id)">
          回看冻结证据 #{{ frozen.card.id }}
        </button>
      </details>
    </article>
  </section>
</template>

<script setup>
// 选取已确认的证据并提交报告，随后读取生成状态和详情。
// 查看引用时沿 citation、seek 对回来源材料和视频位置。
import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import { apiRequest, captureAuthSession } from "./api";
import { researchRequest, timeLabel } from "./researchApi";
import {mediaTitle} from './mediaTitle.js';
import ReportDocument from "./ReportDocument.vue";
import ReportReview from "./ReportReview.vue";
import { reportDetailIsCurrent } from "./useReportReview.js";
const props = defineProps({
  project: { type: Object, required: true },
  cards: { type: Array, required: true },
  sources:{type:Array,default:()=>[]},
  active: {type:Boolean,default:true},
});
const emit = defineEmits(['editing']);
const history = ref([]),
  detail = ref(null),
  selected = ref([]),
  pending = ref(null),
  error = ref(""),
  pollError = ref(""),
  notice = ref(""),
  busy = ref(""),
  focused = ref(null),
  playback = ref(""),
  player = ref(null);
const reviewEditing = ref(false);
watch(reviewEditing, value => emit('editing', value));
const confirmed = computed(() => props.cards.filter((c) => c.confirmed));
const evidenceLength=computed(()=>confirmed.value.filter(c=>selected.value.includes(c.id))
  .reduce((sum,c)=>sum+c.quote.length+(c.note?.length || 0),0));
// 比较页只传回卡片编号。这里把用户的选择应用到报告表单，再由 submit 按版本提交。
function chooseEvidence(ids) {
  if (busy.value || pending.value || reviewEditing.value) {
    window.alert('请先完成当前报告操作，再从对照表选择证据。');
    return false;
  }
  selected.value=ids.filter(id=>confirmed.value.some(c=>c.id===id));
  return true;
}
defineExpose({chooseEvidence});
watch(confirmed, (items) => {
  selected.value = selected.value.filter((id) =>
    items.some((c) => c.id === id),
  );
});
let alive = true,
  timer = null,
  polling = false,
  targetId = null,
  pendingMs = 0;
const prefix = `/${props.project.id}/reports`;
async function action(label, work) {
  if (busy.value) return;
  const session = captureAuthSession();
  const valid = () => alive && session();
  busy.value = label;
  error.value = "";
  notice.value = "";
  try {
    await work(valid);
  } catch (e) {
    if (valid()) error.value = e.message;
  } finally {
    if (valid()) busy.value = "";
  }
}
async function fetchDetail(id, valid) {
  const value = await researchRequest(`${prefix}/${id}`);
  if (
    valid() &&
    targetId === id &&
    reportDetailIsCurrent(detail.value, value)
  )
    detail.value = value;
}
async function load(valid) {
  const items = await researchRequest(prefix);
  if (!valid()) return;
  history.value = items;
  if (targetId === null && items.length) targetId = items[0].id;
  if (targetId !== null) await fetchDetail(targetId, valid);
}
function reload() {
  return action("正在加载报告历史", load);
}
function open(id) {
  if (reviewEditing.value && id !== targetId && !window.confirm("当前修订尚未保存，确定离开并丢弃编辑吗？")) return;
  return action("正在打开历史报告", async (valid) => {
    targetId = id;
    focused.value = null;
    playback.value = "";
    await fetchDetail(id, valid);
  });
}
function submit() {
  if (reviewEditing.value && !window.confirm("当前修订尚未保存，确定离开并丢弃编辑吗？")) return;
  return action("正在提交报告", async (valid) => {
    if (!pending.value) {
      const refs = confirmed.value
        .filter((c) => selected.value.includes(c.id))
        .map((c) => ({ id: c.id, version: c.version }));
      if (!refs.length) throw new Error("请选择至少一张已确认的证据卡");
      pending.value = { requestKey: crypto.randomUUID(), evidence: refs };
    }
    let task;
    try {
      task = await researchRequest(prefix, "POST", pending.value);
    } catch (e) {
      if (valid() && e.status >= 400 && e.status < 500) pending.value = null;
      throw e;
    }
    if (!valid()) return;
    pending.value = null;
    targetId = task.id;
    notice.value = `报告 #${task.id} 已提交，可离开页面等待`;
    await load(valid);
  });
}
function retry() {
  return action("正在重新排队", async (valid) => {
    await researchRequest(`${prefix}/${detail.value.task.id}/retry`, "POST", {
      version: detail.value.task.version,
    });
    if (valid()) await load(valid);
  });
}
function citation(id) {
  return action("正在定位冻结证据", async (valid) => {
    const frozen = detail.value.snapshot.evidence.find((e) => e.card.id === id);
    if (!frozen) throw new Error("引用不存在");
    const r = await apiRequest(`/media/playback?id=${frozen.card.mediaId}`);
    if (!r.ok) throw new Error(await r.text());
    const source = await r.json();
    if (valid()) {
      focused.value = id;
      pendingMs = frozen.card.startMs;
      playback.value = source;
      seek();
    }
  });
}
function seek() {
  if (player.value && player.value.readyState >= 1)
    player.value.currentTime = pendingMs / 1000;
}
// 报告显示提交时冻结的证据。这里拿当前卡片与快照比对，让读者知道工作区后来是否改过这张卡。
function hasChanged(card) {
  const live = props.cards.find((c) => c.id === card.id);
  return !live || live.version !== card.version;
}
function download({format = "markdown", revision = null} = {}) {
  return action("正在导出报告", async (valid) => {
    const reportId = detail.value.task.id;
    const suffix = revision === null ? "" : `/revisions/${revision}`;
    const r = await apiRequest(
      `/research/projects${prefix}/${reportId}${suffix}/${format}`,
    );
    if (!r.ok) throw new Error(await r.text());
    const text = await r.text();
    if (!valid()) return;
    const url = URL.createObjectURL(
      new Blob([text], { type: `text/${format};charset=utf-8` }),
    );
    const a = document.createElement("a");
    a.href = url;
    a.download = `research-report-${reportId}-${revision === null ? "ai" : `r${revision}`}.${format === "html" ? "html" : "md"}`;
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
    notice.value = "研究报告已导出";
  });
}
function statusLabel(status) {
  return (
    {
      QUEUED: "等待生成",
      RUNNING: "正在生成",
      COMPLETED: "已生成草稿",
      FAILED: "生成失败",
    }[status] || status
  );
}
watch(() => props.active, active => {if (active) reload(); else player.value?.pause();});
onMounted(() => {
  reload();
  timer = setInterval(async () => {
    if (polling || busy.value || !alive || !props.active) return;
    polling = true;
    const session = captureAuthSession();
    try {
      await load(() => alive && session());
      if (alive && session()) pollError.value = "";
    } catch (e) {
      if (alive && session()) pollError.value = e.message;
    } finally {
      polling = false;
    }
  }, 3000);
});
onUnmounted(() => {
  alive = false;
  clearInterval(timer);
  emit('editing', false);
});
</script>
