package io.github.jzcool666.videodesk.reading;

import io.github.jzcool666.videodesk.dto.AgentState;
import io.github.jzcool666.videodesk.dto.AnalysisResult;
import io.github.jzcool666.videodesk.dto.MediaSummary;
import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.parsing.AnalysisResultReader;
import io.github.jzcool666.videodesk.parsing.ParsedMediaReader;
import io.github.jzcool666.videodesk.service.MediaService;
import io.github.jzcool666.videodesk.utils.MinioUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.NoSuchElementException;
import org.springframework.stereotype.Service;

@Service
public class VideoReadingService {
    private static final int MAX_FRAMES_PER_CHAPTER = 3;
    private final MediaService media;
    private final ParsedMediaReader parsedMedia;
    private final AnalysisResultReader results;
    private final MinioUtils storage;
    private final ObjectMapper json;
    private final SubtitleService subtitles;

    public VideoReadingService(MediaService media, ParsedMediaReader parsedMedia,
            AnalysisResultReader results, MinioUtils storage, ObjectMapper json, SubtitleService subtitles) {
        this.media = media;
        this.parsedMedia = parsedMedia;
        this.results = results;
        this.storage = storage;
        this.json = json;
        this.subtitles=subtitles;
    }

    public ReadingDocument read(long user, long id) {
        var file = media.requireOwnedMedia(id, user);
        var parsed = parsedMedia.read(id);
        var context = parsed == null ? null : parsed.context("");
        var state = results.latestCompleted(id);
        AnalysisResult analysis = state == null ? null : state.result();
        List<ReadingDocument.Chapter> chapters = new ArrayList<>();
        if (context != null) {
            for (int i = 0; i < context.segments().size(); i++) {
                var s = context.segments().get(i);
                List<ReadingDocument.Frame> frames = new ArrayList<>();
                for (int f = 0; f < s.evidenceFrames().size() && frames.size() < MAX_FRAMES_PER_CHAPTER; f++) {
                    if (validFrame(s.evidenceFrames().get(f))) {
                        Long timestamp=timestamp(s,s.evidenceFrames().get(f));
                        frames.add(new ReadingDocument.Frame(f, timestamp==null?"所属片段画面 · 精确时间未记录":"原视频画面 · 可按真实时间回看",timestamp));
                    }
                }
                var commentary = analysis == null ? List.<AnalysisResult.Evidence>of()
                        : analysis.evidence().stream().filter(e -> e.timestampMs() >= s.startMs()
                                && e.timestampMs() < s.endMs()).toList();
                chapters.add(new ReadingDocument.Chapter(chapterId(i), "片段 " + String.format("%02d", i + 1),
                        s.startMs(), s.endMs(), s.transcript(), s.ocrTexts(), commentary, List.copyOf(frames),s.transcriptCues()));
            }
        }
        var captions=subtitles.current(id);
        String version=parsed == null ? digest("unparsed") : parsed.sourceVersion();
        if(!captions.cues().isEmpty())version=digest(version+"\nSUBTITLE:"+captions.version());
        return new ReadingDocument(MediaSummary.from(file), version, state == null ? "" : state.goal(),
                analysis, state != null && state.critique() != null && state.critique().passed(),
                analysis == null && file.getAiSummary() != null ? file.getAiSummary() : "", List.copyOf(chapters),captions);
    }

    public String frame(long user, long id, String sourceVersion, String chapter, int index) {
        return storage.readableSource(frameSource(user,id,sourceVersion,chapter,index).objectRef());
    }

    public record FrameSource(String objectRef,Long timestampMs) {}

    public FrameSource frameSource(long user, long id, String sourceVersion, String chapter, int index) {
        media.requireOwnedMedia(id, user); // Check before loading any private context or object.
        var parsed = parsedMedia.read(id);
        var context = parsed == null ? null : parsed.context("");
        if (context == null || !read(user,id).sourceVersion().equals(sourceVersion)) {
            throw new BusinessException(ErrorCode.CONFLICT, "视频解析已变化，请刷新阅读页");
        }
        for (int i = 0; i < context.segments().size(); i++) {
            if (!chapterId(i).equals(chapter)) continue;
            var refs = context.segments().get(i).evidenceFrames();
            // Only indexes advertised by this reading view may be resolved.
            int exposed = 0;
            for (int f = 0; f < refs.size() && exposed < MAX_FRAMES_PER_CHAPTER; f++) {
                if (!validFrame(refs.get(f))) continue;
                exposed++;
                if (f == index) {
                    if (!storage.managedFileExists(refs.get(f), "evidence-frames")) break;
                    return new FrameSource(refs.get(f),timestamp(context.segments().get(i),refs.get(f)));
                }
            }
            break;
        }
        throw new NoSuchElementException("画面暂不可用");
    }

    private Long timestamp(VideoContext.VideoSegment segment,String ref) {
        return segment.frameRefs().stream().filter(f->f.source().equals(ref) && f.timestampMs()!=null
                && f.timestampMs()>=segment.startMs() && f.timestampMs()<segment.endMs())
                .map(VideoContext.FrameRef::timestampMs).findFirst().orElse(null);
    }

    private boolean validFrame(String ref) {
        return storage.isManagedFile(ref, "evidence-frames")
                && ref.matches("(?i).+\\.(jpg|jpeg|png)$");
    }

    private String chapterId(int index) { return "segment-" + index; }

    public static ReadingDocument.Chapter selectionChapter(ReadingDocument document,String id) {
        if(id.startsWith("utterance-")) {
            try {
                String[] parts=id.split("-");var cue=document.chapters().get(Integer.parseInt(parts[1])).cues().get(Integer.parseInt(parts[2]));
                return new ReadingDocument.Chapter(id,"语音句段",cue.startMs(),cue.endMs(),cue.text(),List.of(),List.of(),List.of());
            }catch(RuntimeException ignored){return null;}
        }
        if(id.startsWith("subtitle-")) {
            try {
                int index=Integer.parseInt(id.substring(9));var cue=document.subtitles().cues().get(index);
                return new ReadingDocument.Chapter(id,"导入字幕",cue.startMs(),cue.endMs(),cue.text(),List.of(),List.of(),List.of());
            }catch(RuntimeException ignored){return null;}
        }
        return document.chapters().stream().filter(c->c.id().equals(id)).findFirst().orElse(null);
    }

    private String digest(String source) {
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8)));}
        catch(Exception e){throw new IllegalStateException("无法读取解析版本",e);}
    }
}
