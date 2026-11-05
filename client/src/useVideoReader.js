import {ref} from 'vue';
import {apiRequest, captureAuthSession} from './api.js';
import {researchRequest} from './researchApi.js';

async function readResponse(response) {
  if (!response.ok) throw new Error((await response.text()) || '读取失败');
  return response.json();
}

export function useVideoReader({mediaId, request=apiRequest, research=researchRequest}) {
  const document=ref(null), playback=ref(''), projects=ref([]), selectedProject=ref('');
  const loading=ref(false), saving=ref(false), error=ref(''), playbackError=ref(''), projectError=ref(''), notice=ref('');
  let generation=0, controller;
  function capture() {
    const current=generation, session=captureAuthSession();
    return () => current===generation && session();
  }
  async function load() {
    controller?.abort(); controller=new AbortController(); generation++;
    const current=capture(), id=mediaId(), signal=controller.signal;
    loading.value=true; error.value=''; notice.value=''; document.value=null;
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
      projects.value=directory.value;
      selectedProject.value=directory.value[0]?.id ?? '';
    } else projectError.value='工作区列表读取失败，请重新加载。';
    loading.value=false;
  }
  async function adopt(chapter, source, quote) {
    if (saving.value || !document.value) return false;
    error.value=''; notice.value='';
    const text=quote.trim();
    // Only parsed originals are candidates. AI commentary is never evidence text.
    const originals=['ASR','SUBTITLE'].includes(source) ? [chapter.transcript] : source==='OCR' ? chapter.ocrTexts : [];
    if (!selectedProject.value || !text || text.length>12000 || !originals.some(s=>s?.includes(text))) {
      error.value='请选择已关联的工作区，并摘录不超过12000字的连续原文。'; return false;
    }
    const current=capture(), id=mediaId(), project=selectedProject.value;
    saving.value=true;
    try {
      // Server verifies owner, project membership, exact segment range and literal quote.
      const card=await research(`/${project}/evidence`, 'POST', {
        mediaId:id,startMs:chapter.startMs,endMs:chapter.endMs,source,quote:text,
        ...(source==='SUBTITLE'?{subtitleVersion:document.value.subtitles.version}:{})
      });
      if (!current()) return false;
      notice.value=`已保存为待核验证据 #${card.id}`;
      return true;
    } catch (e) { if (current()) error.value=e.message; return false; }
    finally { if (current()) saving.value=false; }
  }
  function dispose() { generation++; controller?.abort(); }
  return {document,playback,projects,selectedProject,loading,saving,error,playbackError,projectError,notice,load,adopt,dispose};
}
