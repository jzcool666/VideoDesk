<template>
<section v-if="list.length > 0" v-show="route.tab === 'videos'" class="workspace-section">
  <div class="section-header">
    <div class="library-title">
      <h3>视频资料库</h3>
      <div class="count-chip">{{ list.length }} 个视频</div>
    </div>
    <div class="library-controls">
      <div class="pill-filter" role="group" aria-label="状态筛选">
        <button type="button" :class="{ active: statusFilter === 'all' }" @click="statusFilter = 'all'">全部</button>
        <button type="button" :class="{ active: statusFilter === 'ready' }" @click="statusFilter = 'ready'">已就绪</button>
        <button type="button" :class="{ active: statusFilter === 'processing' }" @click="statusFilter = 'processing'">处理中</button>
      </div>
      <div class="pill-filter" role="group" aria-label="视图模式">
        <button type="button" :class="{ active: viewMode === 'grid' }" @click="viewMode = 'grid'" title="卡片视图">卡片</button>
        <button type="button" :class="{ active: viewMode === 'list' }" @click="viewMode = 'list'" title="紧凑列表">列表</button>
      </div>
      <label class="library-search">
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><circle cx="11" cy="11" r="8"></circle><line x1="21" y1="21" x2="16.65" y2="16.65"></line></svg>
        <input v-model="searchQuery" type="search" placeholder="搜索视频名称" aria-label="搜索视频名称" />
      </label>
    </div>
  </div>

  <div class="card-grid" :class="{ 'is-list': viewMode === 'list' }">
    <div v-for="item in visibleList" :key="item.id" class="project-card">
      <div class="card-cover" @click="navigate(`#/videos/${item.id}/read`)">
        <VideoCover :key="`${currentUser?.id ?? 'guest'}:${item.id}`" :media="item" :active="route.page === 'home' && route.tab === 'videos' && !!currentUser" />
        <button
          class="delete-btn"
          :disabled="deletingId === item.id"
          :title="deletingId === item.id ? '正在删除…' : '删除视频'"
          :aria-label="`删除 ${mediaTitle(item)}`"
          @click.stop="deleteItem(item)"
        >
          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
            <polyline points="3 6 5 6 21 6"></polyline><path d="M19 6l-1 14H6L5 6"></path><path d="M8 6V4h8v2"></path>
          </svg>
        </button>
        <a class="card-reading-link" :href="`#/videos/${item.id}/read`" @click.stop.prevent="navigate(`#/videos/${item.id}/read`)">图文阅读 <span aria-hidden="true">↗</span></a>
      </div>

      <div class="card-meta">
        <MediaNameEditor :media="item" @saved="updateMediaName" />
        <div class="meta-tags">
          <time class="time-tag" :datetime="item.uploadTime">{{ formatTime(item.uploadTime) }}</time>
          <span class="status-indicator" :class="cardStatusClass(item)" :title="cardStatusTitle(item)">
            {{ cardStatusLabel(item) }}
          </span>
        </div>
      </div>

      <div class="action-dock">
        <button
          class="dock-item"
          :disabled="item.status !== 'COMPLETED'"
          aria-label="下载音频"
          :title="actionTitle(item, '下载音频') || '下载 MP3 音频'"
          @click="downloadAudio(item)"
        >
          <span class="item-icon">
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M9 18V5l12-2v13"></path><circle cx="6" cy="18" r="3"></circle><circle cx="18" cy="16" r="3"></circle></svg>
          </span>
        </button>

        <button
          class="dock-item"
          :disabled="item.status !== 'COMPLETED'"
          aria-label="提取文字"
          :title="actionTitle(item, '提取文字') || '提取语音转写文本'"
          @click="transcribe(item.id)"
        >
          <span class="item-icon">
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"></path><polyline points="14 2 14 8 20 8"></polyline><line x1="16" y1="13" x2="8" y2="13"></line><line x1="16" y1="17" x2="8" y2="17"></line><polyline points="10 9 9 9 8 9"></polyline></svg>
          </span>
        </button>

        <button
          class="dock-item ai-core"
          :disabled="item.status !== 'COMPLETED'"
          :title="actionTitle(item, '打开 Video Agent') || '使用 Video Agent 深度分析'"
          @click="openAgent(item)"
        >
          <span class="item-icon">
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="4" width="16" height="16" rx="2" ry="2"></rect><rect x="9" y="9" width="6" height="6"></rect><line x1="9" y1="1" x2="9" y2="4"></line><line x1="15" y1="1" x2="15" y2="4"></line><line x1="9" y1="20" x2="9" y2="23"></line><line x1="15" y1="20" x2="15" y2="23"></line><line x1="20" y1="9" x2="23" y2="9"></line><line x1="20" y1="14" x2="23" y2="14"></line><line x1="1" y1="9" x2="4" y2="9"></line><line x1="1" y1="14" x2="4" y2="14"></line></svg>
          </span>
          <span class="item-label">Video Agent</span>
        </button>
      </div>
    </div>
  </div>
  <div v-if="visibleList.length === 0" class="library-empty">
    <p>{{ searchQuery ? `没有找到“${searchQuery}”` : '当前筛选条件下没有视频' }}</p>
    <button type="button" @click="searchQuery = ''; statusFilter = 'all'">重置筛选条件</button>
  </div>
</section>

<div v-if="currentUser && (listError || !list.length)" v-show="route.tab === 'videos'" class="library-empty" role="status">
  <p>{{ listLoading ? '正在加载视频资料库…' : listError || '还没有视频，上传本地文件或粘贴视频链接即可开始研究。' }}</p>
  <button v-if="listError" type="button" :disabled="listLoading" @click="fetchList({ notify: true })">重新加载</button>
</div>
</template>
<script setup>
// 资料库列表显示视频和任务状态。支持状态筛选与卡片/列表双视图切换。
import {toRefs} from 'vue';
import VideoCover from '../../VideoCover.vue';
import MediaNameEditor from '../../MediaNameEditor.vue';
const props=defineProps({model:{type:Object,required:true}});
const {list, searchQuery, statusFilter, viewMode, visibleList, deletingId, mediaTitle, deleteItem, currentUser, route, navigate, updateMediaName, formatTime, cardStatusClass, cardStatusTitle, cardStatusLabel, actionTitle, downloadAudio, transcribe, openAgent, listError, listLoading, fetchList}=toRefs(props.model);
</script>
