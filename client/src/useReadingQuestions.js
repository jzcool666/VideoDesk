// 管理阅读问答的历史和进行中任务。保留同一次提问的请求标识，网络重试时可让后端识别重复提交。
import {ref} from 'vue';
import {apiRequest,captureAuthSession} from './api.js';

export function useReadingQuestions({mediaId,document,request=apiRequest,schedule=setTimeout,cancel=clearTimeout,
  uuid=()=>crypto.randomUUID()}) {
  const rows=ref([]),loading=ref(false),submitting=ref(false),error=ref(''),stale=ref(false);
  let generation=0,controller,timer,lastDraft;
  const active=()=>rows.value.some(row=>['QUEUED','RUNNING'].includes(row.status));
  function capture() {
    const current=generation,id=mediaId(),version=document()?.sourceVersion,session=captureAuthSession();
    return ()=>current===generation && id===mediaId() && version===document()?.sourceVersion && session();
  }
  function stop() {generation++;controller?.abort();cancel(timer);timer=null;}
  async function query() {
    const current=capture(),version=document()?.sourceVersion;
    if(!version)return;
    cancel(timer);timer=null;
    const response=await request(`/media/${mediaId()}/reading/questions?version=${encodeURIComponent(version)}`,{signal:controller?.signal});
    if(!current())return;
    if(!response.ok) {
      const message=await response.text();
      if(response.status===409)stale.value=true;
      throw new Error(message || '问答读取失败');
    }
    const next=await response.json();
    if(!current())return;
    if(next.some(row=>row.sourceVersion!==version))throw new Error('问答来源版本不一致，请重新加载');
    rows.value=next;
    if(active())timer=schedule(poll,2500);
  }
  async function poll() {
    const current=capture();
    try {await query();}catch(e){if(current() && e.name!=='AbortError')error.value=e.message;}
  }
  async function load() {
    stop();controller=new AbortController();rows.value=[];error.value='';stale.value=false;submitting.value=false;
    if(!document()?.chapters?.length && !document()?.subtitles?.cues?.length){loading.value=false;return;}
    if(lastDraft?.body.sourceVersion!==document().sourceVersion)lastDraft=null;
    const current=capture();loading.value=true;
    try {await query();}catch(e){if(current() && e.name!=='AbortError')error.value=e.message;}
    finally {if(current())loading.value=false;}
  }
  async function post(body) {
    if(submitting.value || loading.value || active() || stale.value)return false;
    generation++;controller?.abort();controller=new AbortController();cancel(timer);timer=null;
    const current=capture();submitting.value=true;error.value='';
    try {
      const response=await request(`/media/${mediaId()}/reading/questions`,{method:'POST',signal:controller?.signal,
        headers:{'Content-Type':'application/json'},body:JSON.stringify(body)});
      if(!current())return false;
      if(!response.ok)throw new Error((await response.text()) || '问题提交失败');
      const row=await response.json();
      if(!current())return false;
      if(row.sourceVersion!==document()?.sourceVersion)throw new Error('问答来源已变化，请重新加载');
      rows.value=[row,...rows.value.filter(old=>old.id!==row.id)];
      if(active())timer=schedule(poll,2500);
      return true;
    }catch(e){if(current() && e.name!=='AbortError')error.value=e.message;return false;}
    finally{if(current())submitting.value=false;}
  }
  function ask(selection,question) {
    if(!document() || !selection)return Promise.resolve(false);
    const body={sourceVersion:document().sourceVersion,chapterId:selection.chapterId,source:selection.source,
      quote:selection.quote.trim(),question:question.trim(),retry:false,attempt:0};
    if(selection.source==='FRAME')body.frameIndex=selection.frameIndex;
    const identity=JSON.stringify(body);
    // A failed HTTP response may still have created a task; resend the same ID until input changes.
    if(lastDraft?.identity!==identity)lastDraft={identity,body:{...body,requestId:uuid()}};
    return post(lastDraft.body);
  }
  function retry(row) {
    if(row.status!=='FAILED' || row.attempt>=3)return Promise.resolve(false);
    const {sourceVersion,chapterId,source,quote,question}=row.selection;
    return post({sourceVersion,chapterId,source,quote,question,requestId:row.requestId,retry:true,attempt:row.attempt,
      ...(source==='FRAME'?{frameIndex:row.selection.frame.index}:{})});
  }
  return {rows,loading,submitting,error,stale,active,load,ask,retry,dispose:stop};
}
