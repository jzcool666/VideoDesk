// 原始时间按毫秒存储，显示时转换为易读时钟。处理 AI 正文时只转换带时间含义的文本，保留其他数字。
export function readingTime(milliseconds) {
  if (!Number.isSafeInteger(Number(milliseconds)) || Number(milliseconds)<0) return '';
  const seconds=Math.floor(Number(milliseconds)/1000), minutes=Math.floor(seconds/60);
  return minutes<60 ? `${minutes}:${String(seconds%60).padStart(2,'0')}`
    : `${Math.floor(minutes/60)}:${String(minutes%60).padStart(2,'0')}:${String(seconds%60).padStart(2,'0')}`;
}

// Presentation only, for AI prose. Never apply to quoted ASR/OCR or mutate saved results.
export function readableAnalysisTime(value) {
  const number=String.raw`(?:\d{1,3}(?:,\d{3}){1,4}|\d{1,15})`;
  const range=String.raw`${number}\s*[–—−~～至到-]\s*${number}`;
  const clock=value=>readingTime(value.replaceAll(',',''));
  let text=String(value ?? '').replace(new RegExp(String.raw`(?<![\w.,])(${range}(?:\s*[、,，;；]\s*${range})*)\s*(?:ms\b|毫秒)`,'gi'),
    (match,ranges)=>ranges.replace(new RegExp(String.raw`(${number})\s*[–—−~～至到-]\s*(${number})`,'g'),(_,a,b)=>`${clock(a)}–${clock(b)}`));
  return text.replace(new RegExp(String.raw`(?<![\w.,])(${number})\s*(?:ms\b|毫秒)`,'gi'),(_,value)=>clock(value));
}
