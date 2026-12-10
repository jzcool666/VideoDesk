<template>
  <section class="video-reader research-ui" aria-label="视频图文阅读">
    <div class="reader-top-bar">
      <a class="back-link" :href="originProject ? `#/workspaces/${originProject}/sources` : '#/library'" @click.prevent="$emit('back')">← 返回{{ originProject ? '项目资料' : '视频资料库' }}</a>
      <span v-if="document" class="reader-badge" :class="status.kind" :title="status.detail" tabindex="0" :aria-label="status.label+'。'+status.detail"><i aria-hidden="true"></i>{{ status.label }}</span>
    </div>

    <header class="reader-header">
      <div class="reader-title-wrap">
        <h1>{{ document ? mediaTitle(document.media) : '视频阅读' }}</h1>
      </div>
      <div class="reader-header-actions">
        <button v-if="document" type="button" :class="{ 'is-active-toggle': questionsOpen }" @click="toggleQuestionsDock">
          选段问答 <span v-if="document.chapters.length" class="small-count">{{ questionsOpen ? '收起' : '打开' }}</span>
        </button>
        <button class="primary" :disabled="!document || loading" @click="$emit('configure',document.media)">AI 深度分析 / 生成笔记</button>
      </div>
    </header>

    <p v-if="loading" class="muted" role="status">正在读取已保存的分析…</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <p v-if="notice" class="notice" role="status">{{ notice }} <a :href="`#/workspaces/${reader.savedProject.value}/evidence`">进入工作区 ↗</a></p>
    <button v-if="!document && !loading" @click="reload">重新加载阅读页</button>

    <template v-if="document">
      <div class="reader-grid" :class="{ 'has-questions': questionsOpen }">
        <aside class="reader-aside">
          <div class="panel reader-player">
            <video v-if="playback" ref="player" :src="playback" controls playsinline preload="metadata" @loadedmetadata="playable=true;seekPending()" @timeupdate="updatePosition" @error="playbackError='视频加载失败，请重新加载。'" />
            <p v-if="playbackError" class="hint" role="status">{{ playbackError }}</p>
            <div v-if="activeChapter" class="reader-playing">
              <span class="playing-chapter-title" :title="activeChapter.title">{{ activeChapter.title }}</span>
              <div class="playing-controls">
                <button type="button" class="text-button" :aria-pressed="autoFollow" @click="autoFollow = !autoFollow" title="播放时自动定位当前片段">
                  {{ autoFollow ? '跟随中' : '跟随滚动' }}
                </button>
                <button type="button" class="text-button" @click="seek(activeChapter)">回看 {{ timeLabel(activeChapter.startMs) }}</button>
              </div>
            </div>
          </div>

          <div class="reader-mobile-tools">
            <button :aria-expanded="mobileSection==='structure'" aria-controls="reader-structure" @click="toggleMobile('structure')">目录与书签</button>
          </div>

          <nav id="reader-structure" class="panel reader-toc" :class="{'mobile-open':mobileSection==='structure'}" aria-label="内容结构">
            <ReaderTabs class="compact" prefix="structure" label="内容结构" :tabs="sideTabs" :model-value="side" @update:model-value="selectSide" />
            <div role="tabpanel" id="structure-panel" class="toc-tabpanel" :aria-labelledby="'structure-'+side">
              <ReadingBookmarks v-show="side==='marks'" @count="bookmarkCount=$event" :user-id="userId" :media-id="mediaId" :source-version="document.sourceVersion"
                :position="positionMs" :ready="playable" @seek="seekTime" />
              <div v-if="side==='topics' && outlineView?.topics.length" class="topic-actions"><span class="muted">AI 目录 · 按原文片段定位</span><button class="text-button" @click="collapsed=new Set()">全部展开</button><button class="text-button" @click="collapseAll">收起</button></div>
              <OutlineNodes v-if="side==='topics' && outlineView?.topics.length" :nodes="outlineView.topics" :collapsed="collapsed" :selected="selectedTopic" @toggle="toggleTopic" @select="locateTopic" />
              <ol v-if="side==='time'" class="toc-time-list"><li v-for="chapter in document.chapters" :key="chapter.id">
                <button :class="{selected:activeId===chapter.id}" :aria-current="activeId===chapter.id?'location':undefined" @click="locate(chapter)"><span>{{ chapter.title }}</span><time>{{ timeLabel(chapter.startMs) }}</time></button>
              </li></ol>
              <p v-if="side==='time' && !document.chapters.length" class="hint">暂无时间片段。</p>
              <template v-if="side==='topics'">
                <p v-if="outlineLoading" class="hint" role="status">正在读取主题目录…</p>
                <p v-else-if="outlineView && ['QUEUED','RUNNING'].includes(outlineView.status)" class="hint" role="status">正在生成主题目录，可离开页面。</p>
                <div v-else-if="!outlineView?.topics.length" class="topic-generate"><p v-if="outlineView?.error || outlineError" class="hint" role="alert">{{ outlineError || outlineView.error }}</p><button :disabled="!document.chapters.length || outlineSubmitting || outlineLoading || outlineView?.attempt>=3" @click="generateOutline">{{ outlineSubmitting?'正在提交…':outlineView?.status==='FAILED'?'重试生成主题目录':'生成主题目录' }}</button></div>
                <div v-if="outlineError && outlineView && ['QUEUED','RUNNING'].includes(outlineView.status)" class="hint">{{ outlineError }} <button class="text-button" @click="outline.load">重新读取状态</button></div>
              </template>
            </div>
          </nav>
        </aside>

        <div class="reader-article">
          <section ref="surfaceEl" class="reader-surface" @mouseup="updateSelectionPopover" @keyup="updateSelectionPopover">
            <div class="reader-surface-bar">
              <ReaderTabs v-model="mainTab" prefix="reading" label="阅读内容" :tabs="mainTabs" />
              <div class="reader-tools">
                <button @click="subtitlePanel.open()">导入字幕 (SRT/VTT)</button>
                <button v-if="stale" @click="reload">载入新版原文</button>
                <button v-else @click="$emit('rerun',document.media,document.analysisGoal)">重新分析</button>
                <button class="accent-btn" @click="openTransfer">带入工作区生成研报 →</button>
              </div>
            </div>

            <div
              v-if="selectionPopover.visible"
              class="selection-popover"
              :style="{ left: `${selectionPopover.x}px`, top: `${selectionPopover.y}px` }"
              role="toolbar"
              aria-label="选区快捷操作"
            >
              <button type="button" :disabled="stale" @mousedown.prevent @click="askSelectionExcerpt">✦ 追问选段</button>
              <button type="button" @mousedown.prevent @click="adoptSelectionExcerpt">🔖 采纳为证据</button>
              <button type="button" @mousedown.prevent @click="copySelectionExcerpt">复制</button>
            </div>

            <div role="tabpanel" id="reading-panel" :aria-labelledby="'reading-'+mainTab">
              <div v-if="mainTab==='text' && document.subtitles?.cues?.length" class="reader-subtabs">
                <button :aria-pressed="sourceTab==='speech'" @click="sourceTab='speech'">语音转写</button>
                <button :aria-pressed="sourceTab==='subtitles'" @click="sourceTab='subtitles'">外挂字幕</button>
              </div>
              <SubtitlesPanel ref="subtitlePanel" :media-id="mediaId" :bundle="document.subtitles || undefined" :visible="mainTab==='text' && sourceTab==='subtitles'" @updated="reload" @seek="seekTime" @ask="askSource($event,'SUBTITLE')" @adopt="adoptSource($event,'SUBTITLE')" />

              <div v-if="mainTab==='text' && (sourceTab==='speech' || !document.subtitles?.cues?.length)">
                <section v-if="!document.chapters.length" class="empty-state"><p>还没有按时间整理的解析原文。</p><button @click="$emit('configure',document.media)">分析视频</button></section>
                <article
                  v-for="(chapter,chapterIndex) in document.chapters"
                  :id="`reading-${chapter.id}`"
                  :key="chapter.id"
                  class="reader-chapter"
                  :class="{ current: activeChapter?.id === chapter.id, adopted: adoptedChapters.has(chapter.id) }"
                  :aria-current="activeChapter?.id===chapter.id ? 'location' : undefined"
                >
                  <header>
                    <div class="chapter-heading-group">
                      <h2>{{ chapter.title }}</h2>
                      <span v-if="adoptedChapters.has(chapter.id)" class="adopted-badge">已采纳证据</span>
                    </div>
                    <button class="text-button time-pill" @click="seek(chapter)">{{ timeLabel(chapter.startMs) }}–{{ timeLabel(chapter.endMs) }} ↗</button>
                  </header>

                  <section v-if="chapter.transcript">
                    <div class="reader-source-heading">
                      <h3>语音原文</h3>
                      <div class="row-actions">
                        <button class="text-button" :disabled="stale" @click="beginQuestion($event,chapter,'ASR',chapter.transcript)">就此段提问</button>
                        <button class="text-button" @click="beginAdopt(chapter,'ASR',chapter.transcript)">采纳为证据</button>
                      </div>
                    </div>
                    <p class="reader-original" :data-chapter-id="chapter.id" data-source="ASR">{{ chapter.transcript }}</p>
                  </section>

                  <details v-if="chapter.cues?.length" class="reader-sentences">
                    <summary>逐句回看 · {{ chapter.cues.length }} 句</summary>
                    <ol class="reader-cues">
                      <li v-for="(cue,i) in chapter.cues" :key="i" :class="{ 'cue-active': isActiveCue(cue) }">
                        <button class="text-button cue-time" @click="seek(chapter,cue.startMs)">{{ timeLabel(cue.startMs) }} ↗</button>
                        <p>{{ cue.text }}</p>
                        <div class="row-actions">
                          <button class="text-button" @click="askSource(`utterance-${chapterIndex}-${i}`,'ASR')">就此句提问</button>
                          <button class="text-button" @click="adoptSource(`utterance-${chapterIndex}-${i}`,'ASR')">采纳为证据</button>
                        </div>
                      </li>
                    </ol>
                  </details>

                  <section v-for="(text,i) in chapter.ocrTexts" :key="i">
                    <div class="reader-source-heading">
                      <h3>画面文字 <small v-if="chapter.ocrTexts.length>1">{{ i+1 }}</small></h3>
                      <div class="row-actions">
                        <button class="text-button" :disabled="stale" @click="beginQuestion($event,chapter,'OCR',text)">就此段提问</button>
                        <button class="text-button" @click="beginAdopt(chapter,'OCR',text)">采纳为证据</button>
                      </div>
                    </div>
                    <p class="reader-original" :data-chapter-id="chapter.id" data-source="OCR">{{ text }}</p>
                  </section>

                  <p v-if="!chapter.transcript && !chapter.ocrTexts.length" class="muted">此片段只有画面引用。</p>

                  <div v-if="chapter.frames.length" :id="`frames-${chapter.id}`" class="chapter-frames-inline">
                    <div class="chapter-frames-head">
                      <span class="hint">片段关联画面 ({{ chapter.frames.length }})</span>
                      <button type="button" class="text-button" @click="seek(chapter)">回看视频</button>
                    </div>
                    <div class="chapter-frames-strip">
                      <ReadingFrame
                        v-for="frame in chapter.frames"
                        :key="`${document.sourceVersion}:${chapter.id}:${frame.index}`"
                        :media-id="mediaId"
                        :source-version="document.sourceVersion"
                        :chapter-id="chapter.id"
                        :index="frame.index"
                        :label="frame.label"
                        :timestamp-ms="frame.timestampMs"
                        :askable="!stale"
                        @enlarge="openImage"
                        @stale="stale=true"
                        @seek="seek(chapter,$event)"
                        @ask="beginFrameQuestion(chapter,frame,$event)"
                      />
                    </div>
                  </div>
                  <div v-else class="row-actions">
                    <button class="text-button" @click="seek(chapter)">回看视频</button>
                  </div>
                </article>
              </div>

              <div v-if="mainTab==='summary'" class="reader-tab-body">
                <section v-if="document.analysis || document.legacyAnalysis" class="reader-overview" aria-label="已保存分析">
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
                  <details v-else><summary>历史分析 · 与当前原文的版本不匹配或尚未记录</summary><pre class="reader-legacy">{{ readableAnalysisTime(document.legacyAnalysis) }}</pre></details>
                </section>
                <p v-else class="hint">暂无已保存的分析。可从「AI 深度分析 / 生成笔记」开始。</p>
              </div>

              <div v-show="mainTab==='records'" class="reader-tab-body reader-records">
                <div class="row-actions"><button :disabled="!document.chapters.length && !document.subtitles?.cues?.length" @click="questionsDialog.open()">选段问答记录</button><button @click="reload">重新加载</button></div>
                <div v-for="chapter in annotatedChapters" :key="chapter.id" class="reader-commentary"><button class="text-button" @click="locate(chapter)">{{ chapter.title }} · {{ timeLabel(chapter.startMs) }} ↗</button><p v-for="(item,i) in commentary(chapter).slice(0,3)" :key="i">{{ readableAnalysisTime(item) }}</p><details v-if="commentary(chapter).length>3"><summary>其余 {{ commentary(chapter).length-3 }} 条解读</summary><p v-for="(item,i) in commentary(chapter).slice(3)" :key="i">{{ readableAnalysisTime(item) }}</p></details></div>
                <MediaProcessingPanel :media-id="mediaId" @reload="reload" />
                <details class="reader-history" @toggle="loadHistory"><summary>历史分析记录</summary>
                  <p v-if="historyError" role="alert">{{ historyError }}</p>
                  <p v-else-if="history && !history.length">暂无被替换的分析结果。</p>
                  <button v-for="entry in history" :key="entry.id" @click="openHistory(entry)">{{ entry.goal }} · {{ entry.savedAt?.replace('T',' ') }}</button>
                  <pre v-if="historicalText" class="reader-legacy">{{ historicalText }}</pre>
                </details>
              </div>
            </div>
          </section>
        </div>

        <ReadingQuestions
          ref="questionsDialog"
          :media-id="mediaId"
          :document="document"
          @visibility="questionsOpen = $event"
          @seek="seekQuestion"
          @adopt="adoptQuestion"
          @stale="stale=true"
          @enlarge="openImage"
        />
      </div>
    </template>

    <dialog ref="imageDialog" class="reader-lightbox" aria-label="画面大图" @click="closeImageOutside" @close="enlarged=''">
      <button class="reader-lightbox-close" aria-label="关闭大图" @click="imageDialog.close()">×</button><img v-if="enlarged" :src="enlarged" alt="片段关联画面大图" /><p class="hint">{{ enlargedCaption }}</p>
    </dialog>
    <dialog ref="adoptDialog" class="reader-adopt" :aria-label="transfer ? '带入研究工作区' : '保存原文到工作区'" :aria-busy="saving" @cancel="preventCloseWhileSaving">
      <form @submit.prevent="saveDestination"><header class="panel-heading"><h2>{{ transfer ? '带入研究工作区' : '保存原文到工作区' }}</h2><button type="button" :disabled="saving" aria-label="关闭采纳窗口" @click="adoptDialog.close()">×</button></header>
        <label>保存到研究工作区<select v-model="selectedProject" :disabled="saving"><option value="" disabled>请选择工作区</option><option v-for="p in destinationProjects" :key="p.id" :value="p.id">{{ p.name }}</option>
          <option v-for="p in reader.availableProjects.value" :key="p.id" :value="p.id">关联到 {{ p.name }}</option>
          <option value="new">＋ 新建研究工作区</option></select></label>
        <template v-if="selectedProject==='new'">
          <label>工作区名称<input v-model="newName" required maxlength="120" :disabled="saving"></label>
          <label>研究问题<input v-model="newQuestion" required maxlength="2000" :disabled="saving"></label>
        </template>
        <p v-if="projectError" class="error">{{ projectError }}</p><p v-else-if="!projects.length" class="hint">保存时会将此视频关联到所选工作区。</p>
        <p v-if="adoption" class="hint">{{ adoption.source }} · {{ timeLabel(adoption.chapter.startMs) }}–{{ timeLabel(adoption.chapter.endMs) }} · 保存后仍待核验</p>
        <p v-if="transfer" class="hint">关联视频后，进入报告交付页选择已核验的证据。</p><label v-else>摘录连续原文<textarea v-model="quote" maxlength="12000" rows="8" :disabled="saving" /></label>
        <p v-if="error" class="error" role="alert">{{ error }}</p>
        <div class="row-actions"><button class="primary" :disabled="saving || !selectedProject || (!transfer && !quote.trim())">{{ saving ? '正在保存…' : transfer ? '进入报告交付' : '保存待核验证据' }}</button><button type="button" :disabled="saving" @click="adoptDialog.close()">取消</button></div>
      </form>
    </dialog>
  </section>
