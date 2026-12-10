// 按视频加载阅读文档和播放地址。采纳时从选中材料提取原文和区间，切换视频或账号后丢弃旧请求结果。
import {ref} from 'vue';
import {apiRequest, captureAuthSession} from './api.js';
import {researchRequest} from './researchApi.js';

async function readResponse(response) {
  if (!response.ok) throw new Error((await response.text()) || '读取失败');
  return response.json();
}

export function useVideoReader({mediaId, originProject=()=>null, request=apiRequest, research=researchRequest}) {
  const document=ref(null), playback=ref(''), projects=ref([]), selectedProject=ref('');
  const availableProjects=ref([]), savedProject=ref(null);
  let pendingCreation;
  async function loadDestinations() {
    const current=capture();
    try {
      const all=await research('');
      if (current()) {
        availableProjects.value=all.filter(p=>!p.archived && !projects.value.some(link=>link.id===p.id));
        projectError.value='';
      }
    } catch { if (current()) projectError.value='无法读取可关联项目，请重新打开采纳窗口重试。'; }
  }
  const loading=ref(false), saving=ref(false), error=ref(''), playbackError=ref(''), projectError=ref(''), notice=ref('');
  let generation=0, controller;
  function capture() {
    const current=generation, session=captureAuthSession();
    return () => current===generation && session();
  }
  async function load() {
    controller?.abort(); controller=new AbortController(); generation++;
    const current=capture(), id=mediaId(), signal=controller.signal;
    loading.value=true; saving.value=false; savedProject.value=null; availableProjects.value=[];
    error.value=''; notice.value=''; document.value=null;
    playback.value=''; playbackError.value=''; projects.value=[]; projectError.value=''; selectedProject.value='';
    const results=await Promise.allSettled([
      request(`/media/${id}/reading`, {signal}).then(readResponse),
      request(`/media/playback?id=${id}`, {signal}).then(readResponse),
      research(`?mediaId=${id}`)
    ]);
    if (!current()) return;
    const [doc, video, directory]=results;
    if (doc.status==='fulfilled') document.value=doc.value;
    else error.value=doc.reason.message;
    if (video.status==='fulfilled') playback.value=video.value;
    else playbackError.value='视频暂不可用，可重试加载；原文仍可阅读。';
    if (directory.status==='fulfilled') {
      projects.value=directory.value.filter(p=>!p.archived || p.id===originProject());
      const origin = originProject();
      selectedProject.value = projects.value.some(p => p.id === origin) ? origin
        : projects.value.length === 1 && !origin ? projects.value[0].id : '';
    } else projectError.value='工作区列表读取失败，请重新加载。';
    loading.value=false;
  }
  async function adopt(chapter, source, quote, newProject=null) {
    if (saving.value || !document.value) return false;
    error.value=''; notice.value='';
    const text=quote.trim();
    // Only parsed originals are candidates. AI commentary is never evidence text.
    const originals=['ASR','SUBTITLE'].includes(source) ? [chapter.transcript] : source==='OCR' ? chapter.ocrTexts : [];
    if (!selectedProject.value || !text || text.length>12000 || !originals.some(s=>s?.includes(text))) {
      error.value='请选择工作区并摘录不超过12000字的连续原文。'; return false;
    }
    const current=capture(), id=mediaId(), project=selectedProject.value;
    saving.value=true;
    try {
      // Server verifies owner, project membership, exact segment range and literal quote.
      const evidence={
        mediaId:id,startMs:chapter.startMs,endMs:chapter.endMs,source,quote:text,
        ...(source==='SUBTITLE'?{subtitleVersion:document.value.subtitles.version}:{})
      };
      const linked = projects.value.some(p=>p.id===project);
      let card;
      if (linked) card=await research(`/${project}/evidence`, 'POST', evidence);
      else {
        if (project==='new') {
          const name=newProject?.name?.trim(), question=newProject?.question?.trim();
          if (!name || !question) throw new Error('请填写工作区名称及研究问题');
          if (pendingCreation?.name!==name || pendingCreation?.question!==question || pendingCreation?.mediaId!==id) {
            pendingCreation={name,question,mediaId:id,key:crypto.randomUUID()};
          }
        }
        card=await research('/reading-adoptions','POST', {
          ...(project==='new' ? {newProject,creationKey:pendingCreation.key} : {projectId:project}), evidence
        });
      }
      if (!current()) return false;
      savedProject.value=card.projectId ?? project;
      if (!linked) {
        projects.value.push({id:savedProject.value,name:newProject?.name || availableProjects.value.find(p=>p.id===project)?.name});
        selectedProject.value=savedProject.value;
        availableProjects.value=availableProjects.value.filter(p=>p.id!==savedProject.value);
        pendingCreation=null;
      }
      notice.value=`已保存为待核验证据 #${card.id}`;
      return true;
    } catch (e) { if (current()) error.value=e.message; return false; }
    finally { if (current()) saving.value=false; }
  }
  async function linkDestination(details) {
    if (saving.value || !document.value || !selectedProject.value) return null;
    const current=capture(), id=mediaId();
    let project=selectedProject.value;
    saving.value=true; error.value='';
    try {
      if (project==='new') {
        const name=details.name.trim(), question=details.question.trim();
        if (!name || !question) throw new Error('请填写工作区名称及研究问题');
        const created=await research('', 'POST', {name,question});
        if (!current()) return null;
        // Keep the created destination selected if linking fails and the user retries.
        availableProjects.value=[...availableProjects.value,created];
        selectedProject.value=project=created.id;
      }
      if (!projects.value.some(p=>p.id===project && !p.archived)) {
        await research(`/${project}/media`, 'POST', {mediaId:id});
      }
      return current() ? project : null;
    } catch (e) { if(current())error.value=e.message; return null; }
    finally { if(current())saving.value=false; }
  }
  function dispose() { generation++; controller?.abort(); }
  return {document,playback,projects,selectedProject,availableProjects,loadDestinations,savedProject,loading,saving,error,playbackError,projectError,notice,load,adopt,linkDestination,dispose};
}
