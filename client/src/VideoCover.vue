<template>
  <div ref="surface" class="video-cover" :aria-label="`${mediaTitle(media)} 视频封面`" role="img">
    <img v-if="media.coverUrl && !imageFailed" :src="media.coverUrl" alt="" loading="lazy" @error="imageFailed = true">
    <video v-else-if="videoSrc" :src="videoSrc" muted playsinline preload="metadata" aria-hidden="true"
      @loadedmetadata="seekFrame" @loadeddata="frameReady = true" @error="failed = true" />
    <div v-if="!media.coverUrl || imageFailed" v-show="!frameReady || failed" class="cover-placeholder">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.3" aria-hidden="true"><rect x="3" y="4" width="18" height="16" rx="3"/><path d="m10 9 5 3-5 3V9Z"/></svg>
      <span>{{ failed ? '封面暂不可用' : media.status === 'COMPLETED' ? '正在载入封面' : '视频处理中' }}</span>
    </div>
  </div>
</template>

<script setup>
// 媒体卡的封面组件。看 seekFrame 怎样在媒体就绪后定位预览帧，以及模板如何选择封面或预览。
import {onMounted, onUnmounted, ref, watch} from 'vue';
import {apiRequest, captureAuthSession} from './api.js';
import {mediaTitle} from './mediaTitle.js';

const props = defineProps({media: {type: Object, required: true}, active: Boolean});
const surface = ref(null), nearby = ref(false), imageFailed = ref(false);
const videoSrc = ref(''), frameReady = ref(false), failed = ref(false);
let observer;

// Use the existing ownership-checked playback endpoint, only for visible library cards.
// No autoplay or AI processing: the native video element holds a frame near the start.
watch(() => [props.active, props.media.status, nearby.value, imageFailed.value], async (_, __, onCleanup) => {
  if (!props.active || !nearby.value || videoSrc.value || failed.value || (props.media.coverUrl && !imageFailed.value) || props.media.status !== 'COMPLETED') return;
  const controller = new AbortController(), session = captureAuthSession();
  let current = true;
  onCleanup(() => {current = false; controller.abort();});
  try {
    const response = await apiRequest(`/media/playback?id=${props.media.id}`, {signal: controller.signal});
    if (!response.ok) throw new Error('封面来源不可用');
    const source = await response.json();
    if (current && session()) videoSrc.value = source;
  } catch (error) {
    if (current && session() && error.name !== 'AbortError') failed.value = true;
  }
});

function seekFrame(event) {
  const video = event.currentTarget;
  if (Number.isFinite(video.duration) && video.duration > 0) video.currentTime = Math.min(1, video.duration / 2);
}
onMounted(() => {
  observer = new IntersectionObserver(entries => {nearby.value = entries[0].isIntersecting;}, {rootMargin: '160px'});
  observer.observe(surface.value);
});
onUnmounted(() => observer?.disconnect());
</script>
