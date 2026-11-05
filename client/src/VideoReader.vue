<template>
  <section class="video-reader research-ui" aria-label="视频图文阅读">
    <a class="back-link" href="#/library" @click.prevent="$emit('back')">← 返回视频资料库</a>
    <header class="reader-header">
      <div><p class="eyebrow">图文阅读</p><h1>{{ document ? mediaTitle(document.media) : '视频阅读' }}</h1></div>
      <div class="row-actions"><button :disabled="loading || saving" @click="reload">重新加载</button><button :disabled="(!document?.chapters.length && !document?.subtitles?.cues?.length) || loading" @click="questionsDialog.open()">选段问答</button><button :disabled="!document || loading" @click="$emit('analyze',document.media)">Video Agent</button></div>
    </header>
    <p v-if="loading" class="muted" role="status">正在读取已保存的分析…</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="notice" class="notice" role="status">{{ notice }} <a :href="`#/workspaces/${selectedProject}/evidence`">进入工作区 ↗</a></p>
    <p v-if="stale" class="warning" role="alert">视频解析已更新，请重新加载阅读页。</p>
    <template v-if="document">
      <div class="reader-grid">
        <aside class="reader-aside">
          <div class="panel reader-player">
            <video v-if="playback" ref="player" :src="playback" controls playsinline preload="metadata" @loadedmetadata="seekPending" @timeupdate="updatePosition" @error="playbackError='视频加载失败，请重新加载。'" />
            <p v-if="playbackError" class="hint" role="status">{{ playbackError }}</p>
            <div v-if="activeChapter" class="reader-playing"><span>{{ activeChapter.title }}</span><button class="text-button" @click="seek(activeChapter)">回看 {{ timeLabel(activeChapter.startMs) }}</button></div>
          </div>
          <nav v-if="document.chapters.length" class="panel reader-toc" aria-label="阅读目录">
            <div class="panel-heading"><h2>内容结构</h2><div class="pill-filter"><button :class="{active:!timeline}" :aria-pressed="!timeline" :disabled="!outlineView?.topics.length" @click="timeline=false">主题目录</button><button :class="{active:timeline}" :aria-pressed="timeline" @click="timeline=true">时间片段</button></div></div>
            <div v-if="outlineView?.topics.length && !timeline" class="topic-actions"><span class="muted">AI 目录 · 按原文片段定位</span><button class="text-button" @click="collapsed=new Set()">全部展开</button><button class="text-button" @click="collapseAll">收起</button></div>
            <OutlineNodes v-if="outlineView?.topics.length && !timeline" :nodes="outlineView.topics" :collapsed="collapsed" :selected="selectedTopic" @toggle="toggleTopic" @select="locateTopic" />
            <ol v-else><li v-for="chapter in document.chapters" :key="chapter.id">
              <button :class="{selected:activeId===chapter.id}" :aria-current="activeId===chapter.id?'location':undefined" @click="locate(chapter)"><span>{{ chapter.title }}</span><time>{{ timeLabel(chapter.startMs) }}</time></button>
            </li></ol>
            <p v-if="outlineLoading" class="hint" role="status">正在读取主题目录…</p>
            <p v-else-if="outlineView && ['QUEUED','RUNNING'].includes(outlineView.status)" class="hint" role="status">正在生成主题目录，可离开页面。</p>
            <div v-else-if="!outlineView?.topics.length" class="topic-generate"><p v-if="outlineView?.error || outlineError" class="hint" role="alert">{{ outlineError || outlineView.error }}</p><button :disabled="outlineSubmitting || outlineLoading || outlineView?.attempt>=3" @click="generateOutline">{{ outlineSubmitting?'正在提交…':outlineView?.status==='FAILED'?'重试生成主题目录':'生成主题目录' }}</button></div>
            <div v-if="outlineError && outlineView && ['QUEUED','RUNNING'].includes(outlineView.status)" class="hint">{{ outlineError }} <button class="text-button" @click="outline.load">重新读取状态</button></div>
          </nav>
          <section v-if="activeChapter" class="panel reader-frames" aria-label="片段关联画面">
            <div class="panel-heading"><h2>关联画面</h2><span class="muted">{{ timeLabel(activeChapter.startMs) }}–{{ timeLabel(activeChapter.endMs) }}</span></div>
            <ReadingFrame v-for="frame in activeChapter.frames" :key="`${document.sourceVersion}:${activeChapter.id}:${frame.index}`"
              :media-id="mediaId" :source-version="document.sourceVersion" :chapter-id="activeChapter.id" :index="frame.index" :label="frame.label" :timestamp-ms="frame.timestampMs" :askable="!stale"
              @enlarge="openImage" @stale="stale=true" @seek="seek(activeChapter,$event)" @ask="beginFrameQuestion(activeChapter,frame,$event)" />
            <p v-if="!activeChapter.frames.length" class="hint">此片段没有可用画面。</p>
          </section>
        </aside>
        <div class="reader-article">
          <MediaProcessingPanel :media-id="mediaId" />
          <ReadingSuggestions :media-id="mediaId" :document="document" @choose="chooseSuggestion" />
          <SubtitlesPanel :media-id="mediaId" :bundle="document.subtitles" @updated="reload" @seek="seekTime" @ask="askSource($event,'SUBTITLE')" @adopt="adoptSource($event,'SUBTITLE')" />
          <section v-if="document.analysis || document.legacyAnalysis" class="panel reader-overview" aria-label="已保存分析">
            <p class="eyebrow">AI 分析 · 仍需核验</p>
            <template v-if="document.analysis">
              <h2>{{ document.analysis.title }}</h2>
              <p v-if="document.analysisGoal" class="hint">分析目标：{{ document.analysisGoal }}</p>
              <ul class="reader-points"><li v-for="(item,i) in document.analysis.conclusions.slice(0,3)" :key="i">{{ readableAnalysisTime(item) }}</li></ul>
              <details v-if="document.analysis.conclusions.length>3 || document.analysis.sections.length || document.analysis.suggestions.length">
                <summary>查看完整分析</summary>
                <ul v-if="document.analysis.conclusions.length>3" class="reader-points"><li v-for="(item,i) in document.analysis.conclusions.slice(3)" :key="i">{{ readableAnalysisTime(item) }}</li></ul>
                <section v-for="(part,i) in document.analysis.sections" :key="i"><h3>{{ part.title }}</h3><ul class="reader-points"><li v-for="(item,n) in part.items" :key="n">{{ readableAnalysisTime(item) }}</li></ul></section>
                <div v-if="document.analysis.suggestions.length"><h3>建议</h3><ul class="reader-points"><li v-for="(item,i) in document.analysis.suggestions" :key="i">{{ readableAnalysisTime(item) }}</li></ul></div>
              </details>
            </template>
            <pre v-else class="reader-legacy">{{ readableAnalysisTime(document.legacyAnalysis) }}</pre>
          </section>
          <section v-if="!document.chapters.length" class="panel empty-state"><p>还没有按时间整理的解析原文。</p><button @click="$emit('analyze',document.media)">打开 Video Agent</button></section>
          <article v-for="(chapter,chapterIndex) in document.chapters" :id="`reading-${chapter.id}`" :key="chapter.id" class="panel reader-chapter">
            <header><h2>{{ chapter.title }}</h2><button class="text-button" @click="seek(chapter)">{{ timeLabel(chapter.startMs) }}–{{ timeLabel(chapter.endMs) }} ↗</button></header>
            <section v-if="chapter.transcript"><div class="reader-source-heading"><h3>语音原文</h3><div class="row-actions"><button class="text-button" :disabled="stale" @click="beginQuestion($event,chapter,'ASR',chapter.transcript)">就此段提问</button><button class="text-button" @click="beginAdopt(chapter,'ASR',chapter.transcript)">采纳原文</button></div></div><p class="reader-original">{{ chapter.transcript }}</p></section>
            <details v-if="chapter.cues?.length" class="reader-sentences"><summary>逐句回看 · {{ chapter.cues.length }} 句</summary><ol class="reader-cues"><li v-for="(cue,i) in chapter.cues" :key="i"><button class="text-button cue-time" @click="seek(chapter,cue.startMs)">{{ timeLabel(cue.startMs) }} ↗</button><p>{{ cue.text }}</p><div class="row-actions"><button class="text-button" @click="askSource(`utterance-${chapterIndex}-${i}`,'ASR')">就此句提问</button><button class="text-button" @click="adoptSource(`utterance-${chapterIndex}-${i}`,'ASR')">采纳原文</button></div></li></ol></details>
            <section v-for="(text,i) in chapter.ocrTexts" :key="i"><div class="reader-source-heading"><h3>画面文字 <small v-if="chapter.ocrTexts.length>1">{{ i+1 }}</small></h3><div class="row-actions"><button class="text-button" :disabled="stale" @click="beginQuestion($event,chapter,'OCR',text)">就此段提问</button><button class="text-button" @click="beginAdopt(chapter,'OCR',text)">采纳原文</button></div></div><p class="reader-original">{{ text }}</p></section>
            <p v-if="!chapter.transcript && !chapter.ocrTexts.length" class="muted">此片段只有画面引用。</p>
            <div v-if="chapter.commentary.length" class="reader-commentary"><p class="eyebrow">AI 解读 · 不作为原文采纳</p><p v-for="(item,i) in commentary(chapter).slice(0,3)" :key="i">{{ readableAnalysisTime(item) }}</p><details v-if="commentary(chapter).length>3"><summary>其余 {{ commentary(chapter).length-3 }} 条解读</summary><p v-for="(item,i) in commentary(chapter).slice(3)" :key="i">{{ readableAnalysisTime(item) }}</p></details></div>
            <div class="row-actions"><button @click="locate(chapter,false)">查看关联画面 <span class="muted">{{ chapter.frames.length }}</span></button><button class="text-button" @click="seek(chapter)">回看视频</button></div>
          </article>
        </div>
      </div>
    </template>
    <ReadingQuestions ref="questionsDialog" :media-id="mediaId" :document="document" @seek="seekQuestion" @adopt="adoptQuestion" @stale="stale=true" @enlarge="openImage" />
    <dialog ref="imageDialog" class="reader-lightbox" aria-label="画面大图" @click="closeImageOutside" @close="enlarged=''">
      <button class="reader-lightbox-close" aria-label="关闭大图" @click="imageDialog.close()">×</button><img v-if="enlarged" :src="enlarged" alt="片段关联画面大图" /><p class="hint">{{ enlargedCaption }}</p>
    </dialog>
    <dialog ref="adoptDialog" class="reader-adopt" aria-label="保存原文到工作区" :aria-busy="saving" @cancel="preventCloseWhileSaving">
      <form @submit.prevent="saveQuote"><header class="panel-heading"><h2>保存原文到工作区</h2><button type="button" :disabled="saving" aria-label="关闭采纳窗口" @click="adoptDialog.close()">×</button></header>
        <label>已关联的研究工作区<select v-model="selectedProject" :disabled="saving"><option value="" disabled>请选择工作区</option><option v-for="p in projects" :key="p.id" :value="p.id">{{ p.name }}</option></select></label>
        <p v-if="projectError" class="error">{{ projectError }}</p><p v-else-if="!projects.length" class="hint">请先在研究工作区的「项目资料」中关联此视频。</p>
        <p v-if="adoption" class="hint">{{ adoption.source }} · {{ timeLabel(adoption.chapter.startMs) }}–{{ timeLabel(adoption.chapter.endMs) }} · 保存后仍待核验</p>
        <label>摘录连续原文<textarea v-model="quote" maxlength="12000" rows="8" :disabled="saving" /></label>
        <p v-if="error" class="error" role="alert">{{ error }}</p>
        <div class="row-actions"><button class="primary" :disabled="saving || !selectedProject || !quote.trim()">{{ saving ? '正在保存…' : '保存待核验证据' }}</button><button type="button" :disabled="saving" @click="adoptDialog.close()">取消</button></div>
      </form>
    </dialog>
  </section>
