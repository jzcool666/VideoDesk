<template>
  <div class="reader-tabs" role="tablist" :aria-label="label" @keydown="move">
    <button v-for="tab in tabs" :id="prefix+'-'+tab.id" :key="tab.id" type="button" role="tab"
      :aria-selected="modelValue===tab.id" :aria-controls="prefix+'-panel'"
      :tabindex="modelValue===tab.id ? 0 : -1" @click="$emit('update:modelValue',tab.id)">
      {{ tab.label }}
    </button>
  </div>
</template>
<script setup>
// 阅读器的标签导航。除点击外，move 还处理键盘切换，让焦点和选中的页签保持一致。
const props=defineProps({tabs:Array,modelValue:String,label:String,prefix:String});
const emit=defineEmits(['update:modelValue']);
function move(event){
  const index=props.tabs.findIndex(tab=>tab.id===props.modelValue);
  const count=props.tabs.length;
  const targets={ArrowRight:(index+1)%count,ArrowLeft:(index+count-1)%count,Home:0,End:count-1};
  if(!Object.hasOwn(targets,event.key))return;
  event.preventDefault();
  const next=targets[event.key];
  emit('update:modelValue',props.tabs[next].id);
  event.currentTarget.querySelectorAll('button')[next].focus();
}
</script>