</template>
<script setup>
// 阅读页把播放器、章节、字幕、划词提问/采纳与右栏停靠问答连在一起。
import MediaProcessingPanel from "./features/media/MediaProcessingPanel.vue";
import {computed,nextTick,onMounted,onUnmounted,ref,watch} from 'vue';
import {useVideoReader} from './useVideoReader.js';
import {mediaTitle} from './mediaTitle.js';
import {readingTime as timeLabel,readableAnalysisTime} from './readingTime.js';
import {jsonRequest} from './api.js';
import ReaderTabs from './ReaderTabs.vue';
import ReadingBookmarks from './ReadingBookmarks.vue';
import ReadingFrame from './ReadingFrame.vue';
import OutlineNodes from './OutlineNodes.vue';
import {useReadingOutline} from './useReadingOutline.js';
import ReadingQuestions from './ReadingQuestions.vue';
import SubtitlesPanel from './SubtitlesPanel.vue';
import {readingSource} from './readingSources.js';
const props=defineProps({mediaId:{type:Number,required:true},originProject:Number,userId:{type:[Number,String],required:true}});
const emit=defineEmits(['back','configure','rerun','report']);
const history=ref(null),historyError=ref(''),historicalText=ref('');
const historyController=new AbortController();
let historyRequest=0;
async function loadHistory(event) {
  if(!event.target.open)return;
  try{history.value=await jsonRequest(`/media/${props.mediaId}/reading/history`,{signal:historyController.signal});historyError.value='';}
  catch(e){if(e.name!=='AbortError')historyError.value=e.message;}
}
async function openHistory(entry){
  const run=++historyRequest;
  historicalText.value='';historyError.value='';
  try{
    const result=await jsonRequest(`/media/${props.mediaId}/reading/history/${entry.id}`,{signal:historyController.signal});
    if(run===historyRequest)historicalText.value=result;
  }catch(e){if(run===historyRequest && e.name!=='AbortError')historyError.value=e.message;}
}
onUnmounted(()=>historyController.abort());
const newName=ref(''), newQuestion=ref('');
const reader=useVideoReader({mediaId:()=>props.mediaId,originProject:()=>props.originProject});
const {document,playback,projects,selectedProject,loading,saving,error,playbackError,projectError,notice}=reader;
const positionMs=ref(0),playable=ref(false);
const mainTab=ref('text'), sourceTab=ref('speech'), side=ref('time'), bookmarkCount=ref(0);
const sideChosen=ref(false), mobileSection=ref('');
const questionsOpen=ref(false), autoFollow=ref(false), adoptedChapters=ref(new Set());
const surfaceEl=ref(null);
const selectionPopover=ref({visible:false,x:0,y:0,chapter:null,source:'ASR',quote:''});

