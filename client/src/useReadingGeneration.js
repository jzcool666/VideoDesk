// 目录或推荐任务共用的生成状态管理。
// 加载已有状态、显式提交生成、轮询到终态对应 query、generate 和 poll。
import {ref} from 'vue';
import {apiRequest,captureAuthSession} from './api.js';

export function useReadingGeneration({mediaId,document,kind='outline',request=apiRequest,schedule=setTimeout,cancel=clearTimeout}) {
  const view=ref(null),error=ref(''),loading=ref(false),submitting=ref(false);
  let generation=0,timer,controller;
  const active=value=>value && ['QUEUED','RUNNING'].includes(value.status);
  function stop() {generation++;cancel(timer);controller?.abort();}
  function capture() {
    const run=generation,version=document()?.sourceVersion,id=mediaId(),session=captureAuthSession();
    return ()=>run===generation && session() && id===mediaId() && version===document()?.sourceVersion;
  }
  async function query(method='GET') {
    if (!document()?.sourceVersion) return;
    const current=capture(),version=document().sourceVersion;
    controller=new AbortController();
    const path=`/media/${mediaId()}/reading/${kind}`;
    const response=await request(method==='GET'?`${path}?version=${version}`:path,{
      method,signal:controller.signal,...(method==='POST'?{headers:{'Content-Type':'application/json'},
        body:JSON.stringify({sourceVersion:version,retry:view.value?.status==='FAILED',attempt:view.value?.attempt ?? 0})}:{})
    });
    if(!current())return;
    if(!response.ok)throw new Error((await response.text()) || '目录读取失败');
    const next=await response.json();
    if(!current())return;
    view.value=next;
    if(active(next)) timer=schedule(()=>poll(),2500);
  }
  async function poll() {
    const current=capture();
    try {await query();}
    catch(e) {if(current() && e.name!=='AbortError')error.value=e.message;}
  }
  async function load() {
    stop();view.value=null;error.value='';submitting.value=false;loading.value=false;
    if(!document()?.chapters?.length && !document()?.subtitles?.cues?.length)return;
    const current=capture();loading.value=true;
    try {await query();} catch(e){if(current() && e.name!=='AbortError')error.value=e.message;}
    finally{if(current())loading.value=false;}
  }
  async function generate() {
    if(submitting.value || loading.value || active(view.value))return;
    cancel(timer);const current=capture();submitting.value=true;error.value='';
    try{await query('POST');}catch(e){if(current() && e.name!=='AbortError')error.value=e.message;}
    finally{if(current())submitting.value=false;}
  }
  return {view,error,loading,submitting,load,generate,dispose:stop};
}
