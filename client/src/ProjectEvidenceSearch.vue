<template>
  <section class="project-search" aria-label="项目统一检索">
    <h3>跨视频查找证据</h3>

    <fieldset :disabled="disabled || busy">
      <legend>检索范围（已选 {{ selected.length }} / 最多5份）</legend>
      <label v-for="source in sources" :key="source.id" class="source-choice">
        <input v-model="selected" type="checkbox" :value="source.id" :disabled="!selected.includes(source.id) && selected.length >= 5">
        {{ mediaTitle(source) }} · 视频 #{{ source.id }}
      </label>
      <button type="button" :disabled="sources.length > 5" @click="selected = sources.map(s => s.id)">选择全部资料</button>
      <button type="button" :disabled="!currentMediaId" @click="selected = [Number(currentMediaId)]">只检索当前视频</button>
    </fieldset>
    <form @submit.prevent="search">
      <label>项目检索问题<input v-model="query" maxlength="500" required :disabled="disabled || busy" placeholder="例如：各访谈如何描述研究目的、发现和局限？"></label>
      <button :disabled="disabled || busy || !query.trim() || !selected.length || selected.length > 5">检索所选视频证据</button>
    </form>
    <p v-if="busy" role="status">正在检索，返回结果会保留各自的视频来源……</p>
    <p v-if="error" role="alert" class="error">{{ error }}</p>
    <template v-if="result">
      <h4>本次结果：{{ result.query }}</h4>
      <p v-for="warning in result.warnings" :key="warning" class="warning">{{ warning }}</p>
      <ul class="source-states"><li v-for="source in result.sources" :key="source.mediaId">
        <strong>{{ source.filename }} · 视频 #{{ source.mediaId }}</strong>：
        {{ statusLabel(source.status) }} · {{ source.message }}
        <span v-if="source.status === 'SEARCHED'"> · {{ source.hitCount }} 个候选</span>
      </li></ul>
      <p v-if="!result.hits.length">本次没有可采纳的候选。请查看各视频状态，或缩短为更明确的关键词后重试。</p>
      <p v-else class="hint">每份资料最多3个候选，按相关性排列。相关性不代表结论可信度。</p>
      <article v-for="candidate in result.hits" :key="`${candidate.mediaId}:${candidate.evidence.startMs}:${candidate.evidence.endMs}`" class="candidate">
        <header class="candidate-heading">
          <div>
            <h4>{{ candidate.filename }} · 视频 #{{ candidate.mediaId }}</h4>
            <span class="candidate-time">{{ timeLabel(candidate.evidence.startMs) }}–{{ timeLabel(candidate.evidence.endMs) }}</span>
            <span v-if="candidate.evidence.transcript" class="tag">ASR</span>
            <span v-if="candidate.evidence.ocrTexts?.length" class="tag">OCR</span>
          </div>
          <button :disabled="disabled || busy" @click="$emit('play',candidate.mediaId,candidate.evidence.startMs)">回看此片段</button>
        </header>
        <blockquote v-if="candidate.evidence.transcript" class="quote-scroll" tabindex="0" role="region" :aria-label="`${candidate.filename} ${timeLabel(candidate.evidence.startMs)} 完整原文`">{{ candidate.evidence.transcript }}</blockquote>
        <blockquote v-for="(text,i) in candidate.evidence.ocrTexts" :key="i" class="quote-scroll" tabindex="0">
          <small>画面文字 {{ i + 1 }}</small>{{ text }}
        </blockquote>
        <footer class="row-actions candidate-actions">
          <button v-if="candidate.evidence.transcript" :disabled="disabled || busy" @click="$emit('adopt',projectHitAdoption(candidate,'ASR',candidate.evidence.transcript))">采纳此视频语音证据</button>
          <button v-for="(text,i) in candidate.evidence.ocrTexts" :key="i" :disabled="disabled || busy"
            @click="$emit('adopt',projectHitAdoption(candidate,'OCR',text))">采纳此视频画面证据<span v-if="candidate.evidence.ocrTexts.length > 1">{{ i + 1 }}</span></button>
        </footer>
      </article>
    </template>
  </section>
</template>
<script setup>
// 用户在项目内选视频、输入问题并查看各来源命中。采纳和播放分别向工作区发送所选命中的来源信息。
import {onUnmounted, watch} from 'vue';
import {timeLabel} from './researchApi.js';
import {mediaTitle} from './mediaTitle.js';
import {useProjectEvidenceSearch,projectHitAdoption} from './useProjectEvidenceSearch.js';
const props=defineProps({projectId:{type:Number,required:true},sources:{type:Array,required:true},currentMediaId:[Number,String],disabled:Boolean});
defineEmits(['play','adopt']);
const workspace=useProjectEvidenceSearch({projectId:()=>props.projectId,sources:()=>props.sources});
const {selected,query,result,busy,error,search}=workspace;
watch(()=>[props.projectId,props.sources.map(s=>s.id).join(',')],()=>workspace.reset(),{immediate:true});
onUnmounted(()=>workspace.dispose());
function statusLabel(status) {return {SEARCHED:'已检索',NOT_READY:'尚未解析',EMPTY:'没有可检索文字',FAILED:'检索未完成'}[status] || status;}
</script>
