import {useReadingGeneration} from './useReadingGeneration.js';
export function useReadingOutline(options){return useReadingGeneration({...options,kind:'outline'});}
