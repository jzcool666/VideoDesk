<template>
  <div class="app-stage">
    <header class="navbar" :class="{ 'is-compact': navCompact, 'is-home': route.page === 'home' }">
      <div class="nav-content">
        <a class="brand" href="#/" @click.prevent="navigate('#/')" aria-label="VideoDesk 视频智能分析与研究工作台首页">
          <svg class="brand-mark" width="28" height="28" viewBox="0 0 28 28" fill="none" aria-hidden="true">
            <rect x="2" y="3" width="24" height="22" rx="6" fill="currentColor" fill-opacity="0.08" stroke="currentColor" stroke-width="1.6"/>
            <path d="M11 9.5L18.5 14L11 18.5V9.5Z" fill="var(--accent)"/>
            <line x1="6.5" y1="8.5" x2="6.5" y2="19.5" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/>
          </svg>
          <span class="brand-wordmark">
            <strong>VideoDesk</strong>
            <span class="brand-tag">RESEARCH</span>
          </span>
        </a>
        <nav v-if="route.page !== 'home'" class="site-nav" aria-label="主导航">
          <a href="#/" @click.prevent="navigate('#/')">首页</a>
          <a href="#/library" :class="{active: route.page === 'reading'}" @click.prevent="navigate('#/library')">视频资料库</a>
          <a href="#/workspaces" :class="{active: route.page === 'workspace'}" @click.prevent="navigate('#/workspaces')">研究工作区</a>
        </nav>
        <div class="nav-controls">
          <button
            type="button"
            class="theme-toggle"
            :title="themeLabel"
            aria-label="切换浅色或深色主题"
            @click="toggleTheme"
          >
            <svg v-if="isDark" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <circle cx="12" cy="12" r="4"></circle>
              <path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M6.34 17.66l-1.41 1.41M19.07 4.93l-1.41 1.41"></path>
            </svg>
            <svg v-else width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <path d="M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z"></path>
            </svg>
            <span class="theme-toggle-text">{{ isDark ? '深色' : '暖纸' }}</span>
          </button>

          <button v-if="!currentUser" class="auth-btn" @click="openAuthModal">
            <span class="btn-icon">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"></path><circle cx="12" cy="7" r="4"></circle></svg>
            </span>
            登录 / 注册
          </button>

          <div v-else class="user-profile">
            <span class="user-avatar" :title="currentUser.nickname">{{ currentUser.nickname?.slice(0, 1) }}</span>
            <span class="user-name">{{ currentUser.nickname }}</span>
            <button class="logout-btn" @click="logout" :title="currentUser.nickname + ' · 退出登录'" aria-label="退出登录">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"></path><polyline points="16 17 21 12 16 7"></polyline><line x1="21" y1="12" x2="9" y2="12"></line></svg>
            </button>
          </div>

          <div class="status-pill" :class="`is-${systemStatus.kind}`" role="status" aria-live="polite">
            <div class="status-dot"></div>
            <span class="status-text">{{ systemStatus.label }}</span>
          </div>
        </div>
      </div>
    </header>

    <transition name="toast-pop">
      <div
        v-if="globalNotice.message"
        class="global-toast notification-bar"
        :class="{ 'error': globalNotice.messageIsError }"
        :role="globalNotice.messageIsError ? 'alert' : 'status'"
        :aria-live="globalNotice.messageIsError ? 'assertive' : 'polite'"
        :title="globalNotice.messageIsError ? '点击关闭这条提示' : null"
        @click="globalNotice.dismissMessage"
      >
        <span>{{ globalNotice.message }}</span>
        <span v-if="globalNotice.messageIsError" class="toast-dismiss" aria-hidden="true">×</span>
      </div>
    </transition>

    <main class="main-container">
      <div v-show="route.page === 'home'" class="home-page">
        <MediaUpload v-show="route.tab === 'videos'" :model="upload" />
        <div ref="collectionArea" class="collection-area" :class="{ 'directory-view': route.tab === 'workspaces' }">
          <nav class="collection-tabs" aria-label="资料分类">
            <a href="#/library" :class="{active:route.tab==='videos'}" :aria-current="route.tab==='videos'?'page':undefined" @click.prevent="navigate('#/library')">视频资料库 <span>{{ list.length }}</span></a>
            <a href="#/workspaces" :class="{active:route.tab==='workspaces'}" :aria-current="route.tab==='workspaces'?'page':undefined" @click.prevent="navigate('#/workspaces')">研究工作区</a>
          </nav>
          <MediaLibrary :model="library" />
          <WorkspaceDirectory v-if="currentUser && route.page==='home' && route.tab==='workspaces'" :key="currentUser.id" @open="openProject" />
          <div v-if="!currentUser" class="login-prompt"><button class="auth-btn primary" @click="openAuthModal">登录后管理我的资料与工作区</button></div>
        </div>
      </div>
      <ResearchWorkspace v-if="currentUser && route.page === 'workspace'" :key="`${currentUser.id}:${route.projectId}`"
        :user-id="currentUser.id" :media="list" :project-id="route.projectId" :section="route.section"
        @back="navigate('#/workspaces')" @section="navigate(`#/workspaces/${route.projectId}/${$event}`)"
        @dirty="workspaceDirty = $event" @analyze="openAgent" @read="navigate(`#/workspaces/${route.projectId}/videos/${$event}/read`)" />
      <VideoReader v-if="currentUser && route.page === 'reading'" :key="`${currentUser.id}:${route.projectId}:${route.mediaId}`" :user-id="currentUser.id" :origin-project="route.projectId" :media-id="route.mediaId" @back="navigate(route.projectId ? `#/workspaces/${route.projectId}/sources` : '#/library')" @configure="openAgent($event,{intent:'configure'})" @rerun="(item,goal)=>openAgent(item,{intent:'rerun',readingGoal:goal})" @report="id=>navigate('#/workspaces/'+id+'/reports')" />
      <section v-if="!currentUser && route.page === 'reading'" class="login-prompt research-ui"><h1>视频图文阅读</h1><button class="primary" @click="openAuthModal">登录以阅读视频</button></section>
      <section v-if="!currentUser && route.page === 'workspace'" class="login-prompt research-ui"><h1>研究工作区</h1><button class="primary" @click="openAuthModal">登录以打开工作区</button></section>
      <footer class="site-footer">
        <span>VideoDesk · 视频阅读与证据研究工作台</span>
        <div class="footer-links">
          <a href="#/" @click.prevent="navigate('#/')">首页</a>
          <a href="#/workspaces" @click.prevent="navigate('#/workspaces')">研究工作区</a>
        </div>
      </footer>

      <AnalysisDrawer :model="analysisPanel" />
      <AuthDialog :model="authentication" />
    </main>
  </div>
</template>
<script setup>
// 网站根组件按当前页面组合资料库、阅读器和研究工作区。
// 模板负责决定显示谁，跨页面的状态、主题和全局通知集中在 useApplicationShell。
import ResearchWorkspace from './ResearchWorkspace.vue';
import VideoReader from './VideoReader.vue';
import WorkspaceDirectory from './WorkspaceDirectory.vue';
import AuthDialog from './features/auth/AuthDialog.vue';
import AnalysisDrawer from './features/analysis/AnalysisDrawer.vue';
import MediaLibrary from './features/media/MediaLibrary.vue';
import MediaUpload from './features/media/MediaUpload.vue';
import {useApplicationShell} from './app/useApplicationShell.js';
const {route, navCompact, navigate, currentUser, openAuthModal, logout, systemStatus, list, openProject, workspaceDirty, openAgent, collectionArea, authentication, analysisPanel, library, upload, globalNotice, isDark, themeLabel, toggleTheme}=useApplicationShell();
</script>
