<template>
  <dialog ref="dialog" class="reader-questions" aria-label="选段问答" @close="selection=null">
    <header class="panel-heading"><h2>选段问答</h2><button type="button" aria-label="关闭选段问答" @click="dialog.close()">×</button></header>
    <form v-if="selection" @submit.prevent="submit">
      <p class="hint">{{ selection.source==='FRAME'?'视频画面':selection.source==='ASR'?'语音原文':selection.source==='SUBTITLE'?'用户导入字幕':'画面文字' }} · {{ selection.source==='FRAME' && selection.timestampMs!=null?time(selection.timestampMs):`${time(selection.startMs)}–${time(selection.endMs)}` }}</p>
      <template v-if="selection.source==='FRAME'"><img class="question-frame-preview" :src="selection.previewUrl" alt="本次提问的原视频画面" /><p class="hint">{{ selection.timestampMs==null?'旧画面仅能定位到所属片段。':'依据真实抽帧时间回看。' }}</p></template>
      <label v-else>提问范围<textarea v-model="selection.quote" rows="4" maxlength="12000" :disabled="submitting" /></label>
      <ReadingSuggestions v-if="selection.source!=='FRAME'" :media-id="mediaId" :document="document" :selection="selection" :disabled="submitting || stale" @choose="question=$event" />
      <label>你的问题<textarea v-model="question" rows="2" maxlength="500" :disabled="submitting" :placeholder="selection.source==='FRAME'?'希望了解这张画面中的什么内容？':'希望进一步了解这段原文的什么内容？'" /></label>
      <div class="row-actions"><button class="primary" :disabled="submitting || loading || active() || stale || (selection.source!=='FRAME' && (!selection.quote.trim() || selection.quote.length>12000)) || !question.trim()">{{ submitting?'正在提交…':'提交问题' }}</button><span class="hint">{{ selection.source==='FRAME'?'仅发送这一张画面':'仅依据所选原文回答' }}</span></div>
    </form>
    <div class="question-history-heading"><h3>本视频问答 <span class="muted">{{ rows.length }}</span></h3><button type="button" :disabled="loading || submitting" @click="load">重新读取</button></div>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="stale" class="warning" role="alert">视频解析已更新，请关闭窗口并重新加载阅读页。</p>
    <p v-if="loading" class="hint" role="status">正在读取问答…</p>
    <p v-else-if="!rows.length" class="hint">还没有问答，从原文旁的「就此段提问」开始。</p>
    <article v-for="row in rows" :key="row.id" class="question-record">
      <header><h3>{{ row.selection.question }}</h3><button class="text-button" @click="seek(row.selection.chapterId,row.selection.frame?.timestampMs)">{{ row.selection.frame?.timestampMs!=null?time(row.selection.frame.timestampMs):`${time(row.selection.startMs)}–${time(row.selection.endMs)}` }} ↗</button></header>
      <ReadingFrame v-if="row.selection.source==='FRAME'" :media-id="mediaId" :source-version="row.sourceVersion" :question-id="row.id" :chapter-id="row.selection.chapterId" :index="row.selection.frame.index" :timestamp-ms="row.selection.frame.timestampMs" label="回答所依据的原视频画面" @enlarge="(url,meta)=>$emit('enlarge',url,meta)" @seek="seek(row.selection.chapterId,$event)" @stale="$emit('stale')" />
      <details v-else class="question-selection"><summary>所选原文 · {{ row.selection.source }}</summary><blockquote>{{ row.selection.quote }}</blockquote></details>
      <p v-if="['QUEUED','RUNNING'].includes(row.status)" class="hint" role="status">{{ row.status==='QUEUED'?'等待回答…':'正在回答…' }} 可关闭窗口，回答会保留。</p>
      <template v-if="row.answer">
        <p class="eyebrow">{{ row.selection.source==='FRAME'?'AI 画面解读 · 仍需核验':'AI 回答 · 仍需核验' }}<span v-if="row.answer.insufficient"> · {{ row.selection.source==='FRAME'?'画面信息不足':'选段信息不足' }}</span></p>
        <p class="question-answer">{{ readableAnalysisTime(row.answer.answer) }}</p>
        <section v-for="(citation,i) in row.answer.citations" :key="i" class="question-citation">
          <blockquote>{{ citation.quote }}</blockquote>
          <div class="row-actions"><button class="text-button" @click="seek(row.selection.chapterId)">回看原片段</button><button class="text-button" @click="adopt(row,citation)">采纳为证据</button></div>
        </section>
      </template>
      <div v-if="row.status==='FAILED'"><p class="error" role="alert">{{ row.error }}</p><button :disabled="submitting || active() || stale || row.attempt>=3" @click="retry(row)">{{ row.attempt>=3?'已达到重试上限':'重试回答' }}</button></div>
    </article>
  </dialog>
</template>
<script setup>
// 将选中的文字或帧交给阅读问答，并展示历史回答。需要回看的操作会把对应来源传回阅读器。
import {onUnmounted,ref,watch} from 'vue';
import {useReadingQuestions} from './useReadingQuestions.js';
import {readingTime as time,readableAnalysisTime} from './readingTime.js';
import ReadingSuggestions from './ReadingSuggestions.vue';
import ReadingFrame from './ReadingFrame.vue';
const props=defineProps({mediaId:{type:Number,required:true},document:Object});
const emit=defineEmits(['seek','adopt','stale','enlarge']);
const dialog=ref(null),selection=ref(null),question=ref('');
const questions=useReadingQuestions({mediaId:()=>props.mediaId,document:()=>props.document});
const {rows,loading,submitting,error,stale,active,load,retry}=questions;
watch(()=>props.document,()=>{dialog.value?.close();selection.value=null;question.value='';questions.load();},{immediate:true});
watch(stale,value=>{if(value)emit('stale');});
function open(next,preset='') {
  if(next){selection.value={...next};question.value=preset;}
  else selection.value=null;
  if(!dialog.value.open)dialog.value.showModal();
}
async function submit(){if(await questions.ask(selection.value,question.value))question.value='';}
function adopt(row,citation){dialog.value.close();emit('adopt',row.selection,citation.quote);}
function seek(chapter,timestamp){dialog.value.close();emit('seek',chapter,timestamp);}
defineExpose({open});
onUnmounted(questions.dispose);
</script>
