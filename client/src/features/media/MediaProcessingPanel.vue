<template>
  <details class="panel media-processing">
    <summary>资料处理与检索索引</summary>
    <p class="hint">{{ labels[view?.status] || '正在读取索引状态' }}<span v-if="view?.keywordAvailable"> · 原文关键词检索可用</span></p>
    <p v-if="view?.localVectorsAvailable && !view.remotePresent" class="hint">本地向量可用，远端索引需要显式修复。</p>
    <p v-if="error || view?.error" class="error" role="alert">{{ error || view.error }}</p>
    <div class="row-actions">
      <button :disabled="busy || active || !view?.keywordAvailable" @click="rebuild">重建检索索引（可能产生模型费用）</button>
      <button :disabled="busy || active" @click="reparse">重新解析语音与画面（可能产生费用）</button>
      <button :disabled="busy" @click="load">刷新处理状态</button>
    </div>
    <p v-if="notice" role="status">{{ notice }}</p>
  </details>
</template>
<script setup>
import {computed,onMounted,onUnmounted,ref} from 'vue';
import {jsonRequest,captureAuthSession} from '../../api.js';
const props=defineProps({mediaId:{type:Number,required:true}});
const view=ref(null),busy=ref(false),error=ref(''),notice=ref('');
const active=computed(()=>['QUEUED','RUNNING'].includes(view.value?.status));
const labels={NOT_BUILT:'尚未建立向量索引',QUEUED:'索引任务已排队',RUNNING:'正在建立索引',READY:'索引就绪',FAILED:'索引建立失败',STALE:'索引已过期或远端数据缺失'};
let disposed=false,timer,revision=0;const controller=new AbortController();
async function load(){
  const run=++revision,current=captureAuthSession();clearTimeout(timer);
  try{const result=await jsonRequest(`/media/${props.mediaId}/index`,{signal:controller.signal});if(disposed||run!==revision||!current())return;view.value=result;error.value='';if(active.value)timer=setTimeout(load,2500);}
  catch(e){if(!disposed&&run===revision&&current()&&e.name!=='AbortError')error.value=e.message;}
}
async function submit(path,body){
  if(busy.value)return;const current=captureAuthSession();busy.value=true;error.value='';notice.value='';
  try{await jsonRequest(path,{method:'POST',signal:controller.signal,headers:{'Content-Type':'application/json'},...(body?{body:JSON.stringify(body)}:{})});
    if(disposed||!current())return;notice.value='任务已持久保存，可离开页面；资料更新后请重新加载阅读页。';await load();}
  catch(e){if(!disposed&&current()&&e.name!=='AbortError')error.value=e.message;}
  finally{if(!disposed&&current())busy.value=false;}
}
function rebuild(){return submit(`/media/${props.mediaId}/index/rebuild`,{requestId:crypto.randomUUID(),expectedSourceVersion:view.value.sourceVersion});}
function reparse(){return submit(`/media/${props.mediaId}/reparse`);}
onMounted(load);onUnmounted(()=>{disposed=true;revision++;clearTimeout(timer);controller.abort();});
</script>
