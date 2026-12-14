<template>
  <h3>{{ content.title }}</h3>
  <section v-for="(section, i) in content.sections" :key="i">
    <h4>{{ section.heading }}</h4>
    <ul><li v-for="(claim, j) in section.claims" :key="j">
      {{ claim.text }}
      <button v-for="id in claim.evidenceIds" :key="id" :disabled="disabled" @click="$emit('citation', id)">引用 #{{ id }}</button>
    </li></ul>
  </section>
  <h4>局限与待核验</h4>
  <ul><li v-for="(item, i) in content.limitations" :key="i">{{ item }}</li></ul>
</template>
<script setup>
// 按报告的章节和论点渲染正文。论点带证据编号，用户可以从结论找到它所引用的材料。
defineProps({content: {type: Object, required: true}, disabled: Boolean});
defineEmits(['citation']);
</script>
