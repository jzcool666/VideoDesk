<template>
  <section aria-label="阅读进度和书签">
    <button v-if="resumeAt>0" @click="jump(resumeAt)">从 {{ timeLabel(resumeAt) }} 继续阅读</button>
    <div class="bookmark-editor">
      <form @submit.prevent="add"><label>书签备注<input v-model.trim="note" maxlength="160"></label>
        <button :disabled="!ready">收藏当前时间点</button></form>
      <ul><li v-for="mark in marks" :key="mark.id">
        <button @click="jump(mark.ms)">{{ timeLabel(mark.ms) }} · {{ mark.note || '回到片段' }}</button>
        <small v-if="mark.version!==sourceVersion">原文版本已变化，请重新核对</small>
        <button :aria-label="`删除 ${timeLabel(mark.ms)} 书签`" @click="remove(mark.id)">删除</button>
      </li></ul>
    </div>
    <p v-if="error" role="alert">{{ error }}</p>
  </section>
</template>
<script setup>
// 为当前阅读资料保存浏览位置和书签。先看 key 由哪些标识组成，再看 jump 怎样把已存的位置交给播放器。
import {ref,watch,onUnmounted} from 'vue';
import {timeLabel} from './researchApi.js';
import {readStorage,writeStorage} from './storage.js';
const props=defineProps({userId:[Number,String],mediaId:Number,sourceVersion:String,position:Number,ready:Boolean});
const emit=defineEmits(['seek','count']);
const key=`reader:${props.userId}:${props.mediaId}`;
const note=ref(''),error=ref('');
function readMarks(){
  try {const value=JSON.parse(readStorage(key+':marks') || '[]');return Array.isArray(value)?value:[];}
  catch{return [];}
}
const marks=ref(readMarks()),resumeAt=ref(Number(readStorage(key+':position')) || 0);
watch(()=>marks.value.length, count=>emit('count',count), {immediate:true});
let lastSaved=0;
function savePosition(ms){
  if(!Number.isFinite(ms) || ms<=0)return;
  try{writeStorage(key+':position',String(Math.floor(ms)));lastSaved=ms;}
  catch{error.value='浏览器无法保存阅读进度。';}
}
watch(()=>props.position, ms=>{if(Math.abs(ms-lastSaved)>=5000)savePosition(ms);});
function flush(){savePosition(props.position);}
window.addEventListener('pagehide',flush);
onUnmounted(()=>{flush();window.removeEventListener('pagehide',flush);});
function saveMarks(items){
  try{writeStorage(key+':marks',JSON.stringify(items));marks.value=items;error.value='';return true;}
  catch{error.value='无法保存书签，请检查浏览器存储空间。';return false;}
}
function add(){
  if(saveMarks([...readMarks(),{id:crypto.randomUUID(),ms:Math.floor(props.position),note:note.value,version:props.sourceVersion}]))note.value='';
}
function remove(id){saveMarks(readMarks().filter(m=>m.id!==id));}
function jump(ms){emit('seek',ms);resumeAt.value=0;}
</script>