function toggleMobile(section){mobileSection.value=mobileSection.value===section ? '' : section;}
function toggleQuestionsDock() {
  if(questionsOpen.value) questionsDialog.value?.close();
  else questionsDialog.value?.open();
}
function selectSide(id){sideChosen.value=true;side.value=id;}
const mainTabs=[{id:'text',label:'分片原文'},{id:'summary',label:'视频结论与摘要'},{id:'records',label:'观点与研究记录'}];
const sideTabs=computed(()=>[{id:'topics',label:'主题目录'},{id:'time',label:'时间片段'},{id:'marks',label:'书签 ('+bookmarkCount.value+')'}]);
const annotatedChapters=computed(()=>document.value?.chapters.filter(chapter=>chapter.commentary.length) || []);
const status=computed(()=>{
  if(stale.value) return {kind:'warning',label:'原文已更新 · 待载入',detail:'当前页引用的原文版本已过期，请先载入新版原文。'};
  if(document.value?.analysis) return {kind:'synced',label:'分析已同步',detail:'分析结果匹配当前解析原文，引用仍需人工核验。'};
  if(document.value?.legacyAnalysis) return {kind:'warning',label:'待重新分析',detail:'历史结果的原文版本已变化或未记录，需按当前原文重新分析。'};
  return {kind:'neutral',label:'尚无分析',detail:'尚无可与当前原文匹配的分析结果。'};
});
const subtitlePanel=ref(null), transfer=ref(false);
const destinationProjects=computed(()=>transfer.value ? projects.value.filter(p=>!p.archived) : projects.value);
const activeId=ref(''),player=ref(null),stale=ref(false),pending=ref(null);
const outline=useReadingOutline({mediaId:()=>props.mediaId,document:()=>document.value});
const {view:outlineView,error:outlineError,loading:outlineLoading,submitting:outlineSubmitting,generate:generateOutline}=outline;
const collapsed=ref(new Set()),selectedTopic=ref('');
const questionsDialog=ref(null);
watch(document,doc=>{
  collapsed.value=new Set();selectedTopic.value='';adoptedChapters.value=new Set();hideSelectionPopover();outline.load();
  if(!doc)return;
  if(!doc.subtitles?.cues?.length)sourceTab.value='speech';
  else if(!doc.chapters.length)sourceTab.value='subtitles';
});
watch(()=>outlineView.value?.topics,topics=>{
  if(topics?.length) {
    if(side.value==='time' && !sideChosen.value)side.value='topics';
    collapsed.value=new Set(topics.slice(1).filter(n=>n.children.length).map(n=>n.id));
    selectTopicForPlayback();
  }
});
watch(activeId,async nextId=>{
  selectTopicForPlayback();
  if(autoFollow.value && nextId && mainTab.value==='text') {
    await nextTick();
    window.document.getElementById(`reading-${nextId}`)?.scrollIntoView({block:'nearest',behavior:'smooth'});
  }
});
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
async function reload() {if(saving.value)return;stale.value=false;playable.value=false;positionMs.value=0;activeId.value='';hideSelectionPopover();await reader.load();}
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
  if(scroll) {mobileSection.value='';mainTab.value='text';sourceTab.value='speech';await nextTick();window.document.getElementById(`reading-${chapter.id}`)?.scrollIntoView({block:'start',behavior:window.matchMedia('(prefers-reduced-motion: reduce)').matches?'instant':'smooth'});}
}
function updatePosition() {
  const ms=(player.value?.currentTime || 0)*1000;
  positionMs.value=ms;
  const chapter=document.value?.chapters.find(c=>c.startMs<=ms && c.endMs>ms);
  if(chapter) activeId.value=chapter.id;
}
function isActiveCue(cue) {
  return playable.value && positionMs.value >= cue.startMs && positionMs.value < cue.endMs;
}
function commentary(chapter) {return [...new Set(chapter.commentary.map(item=>item.claim || item.content).filter(Boolean))];}
function openImage(url,metadata={}) {enlarged.value=url;enlargedCaption.value=metadata.timestampMs!=null?`原视频画面 · ${timeLabel(metadata.timestampMs)}`:'画面仅关联到所属片段，精确拍摄时间未记录。';imageDialog.value.showModal();}
function closeImageOutside(event) {if(event.target===imageDialog.value)imageDialog.value.close();}