</template>
<script setup>
import MediaProcessingPanel from "./features/media/MediaProcessingPanel.vue";
import {computed,nextTick,onMounted,onUnmounted,ref,watch} from 'vue';
import {useVideoReader} from './useVideoReader.js';
import {mediaTitle} from './mediaTitle.js';
import {readingTime as timeLabel,readableAnalysisTime} from './readingTime.js';
import ReadingFrame from './ReadingFrame.vue';
import OutlineNodes from './OutlineNodes.vue';
import {useReadingOutline} from './useReadingOutline.js';
import ReadingQuestions from './ReadingQuestions.vue';
import ReadingSuggestions from './ReadingSuggestions.vue';
import SubtitlesPanel from './SubtitlesPanel.vue';
import {readingSource} from './readingSources.js';
const props=defineProps({mediaId:{type:Number,required:true}});
defineEmits(['back','analyze']);
const reader=useVideoReader({mediaId:()=>props.mediaId});
const {document,playback,projects,selectedProject,loading,saving,error,playbackError,projectError,notice}=reader;
const activeId=ref(''),timeline=ref(true),player=ref(null),stale=ref(false),pending=ref(null);
const outline=useReadingOutline({mediaId:()=>props.mediaId,document:()=>document.value});
const {view:outlineView,error:outlineError,loading:outlineLoading,submitting:outlineSubmitting,generate:generateOutline}=outline;
const collapsed=ref(new Set()),selectedTopic=ref('');
const questionsDialog=ref(null);
watch(document,()=>{collapsed.value=new Set();selectedTopic.value='';outline.load();});
watch(()=>outlineView.value?.topics,topics=>{
  if(topics?.length) {
    timeline.value=false;
    collapsed.value=new Set(topics.slice(1).filter(n=>n.children.length).map(n=>n.id));
    selectTopicForPlayback();
  }
});
watch(activeId,selectTopicForPlayback);
function selectTopicForPlayback() {
  const id=activeId.value || document.value?.chapters[0]?.id;
  const nodes=[];function visit(items){for(const n of items){nodes.push(n);visit(n.children);}}visit(outlineView.value?.topics || []);
  if(nodes.find(n=>n.id===selectedTopic.value)?.segmentIds.includes(id))return;
  selectedTopic.value=(outlineView.value?.topics || []).find(n=>n.segmentIds.includes(id))?.id || '';
}
function toggleTopic(id) {const next=new Set(collapsed.value);next.has(id)?next.delete(id):next.add(id);collapsed.value=next;}
function collapseAll() {const ids=[];function visit(nodes){for(const n of nodes){if(n.children.length)ids.push(n.id);visit(n.children);}}visit(outlineView.value?.topics || []);collapsed.value=new Set(ids);}
function locateTopic(node) {selectedTopic.value=node.id;const chapter=document.value?.chapters.find(c=>c.id===node.segmentIds[0]);if(chapter)locate(chapter);}
const activeChapter=computed(()=>document.value?.chapters.find(c=>c.id===activeId.value) || document.value?.chapters[0]);
const imageDialog=ref(null),adoptDialog=ref(null),enlarged=ref(''),enlargedCaption=ref(''),adoption=ref(null),quote=ref('');
async function reload() {if(saving.value)return;stale.value=false;activeId.value='';await reader.load();}
function seek(chapter,timestampMs=chapter.startMs) {activeId.value=document.value?.chapters.find(c=>c.startMs<=timestampMs && c.endMs>timestampMs)?.id || chapter.id;pending.value=timestampMs/1000;seekPending();}
function seekTime(timestampMs){seek(activeChapter.value || {id:'',startMs:0},timestampMs);}
function seekPending() {
  const video=player.value;
  if (pending.value===null || !video || video.readyState<1) return;
  const end=Number.isFinite(video.duration)?Math.max(0,video.duration-.05):pending.value;
  video.currentTime=Math.min(pending.value,end);pending.value=null;
}
async function locate(chapter,scroll=true) {
  seek(chapter);
  if(scroll) {await nextTick();window.document.getElementById(`reading-${chapter.id}`)?.scrollIntoView({block:'start',behavior:window.matchMedia('(prefers-reduced-motion: reduce)').matches?'instant':'smooth'});}
}
function updatePosition() {
  const ms=(player.value?.currentTime || 0)*1000;
  const chapter=document.value?.chapters.find(c=>c.startMs<=ms && c.endMs>ms);
  if(chapter) activeId.value=chapter.id;
}
function commentary(chapter) {return [...new Set(chapter.commentary.map(item=>item.claim || item.content).filter(Boolean))];}
function openImage(url,metadata={}) {enlarged.value=url;enlargedCaption.value=metadata.timestampMs!=null?`原视频画面 · ${timeLabel(metadata.timestampMs)}`:'画面仅关联到所属片段，精确拍摄时间未记录。';imageDialog.value.showModal();}
function closeImageOutside(event) {if(event.target===imageDialog.value)imageDialog.value.close();}
function beginAdopt(chapter,source,text) {
  error.value='';adoption.value={chapter,source};quote.value=text.slice(0,12000);adoptDialog.value.showModal();
}
function beginQuestion(event,chapter,source,text) {
  const paragraph=event.currentTarget.closest('section')?.querySelector('.reader-original');
  const selected=window.getSelection();
  const excerpt=selected && paragraph?.contains(selected.anchorNode) && paragraph?.contains(selected.focusNode)
    ? selected.toString().trim() : '';
  questionsDialog.value.open({chapterId:chapter.id,startMs:chapter.startMs,endMs:chapter.endMs,source,
    quote:excerpt && text.includes(excerpt)?excerpt:text});
}
function beginFrameQuestion(chapter,frame,url){questionsDialog.value.open({chapterId:chapter.id,startMs:chapter.startMs,endMs:chapter.endMs,source:'FRAME',quote:'',frameIndex:frame.index,timestampMs:frame.timestampMs,previewUrl:url});}
function seekQuestion(id,timestampMs=null){const chapter=readingSource(document.value,id);if(chapter)seek(chapter,timestampMs??chapter.startMs);}
function adoptQuestion(selection,text){const chapter=readingSource(document.value,selection.chapterId);if(chapter)beginAdopt(chapter,selection.source,text);}
function askSource(id,source){const chapter=readingSource(document.value,id);if(chapter && !stale.value)questionsDialog.value.open({chapterId:id,startMs:chapter.startMs,endMs:chapter.endMs,source,quote:chapter.transcript});}
function adoptSource(id,source){const chapter=readingSource(document.value,id);if(chapter)beginAdopt(chapter,source,chapter.transcript);}
function chooseSuggestion(item){const chapter=readingSource(document.value,item.chapterId);if(chapter && !stale.value)questionsDialog.value.open({chapterId:chapter.id,startMs:chapter.startMs,endMs:chapter.endMs,source:item.source,quote:item.quote},item.question);}
function preventCloseWhileSaving(event) {if(saving.value)event.preventDefault();}
async function saveQuote() {
  if(!adoption.value)return;
  if(await reader.adopt(adoption.value.chapter,adoption.value.source,quote.value))adoptDialog.value?.close();
}
onMounted(reload);
onUnmounted(reader.dispose);
onUnmounted(outline.dispose);
</script>
<style src="./reader.css"></style>
