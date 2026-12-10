<template>
  <ul class="topic-nodes" :class="{'topic-roots':depth===1}">
    <li v-for="node in nodes" :key="node.id">
      <div class="topic-row" :class="{selected:selected===node.id}">
        <button v-if="node.children.length" class="topic-toggle" :aria-label="`${collapsed.has(node.id)?'展开':'收起'}${node.title}`" :aria-expanded="!collapsed.has(node.id)" @click="$emit('toggle',node.id)"><svg class="topic-chevron" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m9 6 6 6-6 6" /></svg></button><span v-else class="topic-toggle-spacer" />
        <button class="topic-location" :aria-current="selected===node.id?'location':undefined" @click="$emit('select',node)"><span>{{ node.title }}</span><time>{{ readingTime(node.startMs) }}–{{ readingTime(node.endMs) }}</time></button>
      </div>
      <OutlineNodes v-if="node.children.length && !collapsed.has(node.id)" :nodes="node.children" :depth="depth+1" :collapsed="collapsed" :selected="selected" @toggle="$emit('toggle',$event)" @select="$emit('select',$event)" />
    </li>
  </ul>
</template>
<script setup>
// 主题目录以树形数据传入；子主题通过递归组件显示，用户选择的节点向上传给阅读器定位。
import {readingTime} from './readingTime.js';
defineProps({nodes:{type:Array,required:true},depth:{type:Number,default:1},collapsed:{type:Set,required:true},selected:String});
defineEmits(['toggle','select']);
</script>
