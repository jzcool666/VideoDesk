<template>
  <section class="reader-suggestions" aria-label="推荐问题">
    <div class="panel-heading"><span>推荐问题</span><button type="button" v-if="!view?.items?.length" :disabled="disabled || loading || submitting || active || view?.attempt>=3" @click="generate">{{ active?'正在生成…':view?.status==='FAILED'?'重试推荐问题':'生成推荐问题' }}</button></div>
    <p v-if="error || view?.error" class="error" role="alert">{{ error || view.error }}</p>
    <p v-if="active" class="hint" role="status">可离开页面，推荐问题会保存。</p>
    <div class="suggestion-list"><button type="button" :disabled="disabled" v-for="prompt in prompts" :key="prompt" @click="$emit('choose',prompt)">{{ prompt }} <span>↗</span></button></div>
  </section>
</template>
<script setup>
// 显示依据原文生成的推荐问题。查询现有任务和用户主动要求生成分开，已保存的推荐可以在重新打开时恢复。
import {computed,watch,onUnmounted} from 'vue';
import {useReadingGeneration} from './useReadingGeneration.js';
const props=defineProps({mediaId:Number,document:Object,selection:Object,disabled:Boolean});defineEmits(['choose']);
const task=useReadingGeneration({mediaId:()=>props.mediaId,document:()=>props.document,kind:'suggestions'});
const {view,error,loading,submitting,generate}=task,active=computed(()=>['QUEUED','RUNNING'].includes(view.value?.status));
const prompts=computed(()=>{
  const selected=props.selection;
  const matching=(view.value?.items || []).filter(item=>item.chapterId===selected.chapterId && item.source===selected.source);
  return matching.length ? [...new Set(matching.map(item=>item.question))] : ['这段内容的主要观点是什么？','这段讲解用了什么方法？'];
});
watch(()=>props.document,task.load,{immediate:true});onUnmounted(task.dispose);
</script>
