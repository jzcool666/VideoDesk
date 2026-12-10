<template>
  <figure class="reading-frame">
    <button v-if="url && !failed" type="button" class="reading-frame-image" :aria-label="`放大${label}`" @click="$emit('enlarge',url,{timestampMs})">
      <img :src="url" :alt="label" @error="failed=true" />
    </button>
    <div v-else class="reading-frame-empty" role="status">{{ failed ? '画面暂不可用' : '正在读取画面…' }}<button v-if="failed" type="button" @click="load">重试</button></div>
    <figcaption>{{ label }}<span v-if="timestampMs!=null"> · {{ time(timestampMs) }}</span></figcaption>
    <div v-if="url && !failed" class="row-actions reading-frame-actions"><button v-if="timestampMs!=null" class="text-button" @click="$emit('seek',timestampMs)">回看 {{ time(timestampMs) }}</button><button v-if="askable" class="text-button" @click="$emit('ask',url)">对这张画面提问</button></div>
  </figure>
</template>
<script setup>
// 按来源加载当前证据帧。切换资料后，上一张图片的请求如果晚到，就通过 generation 和会话检查丢弃旧响应。
import {onMounted,onUnmounted,ref} from 'vue';
import {apiRequest,captureAuthSession} from './api.js';
import {readingTime as time} from './readingTime.js';
const props=defineProps({mediaId:Number,sourceVersion:String,chapterId:String,index:Number,label:String,timestampMs:{type:Number,default:null},askable:Boolean,questionId:Number});
const emit=defineEmits(['enlarge','stale','ask','seek']);
const url=ref(''),failed=ref(false);
let generation=0,controller;
async function load() {
  controller?.abort(); controller=new AbortController();
  const run=++generation, session=captureAuthSession();
  failed.value=false;url.value='';
  try {
    const path=props.questionId?`questions/${props.questionId}/frame`:`frames/${props.chapterId}/${props.index}`;
    const r=await apiRequest(`/media/${props.mediaId}/reading/${path}?version=${encodeURIComponent(props.sourceVersion)}`, {signal:controller.signal});
    if (run!==generation || !session()) return;
    if (r.status===409) emit('stale');
    if (!r.ok) throw new Error('画面暂不可用');
    const value=await r.json();
    if (run===generation && session()) url.value=value;
  } catch(e) {if (run===generation && session() && e.name!=='AbortError') failed.value=true;}
}
onMounted(load);
onUnmounted(()=>{generation++;controller?.abort();});
</script>
