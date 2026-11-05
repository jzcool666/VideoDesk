<template>
  <section class="panel reader-suggestions" aria-label="推荐问题">
    <div class="panel-heading"><h2>可以这样问</h2><button v-if="!view?.items?.length" :disabled="loading || submitting || active || view?.attempt>=3" @click="generate">{{ active?'正在生成…':view?.status==='FAILED'?'重试推荐问题':'生成推荐问题' }}</button></div>
    <p v-if="error || view?.error" class="error" role="alert">{{ error || view.error }}</p>
    <p v-if="active" class="hint" role="status">可离开页面，推荐问题会保存。</p>
    <p v-else-if="!view?.items?.length" class="hint">根据原文生成问题，点击后可编辑再提问。</p>
    <div class="suggestion-list"><button v-for="(item,i) in view?.items || []" :key="i" @click="$emit('choose',item)">{{ item.question }} <span>↗</span></button></div>
  </section>
</template>
<script setup>
import {computed,watch,onUnmounted} from 'vue';
import {useReadingGeneration} from './useReadingGeneration.js';
const props=defineProps({mediaId:Number,document:Object});defineEmits(['choose']);
const task=useReadingGeneration({mediaId:()=>props.mediaId,document:()=>props.document,kind:'suggestions'});
const {view,error,loading,submitting,generate}=task,active=computed(()=>['QUEUED','RUNNING'].includes(view.value?.status));
watch(()=>props.document,task.load,{immediate:true});onUnmounted(task.dispose);
</script>
