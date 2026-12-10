// 模拟后退和未保存编辑，验证取消离开时地址栏、当前项目和页面内容仍然一致。
import assert from 'node:assert/strict';
import test from 'node:test';
import {parseSiteRoute,useSiteNavigation} from './siteNavigation.js';

function browserAt(hash) {
  const listeners=new Map();
  const browser={location:{hash},history:{replaceState(_state,_title,value){browser.location.hash=value;}},
    addEventListener:(name,fn)=>listeners.set(name,fn),removeEventListener:name=>listeners.delete(name)};
  return {browser,change(next){browser.location.hash=next;listeners.get('hashchange')?.();},listeners};
}
test('home collections and independent workspace URLs resolve without a server rewrite',()=>{
  assert.equal(parseSiteRoute('#/').page,'home');
  assert.equal(parseSiteRoute('#/library').tab,'videos');
  assert.equal(parseSiteRoute('#/workspaces').tab,'workspaces');
  assert.deepEqual(parseSiteRoute('#/workspaces/19/reports'),{page:'workspace',projectId:19,section:'reports',tab:'workspaces'});
  assert.equal(parseSiteRoute('#/workspaces/0/evidence').page,'home');
  assert.equal(parseSiteRoute('#/workspaces/999999999999999999999/evidence').page,'home');
  assert.deepEqual(parseSiteRoute('#/videos/10/read'),{page:'reading',mediaId:10,projectId:null,section:'evidence',tab:'videos'});
  assert.equal(parseSiteRoute('#/videos/0/read').page,'home');
  assert.equal(parseSiteRoute('#/videos/999999999999999999999/read').page,'home');
});
test('canceling Back or a navigation link restores URL and leaves the editing project mounted',()=>{
  const {browser,change}=browserAt('#/workspaces/19/reports');
  const nav=useSiteNavigation({browser,canLeave:()=>false});
  change('#/workspaces');
  assert.equal(browser.location.hash,'#/workspaces/19/reports');
  assert.equal(nav.route.value.projectId,19);assert.equal(nav.route.value.section,'reports');
});
test('workspace section changes keep the same project and accepted Back changes the page',()=>{
  const {browser,change}=browserAt('#/workspaces/19/evidence');
  const visited=[];
  const nav=useSiteNavigation({browser,afterNavigate:route=>visited.push(route)});
  change('#/workspaces/19/reports');
  assert.equal(nav.route.value.projectId,19);assert.equal(nav.route.value.section,'reports');
  change('#/workspaces');assert.equal(nav.route.value.page,'home');
  change('#/workspaces/19/reports');assert.equal(nav.route.value.page,'workspace');
  assert.equal(visited.length,3);
});
test('reselecting the current collection can scroll to it and disposal removes navigation listeners',()=>{
  const {browser,listeners}=browserAt('#/workspaces');let calls=0;
  const nav=useSiteNavigation({browser,afterNavigate:()=>calls++});
  nav.navigate('#/workspaces');assert.equal(calls,1);
  nav.dispose();assert.equal(listeners.size,0);
});
