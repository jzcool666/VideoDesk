// 给列表和播放器统一选择视频标题。查看返回表达式可见用户设置的显示名、原文件名和兜底文案的优先顺序。
export function mediaTitle(media) {
  return media?.displayName?.trim() || media?.filename || '未命名视频';
}
