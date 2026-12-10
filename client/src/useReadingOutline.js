// 把主题目录的接口路径传给通用生成流程。
// 查轮询、重试和切换版本的处理时继续到 useReadingGeneration。
import {useReadingGeneration} from './useReadingGeneration.js';
export function useReadingOutline(options){return useReadingGeneration({...options,kind:'outline'});}