function hideSelectionPopover() {
  if(selectionPopover.value.visible) selectionPopover.value={visible:false,x:0,y:0,chapter:null,source:'ASR',quote:''};
}
function updateSelectionPopover() {
  const sel=window.getSelection();
  if(!sel || sel.isCollapsed || !surfaceEl.value) {hideSelectionPopover();return;}
  const text=sel.toString().trim();
  if(!text || text.length>12000) {hideSelectionPopover();return;}
  const anchorEl=sel.anchorNode?.nodeType===1?sel.anchorNode:sel.anchorNode?.parentElement;
  const focusEl=sel.focusNode?.nodeType===1?sel.focusNode:sel.focusNode?.parentElement;
  const para=anchorEl?.closest?.('.reader-original');
  if(!para || para!==focusEl?.closest?.('.reader-original')) {hideSelectionPopover();return;}
  const chapter=document.value?.chapters.find(c=>c.id===para.dataset.chapterId);
  const source=para.dataset.source || 'ASR';
  const originals=source==='ASR'?[chapter?.transcript]:chapter?.ocrTexts || [];
  if(!chapter || !originals.some(o=>o?.includes(text))) {hideSelectionPopover();return;}
  const range=sel.getRangeAt(0);
  const rect=range.getBoundingClientRect();
  const host=surfaceEl.value.getBoundingClientRect();
  if(!rect.width && !rect.height) {hideSelectionPopover();return;}
  const x=Math.max(12,Math.min(host.width-240,rect.left-host.left+rect.width/2-110));
  const y=Math.max(52,rect.top-host.top-44);
  selectionPopover.value={visible:true,x,y,chapter,source,quote:text};
}
function askSelectionExcerpt() {
  const {chapter,source,quote:excerpt}=selectionPopover.value;
  hideSelectionPopover();
  if(chapter) questionsDialog.value.open({chapterId:chapter.id,startMs:chapter.startMs,endMs:chapter.endMs,source,quote:excerpt});
}
function adoptSelectionExcerpt() {
  const {chapter,source,quote:excerpt}=selectionPopover.value;
  hideSelectionPopover();
  if(chapter) beginAdopt(chapter,source,excerpt);
}
async function copySelectionExcerpt() {
  const text=selectionPopover.value.quote;
  hideSelectionPopover();
  try {await navigator.clipboard.writeText(text);} catch {}
}

