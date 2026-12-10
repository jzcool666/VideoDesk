// 浏览器端到端测试的运行配置。
// 先看 baseURL 和 webServer，再打开 e2e/workbench.spec.js 对照浏览器会访问哪个站点。
import {defineConfig} from '@playwright/test';

export default defineConfig({
  testDir:'./e2e', fullyParallel:false, workers:1, retries:0,
  use:{baseURL:'http://127.0.0.1:4179',viewport:{width:1440,height:1000},
       launchOptions:process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE ? {executablePath:process.env.PLAYWRIGHT_CHROMIUM_EXECUTABLE}:{}},
  webServer:{command:'npm run dev -- --host 127.0.0.1 --port 4179 --strictPort',
             url:'http://127.0.0.1:4179',reuseExistingServer:false},
});
