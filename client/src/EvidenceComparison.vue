<template>
  <details class="panel">
    <summary>跨视频证据对照</summary>
    <label>筛选标签<select v-model="tag"><option value="">全部标签</option>
      <option v-for="value in tags" :key="value">{{ value }}</option></select></label>
    <div class="comparison-scroll" tabindex="0" role="region" aria-label="证据对照表">
      <table>
        <thead>
          <tr><th>用于报告</th><th>来源</th><th>原文与批注</th><th>核验</th></tr>
        </thead>
        <tbody>
          <tr v-for="card in visible" :key="card.id">
            <td>
              <input type="checkbox" v-model="selected" :value="card.id" :aria-label="'选择证据 ' + card.id"
                :disabled="!card.confirmed || (selected.length >= 20 && !selected.includes(card.id))">
            </td>
            <td><button @click="$emit('play',card.mediaId,card.startMs)">{{ names.get(card.mediaId) }} · {{ timeLabel(card.startMs) }}</button></td>
            <td>{{ card.quote }}<p v-if="card.note">{{ card.note }}</p><small>{{ card.tag }}</small></td>
            <td><span class="verification-badge" :class="{confirmed:card.confirmed}">{{ card.confirmed ? '已核验' : '待核验' }}</span></td>
          </tr>
        </tbody>
      </table>
    </div>
    <button class="primary" :disabled="!selected.length" @click="$emit('report',[...selected])">用所选证据准备报告（{{ selected.length }}/20）</button>
  </details>
</template>
<script setup>
// 并排查看已采纳的证据，比较不同来源的引文和标签。选中的卡片 ID 会传回工作区，用于准备报告。
import {ref,computed,watch} from 'vue';
import {mediaTitle} from './mediaTitle.js';
import {timeLabel} from './researchApi.js';
const props=defineProps({cards:Array,sources:Array});
defineEmits(['report','play']);
const selected=ref([]),tag=ref('');
const names=computed(()=>new Map(props.sources.map(m=>[m.id,mediaTitle(m)])));
const tags=computed(()=>[...new Set(props.cards.map(c=>c.tag).filter(Boolean))].sort());
const visible=computed(()=>props.cards.filter(c=>!tag.value || c.tag===tag.value));
watch(()=>props.cards, cards=>{selected.value=selected.value.filter(id=>cards.some(c=>c.id===id && c.confirmed));});
</script>