function beginAdopt(chapter,source,text) {
  if(stale.value){error.value='请先载入新版原文再采纳';return;}
  transfer.value=false;reader.loadDestinations();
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
function seekQuestion(id,timestampMs=null){const chapter=readingSource(document.value,id);if(chapter){locate(chapter,true);seek(chapter,timestampMs??chapter.startMs);}}
function adoptQuestion(selection,text){const chapter=readingSource(document.value,selection.chapterId);if(chapter)beginAdopt(chapter,selection.source,text);}
function askSource(id,source){const chapter=readingSource(document.value,id);if(chapter && !stale.value)questionsDialog.value.open({chapterId:id,startMs:chapter.startMs,endMs:chapter.endMs,source,quote:chapter.transcript});}
function adoptSource(id,source){const chapter=readingSource(document.value,id);if(chapter)beginAdopt(chapter,source,chapter.transcript);}
function preventCloseWhileSaving(event) {if(saving.value)event.preventDefault();}
function openTransfer(){
  transfer.value=true;adoption.value=null;error.value='';
  if(!destinationProjects.value.some(p=>p.id===selectedProject.value))selectedProject.value='';
  reader.loadDestinations();
  adoptDialog.value.showModal();
}
async function saveDestination() {
  if(transfer.value){
    const id=await reader.linkDestination({name:newName.value,question:newQuestion.value});
    if(id){adoptDialog.value.close();emit('report',id);}
    return;
  }
  if(!adoption.value)return;
  const chapterId=adoption.value.chapter.id;
  if(await reader.adopt(adoption.value.chapter,adoption.value.source,quote.value,selectedProject.value==='new' ? {name:newName.value,question:newQuestion.value} : null)){
    const next=new Set(adoptedChapters.value);next.add(chapterId);adoptedChapters.value=next;
    adoptDialog.value?.close();
  }
}
function onSelectionChange(){
  const sel=window.getSelection();
  if(!sel || sel.isCollapsed) hideSelectionPopover();
}
onMounted(()=>{
  reload();
  window.document.addEventListener('selectionchange',onSelectionChange);
});
onUnmounted(()=>{
  window.document.removeEventListener('selectionchange',onSelectionChange);
  reader.dispose();
  outline.dispose();
});
</script>
