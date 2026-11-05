export function mediaTitle(media) {
  return media?.displayName?.trim() || media?.filename || '未命名视频';
}
