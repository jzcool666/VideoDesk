<template>
  <aside
    v-if="visible"
    ref="dockPanel"
    class="reader-questions reader-questions-dock panel"
    aria-label="选段问答"
    tabindex="-1"
  >
    <header class="panel-heading dock-header">
      <div class="dock-title-group">
        <h2>选段问答</h2>
        <span class="small-count">{{ rows.length }}</span>
      </div>
      <button type="button" class="close-btn text-button" aria-label="关闭选段问答" @click="closePanel">×</button>
    </header>

    <form v-if="selection" class="question-compose-form" @submit.prevent="submit">
      <div class="question-context-chip">
        <span>{{ selection.source==='FRAME'?'视频画面':selection.source==='ASR'?'语音原文':selection.source==='SUBTITLE'?'用户导入字幕':'画面文字' }}</span>
        <time>{{ selection.source==='FRAME' && selection.timestampMs!=null?time(selection.timestampMs):`${time(selection.startMs)}–${time(selection.endMs)}` }}</time>
      </div>
      <template v-if="selection.source==='FRAME'">
        <img class="question-frame-preview" :src="selection.previewUrl" alt="本次提问的原视频画面" />
        <p class="hint">{{ selection.timestampMs==null?'旧画面仅能定位到所属片段。':'依据真实抽帧时间回看。' }}</p>
      </template>
      <label v-else>提问范围<textarea v-model="selection.quote" rows="4" maxlength="12000" :disabled="submitting" /></label>
      <ReadingSuggestions v-if="selection.source!=='FRAME'" :media-id="mediaId" :document="document" :selection="selection" :disabled="submitting || stale" @choose="question=$event" />
      <label>你的问题<textarea v-model="question" rows="2" maxlength="500" :disabled="submitting" :placeholder="selection.source==='FRAME'?'希望了解这张画面中的什么内容？':'希望进一步了解这段原文的什么内容？'" /></label>
      <div class="row-actions">
        <button class="primary" :disabled="submitting || loading || active() || stale || (selection.source!=='FRAME' && (!selection.quote.trim() || selection.quote.length>12000)) || !question.trim()">{{ submitting?'正在提交…':'提交问题' }}</button>
        <span class="hint">{{ selection.source==='FRAME'?'仅发送这一张画面':'仅依据所选原文回答' }}</span>
      </div>
    </form>

    <div class="question-history-heading">
      <h3>本视频问答 <span class="muted">{{ rows.length }}</span></h3>
      <button type="button" :disabled="loading || submitting" @click="load">重新读取</button>
    </div>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="stale" class="warning" role="alert">视频解析已更新，请关闭面板并重新加载阅读页。</p>
    <p v-if="loading" class="hint" role="status">正在读取问答…</p>
    <p v-else-if="!rows.length" class="hint">还没有问答，划选原文或点击「就此段提问」即可开始。</p>

    <div class="question-records-list">
      <article v-for="row in rows" :key="row.id" class="question-record">
        <header>
          <h3>{{ row.selection.question }}</h3>
          <button type="button" class="text-button time-pill" @click="seek(row.selection.chapterId,row.selection.frame?.timestampMs)">
            {{ row.selection.frame?.timestampMs!=null?time(row.selection.frame.timestampMs):`${time(row.selection.startMs)}–${time(row.selection.endMs)}` }} ↗
          </button>
        </header>
        <ReadingFrame v-if="row.selection.source==='FRAME'" :media-id="mediaId" :source-version="row.sourceVersion" :question-id="row.id" :chapter-id="row.selection.chapterId" :index="row.selection.frame.index" :timestamp-ms="row.selection.frame.timestampMs" label="回答所依据的原视频画面" @enlarge="(url,meta)=>$emit('enlarge',url,meta)" @seek="seek(row.selection.chapterId,$event)" @stale="$emit('stale')" />
        <details v-else class="question-selection"><summary>所选原文 · {{ row.selection.source }}</summary><blockquote>{{ row.selection.quote }}</blockquote></details>
        <p v-if="['QUEUED','RUNNING'].includes(row.status)" class="hint" role="status">{{ row.status==='QUEUED'?'等待回答…':'正在回答…' }} 可继续浏览原文，回答会保留。</p>
        <template v-if="row.answer">
          <p class="eyebrow">{{ row.selection.source==='FRAME'?'AI 画面解读 · 仍需核验':'AI 回答 · 仍需核验' }}<span v-if="row.answer.insufficient"> · {{ row.selection.source==='FRAME'?'画面信息不足':'选段信息不足' }}</span></p>
          <p class="question-answer">{{ readableAnalysisTime(row.answer.answer) }}</p>
          <section v-for="(citation,i) in row.answer.citations" :key="i" class="question-citation">
            <blockquote>{{ citation.quote }}</blockquote>
            <div class="row-actions">
              <button type="button" class="text-button" @click="seek(row.selection.chapterId)">回看原片段</button>
              <button type="button" class="text-button" @click="adopt(row,citation)">采纳为证据</button>
            </div>
          </section>
        </template>
        <div v-if="row.status==='FAILED'">
          <p class="error" role="alert">{{ row.error }}</p>
          <button type="button" :disabled="submitting || active() || stale || row.attempt>=3" @click="retry(row)">{{ row.attempt>=3?'已达到重试上限':'重试回答' }}</button>
        </div>
      </article>
    </div>
  </aside>
</template>
<script setup>
// 将选中的文字或帧交给阅读问答，以伴随侧栏形态展示历史回答与即时定位。
import {nextTick,onMounted,onUnmounted,ref,watch} from 'vue';
import {useReadingQuestions} from './useReadingQuestions.js';
import {readingTime as time,readableAnalysisTime} from './readingTime.js';
import ReadingSuggestions from './ReadingSuggestions.vue';
import ReadingFrame from './ReadingFrame.vue';
const props=defineProps({mediaId:{type:Number,required:true},document:Object});
const emit=defineEmits(['seek','adopt','stale','enlarge','visibility']);
const visible=ref(false),dockPanel=ref(null),selection=ref(null),question=ref('');
const questions=useReadingQuestions({mediaId:()=>props.mediaId,document:()=>props.document});
const {rows,loading,submitting,error,stale,active,load,retry}=questions;

watch(()=>props.document,()=>{
  closePanel();
  questions.load();
},{immediate:true});
watch(stale,value=>{if(value)emit('stale');});
watch(visible,value=>emit('visibility',value));

async function open(next,preset='') {
  if(next){selection.value={...next};question.value=preset;}
  else selection.value=null;
  visible.value=true;
  await nextTick();
  dockPanel.value?.focus({preventScroll:true});
}
function closePanel() {
  visible.value=false;
  selection.value=null;
}
function onKeydown(event) {
  if(event.key==='Escape' && visible.value) {
    event.preventDefault();
    closePanel();
  }
}
async function submit(){if(await questions.ask(selection.value,question.value))question.value='';}
function adopt(row,citation){emit('adopt',row.selection,citation.quote);}
function seek(chapter,timestamp){
  emit('seek',chapter,timestamp);
  if(typeof window!=='undefined' && window.innerWidth<=1100) closePanel();
}
onMounted(()=>window.addEventListener('keydown',onKeydown));
onUnmounted(()=>{window.removeEventListener('keydown',onKeydown);questions.dispose();});
defineExpose({open,close:closePanel});
</script>
