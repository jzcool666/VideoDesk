<template>
<section class="hero-section">
        <h1 class="slogan-main">视频资料与分析</h1>
        <p class="slogan-sub">上传视频 · 分析资料 · 核验原文</p>

        <div class="upload-wrapper">
          <input
              type="file"
              id="file-input"
              @change="handleFileChange"
              :accept="acceptedVideoFiles"
              hidden
          />

          <div
              class="upload-magnet"
              :class="{ 'processing': uploading, 'is-dragover': isDragOver }"
              @dragenter.prevent="handleDragEnter"
              @dragover.prevent
              @dragleave.prevent="handleDragLeave"
              @drop.prevent="handleDrop"
          >
            <div class="upload-options" v-if="!uploading">

              <button type="button" class="upload-pane pane-local" :aria-label="isDragOver ? '松手上传' : '上传本地视频，点击 / 拖拽本地文件'" aria-describedby="local-file-formats" @click="chooseVideoFile">
                <span class="pane-content upload-dropzone">
                  <span class="magnet-icon" aria-hidden="true">
                    <svg width="42" height="42" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"></path><polyline points="17 8 12 3 7 8"></polyline><line x1="12" y1="3" x2="12" y2="15"></line></svg>
                  </span>
                  <span class="magnet-eyebrow">LOCAL FILE</span>
                  <span class="magnet-title">上传本地视频</span>
                  <span id="local-file-action" class="magnet-desc">{{ isDragOver ? '松手上传' : '点击 / 拖拽本地文件' }}</span>
                  <span id="local-file-formats" class="upload-formats">
                    <span>{{ supportedVideoFormats }} · <span class="upload-limit">最大 {{ uploadLimit }}</span></span>
                  </span>
                </span>
              </button>

              <div class="upload-pane pane-link">
                <div class="pane-content">
                  <div class="magnet-icon" aria-hidden="true">
                    <svg width="42" height="42" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"></circle><line x1="2" y1="12" x2="22" y2="12"></line><path d="M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1 4-10z"></path></svg>
                  </div>
                  <span class="magnet-eyebrow">WEB LINK</span>
                  <span class="magnet-title">导入视频链接</span>
                  <span class="magnet-desc">公开视频链接 / MP4 直链</span>

                  <form class="url-input-box" @submit.prevent="handleUrlUpload">
                    <input
                        v-model="videoUrl"
                        type="text"
                        inputmode="url"
                        autocomplete="off"
                        spellcheck="false"
                        placeholder="粘贴视频链接，回车解析"
                        aria-label="视频链接"
                        :disabled="uploading"
                    />
                    <button type="submit" class="url-go-btn" :disabled="uploading" aria-label="解析视频链接">
                      <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><polyline points="9 18 15 12 9 6"></polyline></svg>
                    </button>
                  </form>
                </div>
              </div>

            </div>

            <div class="magnet-content busy" v-else>
              <div class="quantum-loader"></div>
              <span class="busy-text">{{ uploadProgress.label }}</span>
              <span v-if="uploadProgress.filename" class="busy-file">{{ uploadProgress.filename }}</span>
              <div
                  v-if="uploadProgress.percent !== null"
                  class="upload-progress"
                  role="progressbar"
                  aria-label="视频上传进度"
                  aria-valuemin="0"
                  aria-valuemax="100"
                  :aria-valuenow="uploadProgress.percent"
              >
                <span :style="{ width: `${uploadProgress.percent}%` }"></span>
              </div>
              <span v-if="uploadProgress.detail" class="busy-stat" aria-live="polite">{{ uploadProgress.detail }}</span>
              <span v-if="uploadProgress.warning" class="busy-warning" role="status">{{ uploadProgress.warning }}</span>
              <div v-if="uploadAbort" class="busy-actions">
                <button type="button" @click="cancelUpload">暂停上传</button>
              </div>
            </div>

          </div>

          <div v-if="resumableFile && !uploading" class="upload-resume" role="status">
            <span>{{ resumeHint }}</span>
            <button type="button" @click="resumeUpload">继续上传</button>
            <button type="button" class="danger" @click="discardResumableUpload">放弃本次上传</button>
          </div>
        </div>
        <transition name="toast-pop">
          <div
              v-if="message"
              class="notification-bar"
              :class="{ 'error': messageIsError }"
              :role="messageIsError ? 'alert' : 'status'"
              :aria-live="messageIsError ? 'assertive' : 'polite'"
              :title="messageIsError ? '点击关闭这条提示' : null"
              @click="dismissMessage"
          >
            {{ message }}
          </div>
        </transition>
      </section>
</template>
<script setup>
// 上传面板支持选择文件、拖入文件或粘贴链接。
// 组件显示进度并发出操作事件，真正的上传过程在 useMediaUpload。
import {toRefs} from 'vue';
import {formatBytes, MAX_UPLOAD_BYTES, VIDEO_FILE_EXTENSIONS} from '../../chunkUpload.js';

const acceptedVideoFiles = VIDEO_FILE_EXTENSIONS.map(extension => `.${extension}`).join(',');
const supportedVideoFormats = VIDEO_FILE_EXTENSIONS.join('、').toUpperCase();
const uploadLimit = formatBytes(MAX_UPLOAD_BYTES).replace('.0 ', ' ');
const props=defineProps({model:{type:Object,required:true}});
const {handleFileChange, uploading, isDragOver, handleDragEnter, handleDragLeave, handleDrop, chooseVideoFile, videoUrl, handleUrlUpload, uploadProgress, uploadAbort, cancelUpload, resumableFile, resumeHint, resumeUpload, discardResumableUpload, message, messageIsError, dismissMessage}=toRefs(props.model);
</script>
