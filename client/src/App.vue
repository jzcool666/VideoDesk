<template>
  <div class="app-stage">
    <BeamsBackground :focused="route.page === 'home'" />

    <header class="navbar" :class="{ 'is-compact': navCompact }">
      <div class="nav-content">
        <a class="brand" href="#/" @click.prevent="navigate('#/')" aria-label="VideoDesk 视频分析站首页">
          <img class="brand-lockup" src="/brand/videodesk-research.png" width="2172" height="724" alt="VideoDesk Research" fetchpriority="high" />
        </a>
        <nav class="site-nav" aria-label="主导航">
          <a href="#/" :class="{active: route.page === 'home' && !isCollectionRoute}" @click.prevent="navigate('#/')">首页</a>
          <a href="#/library" :class="{active: route.page === 'reading' || (route.page === 'home' && route.tab === 'videos' && isCollectionRoute)}" @click.prevent="navigate('#/library')">视频资料库</a>
          <a href="#/workspaces" :class="{active: route.page === 'workspace' || route.tab === 'workspaces'}" @click.prevent="navigate('#/workspaces')">研究工作区</a>
        </nav>
        <div class="nav-controls">
          <button v-if="!currentUser" class="auth-btn" @click="openAuthModal">
            <span class="btn-icon">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"></path><circle cx="12" cy="7" r="4"></circle></svg>
            </span>
            登录 / 注册
          </button>

          <div v-else class="user-profile">
            <span class="user-name">{{ currentUser.nickname }}</span>
            <button class="logout-btn" @click="logout" title="退出登录" aria-label="退出登录">
              <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"></path><polyline points="16 17 21 12 16 7"></polyline><line x1="21" y1="12" x2="9" y2="12"></line></svg>
            </button>
          </div>

          <div class="status-pill" :class="{ 'is-active': uploading }" role="status" aria-live="polite">
            <div class="status-dot"></div>
            <span class="status-text">{{ systemStatusText }}</span>
          </div>
        </div>
      </div>
    </header>

    <main class="main-container">
      <div v-show="route.page === 'home'" class="home-page">
      <MediaUpload :model="upload" />
      <div ref="collectionArea" class="collection-area">
        <nav class="collection-tabs" aria-label="资料分类">
          <a href="#/library" :class="{active:route.tab==='videos'}" :aria-current="route.tab==='videos'?'page':undefined" @click.prevent="navigate('#/library')">视频资料库 <span>{{ list.length }}</span></a>
          <a href="#/workspaces" :class="{active:route.tab==='workspaces'}" :aria-current="route.tab==='workspaces'?'page':undefined" @click.prevent="navigate('#/workspaces')">研究工作区</a>
        </nav>
      <MediaLibrary :model="library" />
        <WorkspaceDirectory v-if="currentUser" :key="currentUser.id" v-show="route.tab === 'workspaces'" @open="openProject" />
        <div v-else class="login-prompt"><button class="auth-btn" @click="openAuthModal">登录后管理我的资料与工作区</button></div>
      </div>
      </div>
      <ResearchWorkspace v-if="currentUser && route.page === 'workspace'" :key="`${currentUser.id}:${route.projectId}`"
        :user-id="currentUser.id" :media="list" :project-id="route.projectId" :section="route.section"
        @back="navigate('#/workspaces')" @section="navigate(`#/workspaces/${route.projectId}/${$event}`)"
        @dirty="workspaceDirty = $event" @analyze="openAgent" @read="navigate(`#/videos/${$event}/read`)" />
      <VideoReader v-if="currentUser && route.page === 'reading'" :key="`${currentUser.id}:${route.mediaId}`" :media-id="route.mediaId" @back="navigate('#/library')" @analyze="openAgent" />
      <section v-if="!currentUser && route.page === 'reading'" class="login-prompt research-ui"><h1>视频图文阅读</h1><button class="primary" @click="openAuthModal">登录以阅读视频</button></section>
      <section v-if="!currentUser && route.page === 'workspace'" class="login-prompt research-ui"><h1>研究工作区</h1><button class="primary" @click="openAuthModal">登录以打开工作区</button></section>
      <footer class="site-footer"><span>VideoDesk</span><a href="#/" @click.prevent="navigate('#/')">首页</a><a href="#/workspaces" @click.prevent="navigate('#/workspaces')">研究工作区</a></footer>

      <AnalysisDrawer :model="analysisPanel" />
      <AuthDialog :model="authentication" />
    </main>
  </div>
</template>
<script setup>
import BeamsBackground from './BeamsBackground.vue';
import ResearchWorkspace from './ResearchWorkspace.vue';
import VideoReader from './VideoReader.vue';
import WorkspaceDirectory from './WorkspaceDirectory.vue';
import AuthDialog from './features/auth/AuthDialog.vue';
import AnalysisDrawer from './features/analysis/AnalysisDrawer.vue';
import MediaLibrary from './features/media/MediaLibrary.vue';
import MediaUpload from './features/media/MediaUpload.vue';
import {useApplicationShell} from './app/useApplicationShell.js';
const {route, navCompact, navigate, isCollectionRoute, currentUser, openAuthModal, logout, uploading, systemStatusText, list, openProject, workspaceDirty, openAgent, collectionArea, authentication, analysisPanel, library, upload}=useApplicationShell();
</script>
<style src="./app.css"></style>
<style src="./site.css"></style>
<style src="./tech.css"></style>
