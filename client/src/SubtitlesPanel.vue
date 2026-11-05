<template>
  <section class="panel reader-subtitles" aria-label="字幕与逐句定位">
    <div class="panel-heading"><h2>字幕原文</h2><div class="row-actions"><button @click="dialog.showModal()">导入字幕</button><button v-if="bundle.cues.length" :disabled="saving" @click="clear">停用字幕</button></div></div>
    <p v-if="!bundle.cues.length" class="hint">可导入 SRT / VTT，按字幕时间逐句回看。</p>
    <template v-else><p class="hint">{{ bundle.filename }} · 版本 {{ bundle.revision }} · {{ bundle.cues.length }} 句 · 用户导入，仍需核验</p>
      <ol class="reader-cues"><li v-for="{cue,index} in pageCues" :key="index"><button class="text-button cue-time" @click="$emit('seek',cue.startMs)">{{ time(cue.startMs) }} ↗</button><p>{{ cue.text }}</p><div class="row-actions"><button class="text-button" @click="$emit('ask',`subtitle-${index}`)">就此句提问</button><button class="text-button" @click="$emit('adopt',`subtitle-${index}`)">采纳原文</button></div></li></ol>
      <div v-if="bundle.cues.length>50" class="row-actions"><button :disabled="page===0" @click="page--">上一页</button><span>{{ page+1 }} / {{ Math.ceil(bundle.cues.length/50) }}</span><button :disabled="(page+1)*50>=bundle.cues.length" @click="page++">下一页</button></div>
    </template>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <dialog ref="dialog" class="reader-adopt" aria-label="导入字幕" @cancel="saving && $event.preventDefault()">
      <form @submit.prevent="save"><header class="panel-heading"><h2>导入字幕</h2><button type="button" :disabled="saving" aria-label="关闭字幕导入" @click="dialog.close()">×</button></header>
        <label>选择字幕文件<input type="file" accept=".srt,.vtt" :disabled="saving" @change="readFile" /></label><p class="hint">UTF-8 · SRT / VTT · 最多5000句。时间采用字幕文件中的标注。</p><p>{{ filename }}</p>
        <p v-if="error" class="error" role="alert">{{ error }}</p><div class="row-actions"><button :disabled="saving || !content">{{ saving?'正在保存…':'保存字幕' }}</button><button type="button" :disabled="saving" @click="dialog.close()">取消</button></div>
      </form>
    </dialog>
  </section>
</template>
<script setup>
import {computed,ref,watch,onUnmounted} from 'vue';
import {apiRequest,captureAuthSession} from './api.js';
import {readingTime as time} from './readingTime.js';
const props=defineProps({mediaId:Number,bundle:{type:Object,default:()=>({revision:0,cues:[]})}}),emit=defineEmits(['updated','seek','ask','adopt']);
const dialog=ref(null),filename=ref(''),content=ref(''),error=ref(''),saving=ref(false),page=ref(0);
const pageCues=computed(()=>props.bundle.cues.slice(page.value*50,(page.value+1)*50).map((cue,i)=>({cue,index:page.value*50+i})));
let generation=0,controller;
watch(()=>props.bundle,()=>{page.value=0;});
async function readFile(event){error.value='';filename.value='';content.value='';const file=event.target.files?.[0];if(!file)return;const run=++generation;
  if(file.size>1500000 || !/\.(srt|vtt)$/i.test(file.name)){error.value='请选择最多1.5MB的SRT/VTT文件';return;}
  const text=await file.text();if(run!==generation)return;if(text.length>500000 || text.includes('\ufffd')){error.value='请使用UTF-8编码且不超过500000字';return;}filename.value=file.name;content.value=text;
}
async function persist(name,text){if(saving.value)return;const run=++generation,id=props.mediaId,session=captureAuthSession();saving.value=true;error.value='';controller=new AbortController();
  try{const response=await apiRequest(`/media/${id}/reading/subtitles`,{method:'POST',signal:controller.signal,headers:{'Content-Type':'application/json'},body:JSON.stringify({filename:name,content:text,baseRevision:props.bundle.revision})});
    if(!session() || run!==generation)return;if(!response.ok)throw new Error((await response.text()) || '字幕保存失败');dialog.value.close();emit('updated');
  }catch(e){if(run===generation && session() && e.name!=='AbortError')error.value=e.message;}finally{if(run===generation)saving.value=false;}
}
function save(){return persist(filename.value,content.value);}function clear(){return persist('','');}
onUnmounted(()=>{generation++;controller?.abort();});
</script>
