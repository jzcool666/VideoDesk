// 扩展后台配置工具栏图标的点击行为；用户点击后，实际操作界面在 sidepanel.html 和 sidepanel.js。
chrome.sidePanel.setPanelBehavior({ openPanelOnActionClick: true }).catch(error => {
  console.error('VideoDesk: 无法启用点击图标打开侧边栏', error)
})
