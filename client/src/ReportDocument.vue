<template>
  <article class="report-document">
    <h3 class="report-doc-title">{{ content.title }}</h3>
    <section v-for="(section, i) in content.sections" :key="i" class="report-doc-section">
      <h4>{{ section.heading }}</h4>
      <ul>
        <li v-for="(claim, j) in section.claims" :key="j">
          <span class="claim-text">{{ claim.text }}</span>
          <span class="claim-citations">
            <button
              v-for="id in claim.evidenceIds"
              :key="id"
              type="button"
              class="citation-chip"
              :disabled="disabled"
              @click="$emit('citation', id)"
            >
              引用 #{{ id }}
            </button>
          </span>
        </li>
      </ul>
    </section>
    <section class="report-doc-limitations">
      <h4>局限与待核验</h4>
      <ul><li v-for="(item, i) in content.limitations" :key="i">{{ item }}</li></ul>
    </section>
  </article>
</template>
<script setup>
// 按报告的章节和论点渲染正文。论点带证据编号，用户可以从结论找到它所引用的材料。
defineProps({content: {type: Object, required: true}, disabled: Boolean});
defineEmits(['citation']);
</script>
