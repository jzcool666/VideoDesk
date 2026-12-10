// 根组件的共享状态。先找当前路由和登录用户，再按入口跟进上传、分析和任务订阅；这些功能需要在离开页面或退出账号时清理。
import {useAuthentication} from '../features/auth/useAuthentication.js';
import {useTheme} from './useTheme.js';
import {readStorage, removeStorage} from '../storage.js';
import {useMediaUpload} from '../features/media/useMediaUpload.js';
import { computed, nextTick, ref, watch, onMounted, onUnmounted } from 'vue'
import { apiRequest, captureAuthSession, clearAuthToken, hasAuthToken, jsonRequest } from '../api'
import { DEMO_ITEM } from '../demoData'
import { createTaskStreams } from '../taskEvents'
import { useAnalysisWorkspace } from '../useAnalysisWorkspace'
import {mediaTitle} from '../mediaTitle.js'
import {useSiteNavigation} from '../siteNavigation.js'
import { taskElapsedMs } from '../taskElapsed.js'
import {reactive} from 'vue';

/** Coordinates per-page state and cross-feature lifecycle; views consume explicit feature models. */
export function useApplicationShell(){

// --- 变量定义 ---
const DEMO_MODE = new URLSearchParams(window.location.search).has('demo')
const MESSAGE_TIMEOUT_MS = 4000
const HEALTH_CHECK_INTERVAL_MS = 30_000
const HEALTH_CHECK_TIMEOUT_MS = 5_000

const message = ref('')
const messageIsError = ref(false)

const list = ref([])
const listLoading = ref(false)
const listError = ref('')
let listRequestVersion = 0

const { theme, isDark, themeLabel, toggleTheme } = useTheme()
const searchQuery = ref('')
const statusFilter = ref('all')
const viewMode = ref('grid')
const videoPlayer = ref(null)
const sidebarPanel = ref(null)
const sidebarBody = ref(null)

const deletingId = ref(null)
const isOffline = ref(typeof navigator !== 'undefined' && navigator.onLine === false)
const serviceReachable = ref(null)
let healthProbe = null
let healthCheckInterval = null
const navCompact = ref(false)
let navScrollFrame = null
function updateNavCompact() {
  navScrollFrame = null
  // Separate enter/exit thresholds prevent flickering near the transition.
  if (window.scrollY > 80) navCompact.value = true
  else if (window.scrollY < 32) navCompact.value = false
}
function handleNavScroll() {
  if (navScrollFrame === null) navScrollFrame = window.requestAnimationFrame(updateNavCompact)
}
const activeTasks = ref([])
const elapsedSeconds = ref(null)
const visibleList = computed(() => {
  const query = searchQuery.value.trim().toLocaleLowerCase()
  return list.value.filter(item => {
    if (statusFilter.value === 'ready' && item.status !== 'COMPLETED') return false
    if (statusFilter.value === 'processing' && !activeTaskOf(item.id) && item.status !== 'PROCESSING') return false
    if (!query) return true
    return `${item.filename || ''} ${item.displayName || ''}`.toLocaleLowerCase().includes(query)
  })
})

const currentUser = ref(null)
const authSession=useAuthentication({currentUser,notify:(...args)=>showMsg(...args),refresh:(...args)=>fetchList(...args),restoreFocus:element=>restoreFocus(element)});
const {authPanel, showAuthModal, authMode, authLoading, authMessage, authError, authForm, openAuthModal, closeAuthModal, handleAuth, switchAuthMode}=authSession;
const mediaUpload=useMediaUpload({currentUser,message,messageIsError,demo:DEMO_MODE,
  notify:(...args)=>showMsg(...args),requestAuth:()=>openAuthModal(),
  refresh:(...args)=>fetchList(...args),analyze:item=>openAgent(item)});
const {file, videoUrl, uploading, uploadProgress, uploadAbort, resumableFile, resumableChunks, isDragOver, resumeHint, handleDragEnter, handleDragLeave, resetDragState, handleFileChange, handleDrop, cancelUpload, resumeUpload, discardResumableUpload, handleUrlUpload, chooseVideoFile}=mediaUpload;
const workspaceDirty = ref(false), collectionArea = ref(null)
const isCollectionRoute = ref(window.location.hash === '#/library' || window.location.hash === '#/workspaces')
// 地址变化由导航模块处理；未保存编辑由工作区上报，两者在这里连接，浏览器后退也能触发同一次离开检查。
const navigation = useSiteNavigation({
  canLeave: (from, to) => from.page !== 'workspace' || (to.page === 'workspace' && from.projectId === to.projectId) || !workspaceDirty.value || window.confirm('有尚未保存的编辑，确定离开工作区吗？'),
  afterNavigate: async (next, hash) => {
    isCollectionRoute.value = hash === '#/library' || hash === '#/workspaces'
    await nextTick()
    if (next.page === 'home' && isCollectionRoute.value) collectionArea.value?.scrollIntoView({behavior:'instant',block:'start'})
    else window.scrollTo({top:0,behavior:'instant'})
  }
})
const {route,navigate} = navigation
function openProject(id) {navigate(`#/workspaces/${id}/evidence`)}
function updateMediaName(updated) {
  list.value = list.value.map(item => item.id === updated.id ? {...item,...updated} : item)
  showMsg('视频显示名称已保存')
}

const taskStreams = createTaskStreams({
  onActiveChange: tasks => { activeTasks.value = tasks }
})

let messageTimer = null
let elapsedTimer = null

let focusBeforeSidebar = null

// --- 状态展示 ---
const activeTaskOf = mediaId => activeTasks.value.find(task => String(task.id) === String(mediaId))

const systemStatus = computed(() => {
  if (isOffline.value) return {kind: 'unavailable', label: '网络已断开'}
  if (serviceReachable.value === false) return {kind: 'unavailable', label: '服务不可达'}
  if (uploading.value) {
    const label = uploadProgress.value.percent !== null
      ? `上传 ${uploadProgress.value.percent}%`
      : '处理中'
    return {kind: 'busy', label}
  }
  if (activeTasks.value.length) return {kind: 'busy', label: `后台任务 ${activeTasks.value.length}`}
  if (DEMO_MODE) return {kind: 'idle', label: '演示模式'}
  if (serviceReachable.value) return {kind: 'ready', label: '系统就绪'}
  return {kind: 'idle', label: '检查服务中'}
})

async function checkServiceHealth() {
  if (DEMO_MODE || isOffline.value || healthProbe) return
  const probe = new AbortController()
  healthProbe = probe
  const timeout = setTimeout(() => probe.abort(), HEALTH_CHECK_TIMEOUT_MS)
  let reachable = false
  try {
    reachable = await jsonRequest('/health', {signal: probe.signal, cache: 'no-store'}) === 'UP'
  } catch {
    // A transport error or timeout leaves the service unreachable until the next check.
  } finally {
    clearTimeout(timeout)
    if (healthProbe === probe) {
      serviceReachable.value = reachable
      healthProbe = null
    }
  }
}

function cancelHealthCheck() {
  healthProbe?.abort()
  healthProbe = null
}

const cardStatusClass = item => {
  if (activeTaskOf(item.id)) return 'processing'
  return mediaStatusClass(item.status)
}
const cardStatusLabel = item => {
  const task = activeTaskOf(item.id)
  if (task) return task.type === 'ai' ? 'AI 分析中' : '文字提取中'
  return mediaStatusLabel(item.status)
}
const cardStatusTitle = item => {
  const task = activeTaskOf(item.id)
  if (!task) return null
  return task.type === 'ai'
    ? 'AI 分析正在后台执行，完成后会提示你'
    : '文字提取正在后台执行，完成后会提示你'
}
const actionTitle = (item, label) => item.status === 'COMPLETED'
  ? null
  : `视频尚未处理完成，暂时无法${label}`

const elapsedLabel = computed(() => {
  const total = elapsedSeconds.value
  if (total === null) return ''
  const minutes = String(Math.floor(total / 60)).padStart(2, '0')
  return `${minutes}:${String(total % 60).padStart(2, '0')}`
})

const loadingHeadline = computed(() => {
  const fallback = sidebar.value.type === 'ai'
    ? 'Agent 正在分析视频证据'
    : '正在识别视频语音'
  const headline = sidebar.value.statusMessage || fallback
  return elapsedLabel.value ? `${headline} · 已耗时 ${elapsedLabel.value}` : headline
})

const transcriptMeta = computed(() => {
  const length = sidebar.value.content?.length || 0
  if (!length) return ''
  return `共 ${length.toLocaleString('zh-CN')} 字`
})

/** 成功提示自动消失；错误提示保留到用户点掉，避免关键失败原因 4 秒后就没了。 */
const showMsg = (msg, isError = false) => {
  clearTimeout(messageTimer)
  messageTimer = null
  message.value = msg
  messageIsError.value = isError
  if (isError) return
  messageTimer = setTimeout(() => {
    if (message.value !== msg) return
    message.value = ''
    messageIsError.value = false
  }, MESSAGE_TIMEOUT_MS)
}

const dismissMessage = () => {
  if (!messageIsError.value) return
  clearTimeout(messageTimer)
  messageTimer = null
  message.value = ''
  messageIsError.value = false
}

const fetchList = async ({ notify = false } = {}) => {
  const requestVersion = ++listRequestVersion
  const isCurrentSession = captureAuthSession()
  // 列表查询可能比用户退出、重新登录或下一次刷新更晚返回。只有仍属于当前登录和刷新批次的响应才可写回列表。
  const isCurrentRequest = () => requestVersion === listRequestVersion && isCurrentSession()
  if (DEMO_MODE) return list.value
  if (!currentUser.value) {
    list.value = []
    return list.value
  }
  listLoading.value = true
  listError.value = ''
  try {
    // 带时间戳绕开浏览器缓存，避免删除/新增之后列表还是旧的。
    const res = await apiRequest(`/media/list?_t=${Date.now()}`)
    if (res.status === 401) return null
    if (!res.ok) throw new Error('加载视频列表失败')
    const media = await res.json()
    if (!isCurrentRequest()) return null
    list.value = media
  } catch (error) {
    if (!isCurrentRequest()) return null
    console.error(error)
    listError.value = '视频资料库加载失败，请稍后重试'
    if (notify) showMsg('视频资料库加载失败，请稍后刷新', true)
    return null
  } finally {
    if (isCurrentRequest()) listLoading.value = false
  }
  return list.value
}

const mediaStatusClass = status => ['COMPLETED', 'PROCESSING', 'FAILED'].includes(status)
  ? status.toLowerCase()
  : 'unknown'
const mediaStatusLabel = status => ({
  COMPLETED: '已就绪',
  PROCESSING: '处理中',
  FAILED: '处理失败'
})[status] || '等待中'

const {
  sidebar,
  goalPresets,
  traceStages,
  renderedMarkdown,
  transcribe,
  closeSidebar,
  openAgent,
  submitAgent,
  startNewAnalysis,
  showDemoResult,
  startPlanEdit,
  cancelPlanEdit,
  addPlanTask,
  removePlanTask,
  rerunWithPlan,
  submitFollowUp,
  searchEvidence,
  sendFeedback,
  retryPlayback,
  handlePlaybackError,
  resetWorkspace,
  discardMediaWorkspace,
  formatPercent
} = useAnalysisWorkspace({
  demoMode: DEMO_MODE,
  taskStreams,
  showMessage: showMsg,
  refreshMediaList: fetchList,
  findMediaItem: id => list.value.find(item => item.id === id),
  onAnswerAppended: () => scrollToLatestAnswer()
})

/** 追问的答案追加在长文末尾，主动滚过去，否则用户会以为“点了没反应”。 */
const scrollToLatestAnswer = async () => {
  await nextTick()
  const container = sidebarBody.value?.querySelector('.markdown-content')
  if (!container) return
  const headings = container.querySelectorAll('h2, h3')
  const anchor = headings.length ? headings[headings.length - 1] : container.lastElementChild
  anchor?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

const seekVideo = seconds => {
  if (!Number.isFinite(seconds)) return
  const player = videoPlayer.value
  if (!player) {
    if (sidebar.value.playbackError) {
      showMsg('原视频加载失败，无法跳转，可先点“重新加载”', true)
    } else if (sidebar.value.playbackLoading) {
      showMsg('原视频还在载入，稍等一下再点这个时间戳')
    } else {
      showMsg('这个视频暂时没有可播放的原片，无法跳转', true)
    }
    return
  }
  if (player.readyState === 0) {
    player.addEventListener('loadedmetadata', () => seekVideo(seconds), { once: true })
    return
  }
  const duration = player.duration
  const maxTime = Number.isFinite(duration) ? Math.max(0, duration - 0.1) : Number.MAX_SAFE_INTEGER
  player.currentTime = Math.min(Math.max(0, seconds), maxTime)
  player.play().catch(() => {})
  player.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
}

const seekEvidence = event => {
  const link = event.target.closest('a[href^="#video-t="]')
  if (!link) return
  event.preventDefault()
  seekVideo(Number(link.getAttribute('href').split('=')[1]))
}

const seekToEvidence = timestampMs => seekVideo(Number(timestampMs) / 1000)
const formatEvidenceTime = timestampMs => {
  const seconds = Math.max(0, Math.floor(Number(timestampMs) / 1000))
  const hours = Math.floor(seconds / 3600)
  const minutes = Math.floor((seconds % 3600) / 60)
  const time = `${String(minutes).padStart(2, '0')}:${String(seconds % 60).padStart(2, '0')}`
  return hours ? `${String(hours).padStart(2, '0')}:${time}` : time
}

/** Clipboard API 在非 HTTPS 环境不可用，这里保留一条降级路径，避免“复制失败”变成死路。 */
const copyToClipboard = async text => {
  try {
    await navigator.clipboard.writeText(text)
    return true
  } catch {
    // 继续走下面的降级方案。
  }
  try {
    const scratch = document.createElement('textarea')
    scratch.value = text
    scratch.setAttribute('readonly', '')
    scratch.style.position = 'fixed'
    scratch.style.top = '0'
    scratch.style.opacity = '0'
    document.body.appendChild(scratch)
    scratch.select()
    const copied = document.execCommand('copy')
    document.body.removeChild(scratch)
    return copied
  } catch {
    return false
  }
}

const copyResult = async () => {
  const content = sidebar.value.content
  if (!content) {
    showMsg('还没有可复制的内容', true)
    return
  }
  const label = sidebar.value.type === 'ai' ? '分析结果' : '转写全文'
  if (await copyToClipboard(content)) showMsg(`${label}已复制`)
  else showMsg('复制失败，请手动选中内容后复制', true)
}

const resultFileBaseName = () => {
  const title = sidebar.value.title || ''
  const raw = title.split(' · ').slice(1).join(' · ') || title
  const cleaned = raw.replace(/\.[^/.]+$/, '').replace(/[\\/:*?"<>|]/g, '_').trim()
  return cleaned || (sidebar.value.type === 'ai' ? 'analysis' : 'transcript')
}

const downloadResult = () => {
  const content = sidebar.value.content
  if (!content) {
    showMsg('还没有可导出的内容', true)
    return
  }
  const isMarkdown = sidebar.value.type === 'ai'
  const blob = new Blob([content], {
    type: isMarkdown ? 'text/markdown;charset=utf-8' : 'text/plain;charset=utf-8'
  })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `${resultFileBaseName()}.${isMarkdown ? 'md' : 'txt'}`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  // 立刻 revoke 在部分浏览器会导致下载拿不到内容，延后一拍更稳。
  setTimeout(() => URL.revokeObjectURL(url), 0)
  showMsg(`已导出 ${link.download}`)
}

const deleteItem = async (item) => {
  if (DEMO_MODE) {
    list.value = list.value.filter(i => i.id !== item.id)
    discardMediaWorkspace(item.id)
    showMsg('演示任务已移除')
    return
  }
  if (deletingId.value) return
  const runningTask = activeTaskOf(item.id)
  const warning = runningTask
    ? '\n\n注意：该视频还有任务正在后台执行，删除后这次的结果会丢失。'
    : ''
  if (!confirm(`确认要永久删除 "${mediaTitle(item)}" 吗？${warning}`)) return
  deletingId.value = item.id
  const isCurrentSession = captureAuthSession()
  try {
    const res = await apiRequest(`/media/delete?id=${item.id}`, { method: 'DELETE' })
    const text = await res.text()
    if (!isCurrentSession()) return
    if (res.ok) {
      listRequestVersion += 1
      listLoading.value = false
      showMsg(`已删除 ${mediaTitle(item)}`)
      list.value = list.value.filter(i => i.id !== item.id)
      discardMediaWorkspace(item.id)
    } else {
      showMsg('❌ ' + text, true)
    }
  } catch (e) {
    if (!isCurrentSession()) return
    showMsg('❌ 删除请求失败', true)
  } finally {
    if (isCurrentSession()) deletingId.value = null
  }
}

const formatTime = (timeStr) => {
  if (!timeStr) return '--'
  const date = new Date(timeStr)
  if (Number.isNaN(date.getTime())) return '--'
  return `${date.getMonth() + 1}/${date.getDate()} ${String(date.getHours()).padStart(2, '0')}:${String(date.getMinutes()).padStart(2, '0')}`
}

const downloadAudio = async (item) => {
  if (DEMO_MODE) {
    showMsg(`演示模式：${item.filename} 音频已准备`)
    return
  }
  let fileName = item.filename || 'audio.mp3';
  fileName = fileName.replace(/\.[^/.]+$/, "") + ".mp3";
  try {
    showMsg('正在转码并下载...')
    const res = await apiRequest(`/analysis/download?id=${item.id}`)
    // 失败时后端返回的是 JSON 信封，api.js 会把 message 解包给 text()，
    // 这里读出来向上抛，避免把“视频不存在 / 无权访问 / 转码失败”统一显示成同一句话。
    if (!res.ok) throw new Error((await res.text()) || '请稍后重试')
    const blob = await res.blob()
    const downloadUrl = window.URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = downloadUrl
    link.download = fileName
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    window.URL.revokeObjectURL(downloadUrl)
    showMsg('✅ 下载完成')
  } catch (e) {
    showMsg('音频下载失败：' + (e?.message || '请稍后重试'), true)
  }
}

const restoreFocus = element => {
  if (element?.isConnected && typeof element.focus === 'function') element.focus()
}

const closeActiveOverlay = () => {
  if (showAuthModal.value) closeAuthModal()
  else if (sidebar.value.visible) closeSidebar()
}
const handleKeydown = event => {
  if (event.key === 'Escape') closeActiveOverlay()
}

/** 弹窗内循环 Tab，键盘用户不会一路跳到被遮住的背景里。 */
const trapAuthFocus = event => {
  trapPanelFocus(event, authPanel.value)
}
const trapPanelFocus = (event, panel) => {
  if (event.key !== 'Tab' || !panel) return
  const focusable = [...panel.querySelectorAll('button, input, textarea, select, a[href], summary, [tabindex]:not([tabindex="-1"])')]
    .filter(element => !element.disabled && element.offsetParent !== null)
  if (!focusable.length) return
  const first = focusable[0]
  const last = focusable[focusable.length - 1]
  const active = document.activeElement
  if (event.shiftKey && (active === first || active === panel || !panel.contains(active))) {
    event.preventDefault()
    last.focus()
  } else if (!event.shiftKey && active === last) {
    event.preventDefault()
    first.focus()
  }
}

/** 退出与登录失效走同一套清理，避免两处漏掉不同的字段。 */
const resetSessionState = () => {
  mediaUpload.invalidate()
  listRequestVersion += 1
  authSession.invalidate()
  authLoading.value = false
  deletingId.value = null
  listLoading.value = false
  listError.value = ''
  uploadAbort.value = null
  taskStreams.stopAll()
  resetWorkspace()
  workspaceDirty.value = false
  currentUser.value = null
  list.value = []
  searchQuery.value = ''
  videoUrl.value = ''
  file.value = null
  resumableFile.value = null
  resumableChunks.value = { done: 0, total: 0 }
  uploading.value = false
}

let storageSyncVersion = 0
async function syncStoredSession(event) {
  if (DEMO_MODE || (event.key !== null && !['videodesk:authToken', 'videodesk:user'].includes(event.key))) return
  const version = ++storageSyncVersion
  resetSessionState()
  closeAuthModal()
  clearTimeout(messageTimer)
  message.value=''
  await nextTick()
  if (version !== storageSyncVersion) return
  const saved = readStorage('user')
  if (saved && hasAuthToken()) {
    try { currentUser.value = JSON.parse(saved) } catch { return }
    await fetchList({notify:true})
  }
}

const logout = () => {
  if (workspaceDirty.value && !window.confirm('有尚未保存的编辑，确定退出登录吗？')) return
  if (hasAuthToken()) {
    apiRequest('/user/logout', { method: 'POST' }).catch(() => {})
  }
  removeStorage('user')
  resetSessionState()
  clearAuthToken()
  showMsg('已退出系统')
}

const handleAuthExpired = () => {
  removeStorage('user')
  resetSessionState()
  showMsg('登录状态已失效，请重新登录', true)
  openAuthModal()
}

const handleOnline = () => {
  isOffline.value = false
  checkServiceHealth()
  showMsg('网络已恢复，正在同步最新状态')
  if (currentUser.value) fetchList()
}

const handleOffline = () => {
  isOffline.value = true
  cancelHealthCheck()
  serviceReachable.value = null
  showMsg('网络已断开：上传会自动重试，后台任务会在恢复后继续', true)
}

// 上传中误关标签页会白丢已传分片，这里让浏览器先问一句。
const handleBeforeUnload = event => {
  if (!uploading.value && !workspaceDirty.value) return
  event.preventDefault()
  event.returnValue = ''
}

// 打开弹层时挂上标记类，锁背景滚动的规则只在窄屏生效（见样式里的说明）。
const overlayOpen = computed(() => sidebar.value.visible || showAuthModal.value)
watch(overlayOpen, open => {
  document.body.classList.toggle('overlay-open', open)
})

watch(() => sidebar.value.visible, async visible => {
  if (visible) {
    focusBeforeSidebar = document.activeElement
    await nextTick()
    sidebarPanel.value?.focus()
    return
  }
  restoreFocus(focusBeforeSidebar)
  focusBeforeSidebar = null
})

// The backend's persisted task duration survives panel close/reopen and page reload.
watch(() => [sidebar.value.loading, sidebar.value.taskClock], ([loading, clock]) => {
  clearInterval(elapsedTimer)
  elapsedTimer = null
  elapsedSeconds.value = null
  if (!loading || !clock) return
  // 用服务端记录的任务时间推进显示，因此重新打开面板不会把运行时间重置为零。
  const update = () => { elapsedSeconds.value = Math.floor(taskElapsedMs(clock) / 1000) }
  update()
  if (!clock.finished) elapsedTimer = setInterval(update, 1000)
})

onMounted(() => {
  updateNavCompact()
  window.addEventListener('scroll', handleNavScroll, { passive: true })
  window.addEventListener('storage', syncStoredSession)
  window.addEventListener('auth-expired', handleAuthExpired)
  window.addEventListener('keydown', handleKeydown)
  window.addEventListener('online', handleOnline)
  window.addEventListener('offline', handleOffline)
  window.addEventListener('beforeunload', handleBeforeUnload)
  if (DEMO_MODE) {
    currentUser.value = { id: 1, nickname: 'Agent Demo' }
    list.value = [DEMO_ITEM]
    openAgent(DEMO_ITEM)
    showDemoResult()
    return
  }
  checkServiceHealth()
  healthCheckInterval = setInterval(checkServiceHealth, HEALTH_CHECK_INTERVAL_MS)
  const savedUser = readStorage('user')
  if (savedUser && hasAuthToken()) {
    try {
      currentUser.value = JSON.parse(savedUser)
    } catch(e) {}
  }
  fetchList({ notify: Boolean(currentUser.value) })
  if (isCollectionRoute.value) nextTick(() => collectionArea.value?.scrollIntoView({block:'start'}))
})
onUnmounted(() => {
  window.removeEventListener('scroll', handleNavScroll)
  if (navScrollFrame !== null) window.cancelAnimationFrame(navScrollFrame)
  navigation.dispose()
  mediaUpload.invalidate()
  listRequestVersion += 1
  authSession.invalidate()
  resetWorkspace()
  window.removeEventListener('storage', syncStoredSession)
  window.removeEventListener('auth-expired', handleAuthExpired)
  window.removeEventListener('keydown', handleKeydown)
  window.removeEventListener('online', handleOnline)
  window.removeEventListener('offline', handleOffline)
  clearInterval(healthCheckInterval)
  cancelHealthCheck()
  window.removeEventListener('beforeunload', handleBeforeUnload)
  clearTimeout(messageTimer)
  clearInterval(elapsedTimer)
  uploadAbort.value?.abort()
  document.body.classList.remove('overlay-open')
  taskStreams.stopAll()
})

  const authentication=reactive({showAuthModal, closeAuthModal, trapAuthFocus, authMode, handleAuth, authForm, authLoading, switchAuthMode, authMessage, authError, authPanel});
  const analysisPanel=reactive({sidebar, closeSidebar, trapPanelFocus, sidebarPanel, handlePlaybackError, retryPlayback, submitAgent, goalPresets, loadingHeadline, traceStages, startNewAnalysis, copyResult, downloadResult, searchEvidence, seekToEvidence, formatEvidenceTime, renderedMarkdown, seekEvidence, removePlanTask, addPlanTask, cancelPlanEdit, rerunWithPlan, startPlanEdit, formatPercent, submitFollowUp, sendFeedback, transcriptMeta, sidebarBody, videoPlayer});
  const library=reactive({list, searchQuery, statusFilter, viewMode, visibleList, deletingId, mediaTitle, deleteItem, currentUser, route, navigate, updateMediaName, formatTime, cardStatusClass, cardStatusTitle, cardStatusLabel, actionTitle, downloadAudio, transcribe, openAgent, listError, listLoading, fetchList});
  const upload=reactive({handleFileChange, uploading, isDragOver, handleDragEnter, handleDragLeave, handleDrop, chooseVideoFile, videoUrl, handleUrlUpload, uploadProgress, uploadAbort, cancelUpload, resumableFile, resumeHint, resumeUpload, discardResumableUpload, message, messageIsError, dismissMessage});
  const globalNotice=reactive({message, messageIsError, dismissMessage});
  return {route, navCompact, navigate, currentUser, openAuthModal, logout, systemStatus, list, openProject, workspaceDirty, openAgent, collectionArea, authentication, analysisPanel, library, upload, globalNotice, theme, isDark, themeLabel, toggleTheme};
}
