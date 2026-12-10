// 把 SRT/VTT 文本按字幕块拆成时间和原话。time 将时分秒换成毫秒，与播放器定位、证据采纳共用同一坐标。
package io.github.jzcool666.videodesk.reading;

import io.github.jzcool666.videodesk.dto.TranscriptSegment;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Bounded plain-text SRT/WebVTT parser. Cue markup is text, never executable HTML. */
@Component
public class SubtitleParser {
    private static final Pattern RANGE=Pattern.compile("^((?:\\d{1,2}:)?\\d{2}:\\d{2}[.,]\\d{3})\\s+-->\\s+((?:\\d{1,2}:)?\\d{2}:\\d{2}[.,]\\d{3})(?:\\s+.*)?$");
    public List<TranscriptSegment> parse(String filename,String content) {
        if(filename==null || filename.length()>160 || !filename.toLowerCase(Locale.ROOT).matches(".+\\.(srt|vtt)")
                || content==null || content.isBlank() || content.length()>500000 || content.indexOf('\0')>=0 || content.indexOf('\ufffd')>=0)
            throw new IllegalArgumentException("请导入UTF-8编码、最多500000字的SRT或VTT字幕");
        String normalized=content.replace("\r\n","\n").replace('\r','\n').replaceFirst("^\\uFEFF","").strip();
        boolean vtt=filename.toLowerCase(Locale.ROOT).endsWith(".vtt");
        if(vtt){if(!normalized.startsWith("WEBVTT"))throw new IllegalArgumentException("VTT缺少WEBVTT文件头");normalized=normalized.replaceFirst("^WEBVTT[^\\n]*(?:\\n|$)","").strip();}
        List<TranscriptSegment> result=new ArrayList<>();long previous=-1;
        for(String block:normalized.split("\\n\\s*\\n")) {
            if(block.isBlank() || (vtt && (block.startsWith("NOTE") || block.startsWith("STYLE") || block.startsWith("REGION"))))continue;
            String[] lines=block.strip().split("\n",-1);int offset=lines[0].contains("-->")?0:1;
            if(lines.length<=offset+1)throw new IllegalArgumentException("字幕片段缺少时间或正文");
            var matcher=RANGE.matcher(lines[offset].strip());
            if(!matcher.matches())throw new IllegalArgumentException("字幕时间格式无效");
            long start=time(matcher.group(1)),end=time(matcher.group(2));
            String text=String.join("\n",Arrays.copyOfRange(lines,offset+1,lines.length)).strip();
            if(start<previous || end<=start || end>86_400_000 || text.isBlank() || text.length()>2000 || result.size()>=5000)
                throw new IllegalArgumentException("字幕需按时间排序、每段不超过2000字，最多5000段且不超过24小时");
            result.add(new TranscriptSegment(start,end,text));previous=start;
        }
        if(result.isEmpty())throw new IllegalArgumentException("字幕没有有效片段");
        return List.copyOf(result);
    }
    private long time(String input) {
        String[] p=input.replace(',','.').split(":");
        long hour=p.length==3?Long.parseLong(p[0]):0,minute=Long.parseLong(p[p.length-2]);
        double second=Double.parseDouble(p[p.length-1]);
        if(hour>23 || minute>59 || second>=60)throw new IllegalArgumentException("字幕时间超出范围");
        return hour*3600000+minute*60000+Math.round(second*1000);
    }
}
