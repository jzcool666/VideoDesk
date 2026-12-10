// 从 URL 的井号部分解析当前页面。切换页面前会处理未保存编辑，浏览器后退也需要与界面状态同步。
import {ref} from 'vue';

export function parseSiteRoute(hash = '') {
  const path = hash.replace(/^#/, '') || '/';
  const projectReading = /^\/workspaces\/([1-9]\d*)\/videos\/([1-9]\d*)\/read$/.exec(path);
  if (projectReading && projectReading.slice(1).every(value => Number.isSafeInteger(Number(value)))) {
    return {page:'reading', mediaId:Number(projectReading[2]), projectId:Number(projectReading[1]), section:'sources', tab:'workspaces'};
  }
  const reading = /^\/videos\/([1-9]\d*)\/read$/.exec(path);
  if (reading && Number.isSafeInteger(Number(reading[1])))
    return {page:'reading', mediaId:Number(reading[1]), projectId:null, section:'evidence', tab:'videos'};
  const match = /^\/workspaces\/([1-9]\d*)\/(sources|evidence|reports)$/.exec(path);
  if (match && Number.isSafeInteger(Number(match[1])))
    return {page:'workspace', projectId:Number(match[1]), section:match[2], tab:'workspaces'};
  return {page:'home', projectId:null, section:'evidence', tab:path === '/workspaces' ? 'workspaces' : 'videos'};
}

export function useSiteNavigation({browser = window, canLeave = () => true, afterNavigate = () => {}} = {}) {
  const route = ref(parseSiteRoute(browser.location.hash));
  let acceptedHash = browser.location.hash || '#/';
  function receive() {
    const next = parseSiteRoute(browser.location.hash);
    if (!canLeave(route.value, next)) {
      browser.history.replaceState(null, '', acceptedHash);
      return;
    }
    acceptedHash = browser.location.hash || '#/';
    route.value = next;
    afterNavigate(next, acceptedHash);
  }
  function navigate(hash) {
    if (browser.location.hash === hash) {afterNavigate(route.value, hash);return;}
    // The same guard handles links and browser Back/Forward.
    browser.location.hash = hash;
  }
  browser.addEventListener('hashchange', receive);
  function dispose() {browser.removeEventListener('hashchange', receive);}
  return {route,navigate,dispose};
}
