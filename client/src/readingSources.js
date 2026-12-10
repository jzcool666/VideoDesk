// 根据目录片段、语句或字幕的编号找回原始材料和区间，是阅读页把点击动作转换为提问或采纳输入的地方。
export function readingSource(document,id) {
  if(!document)return null;
  if(/^subtitle-\d+$/.test(id)) {
    const cue=document.subtitles?.cues?.[Number(id.slice(9))];
    return cue?{id,title:'导入字幕',...cue,transcript:cue.text,ocrTexts:[],frames:[]}:null;
  }
  if(/^utterance-\d+-\d+$/.test(id)) {
    const [,chapter,index]=id.split('-'),cue=document.chapters?.[Number(chapter)]?.cues?.[Number(index)];
    return cue?{id,title:'语音句段',...cue,transcript:cue.text,ocrTexts:[],frames:[]}:null;
  }
  return document.chapters?.find(c=>c.id===id)??null;
}
