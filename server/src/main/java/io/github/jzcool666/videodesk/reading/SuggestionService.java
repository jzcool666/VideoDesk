// 从当前阅读文档收集语音、画面文字和导入字幕，组成推荐问题的材料。相同版本重复提交时先查已有任务。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.SuggestionModels.*;

import io.github.jzcool666.videodesk.ai.AiQuotaService;
import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.exception.BusinessException;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SuggestionService {
    private final VideoReadingService reading;private final SuggestionRepository repository;private final AiQuotaService quota;
    public SuggestionService(VideoReadingService reading,SuggestionRepository repository,AiQuotaService quota){this.reading=reading;this.repository=repository;this.quota=quota;}
    private ReadingDocument requireVersion(long user,long media,String version){var doc=reading.read(user,media);if(!doc.sourceVersion().equals(version))throw new BusinessException(ErrorCode.CONFLICT,"视频解析或字幕已更新，请重新加载");return doc;}
    public View current(long user,long media,String version){requireVersion(user,media,version);return repository.view(repository.find(media,version),version);}
    @Transactional public View submit(long user,long media,Submit input) {
        if(!repository.lockMedia(user,media))throw new BusinessException(ErrorCode.NOT_FOUND,"视频不存在");
        var doc=requireVersion(user,media,input.sourceVersion());var row=repository.find(media,input.sourceVersion());
        if(row!=null && (!"FAILED".equals(row.status()) || !input.retry()))return repository.view(row,input.sourceVersion());
        if(row==null && input.retry())throw new BusinessException(ErrorCode.CONFLICT,"推荐任务不存在");
        if(row!=null && (row.attempt()!=input.attempt() || row.attempt()>=3))throw new BusinessException(ErrorCode.CONFLICT,"状态已变化或已达到3次尝试上限");
        if(repository.active(media)>0)throw new BusinessException(ErrorCode.CONFLICT,"推荐问题正在生成");
        // 同一章节可以同时有语音和屏幕文字，所以每一条来源既要带章节标识，也要带 ASR 或 OCR 类型。
        List<Source> sources=new ArrayList<>();
        for(var chapter:doc.chapters()) {
            if(!chapter.transcript().isBlank())sources.add(new Source(chapter.id(),"ASR",chapter.transcript()));
            for(String text:chapter.ocrTexts())if(!text.isBlank())sources.add(new Source(chapter.id(),"OCR",text));
        }
        for(int i=0;i<doc.subtitles().cues().size();i++)sources.add(new Source("subtitle-"+i,"SUBTITLE",doc.subtitles().cues().get(i).text()));
        if(sources.isEmpty() || sources.size()>256 || sources.stream().mapToInt(s->s.quote().length()).sum()>60000)
            throw new BusinessException(ErrorCode.UNPROCESSABLE,"推荐支持最多256个来源、60000字原文");
        quota.requireAiQuota(user);
        return repository.view(row==null?repository.insert(media,input.sourceVersion(),new Snapshot(sources)):repository.retry(row),input.sourceVersion());
    }
}
