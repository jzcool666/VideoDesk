// 先验证阅读文档的版本，再把各段的语音和画面文字冻结为一次目录任务的输入。重复提交会先命中已有记录。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.TopicOutlineModels.*;

import io.github.jzcool666.videodesk.ai.AiQuotaService;
import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.exception.BusinessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TopicOutlineService {
    private final VideoReadingService reading;
    private final TopicOutlineRepository repository;
    private final AiQuotaService quota;
    public TopicOutlineService(VideoReadingService reading,TopicOutlineRepository repository,AiQuotaService quota) {
        this.reading=reading;this.repository=repository;this.quota=quota;
    }
    public View current(long user,long media,String version) {
        requireVersion(user,media,version);
        return repository.view(repository.find(media,version),version);
    }
    @Transactional
    public View submit(long user,long media,Submit input) {
        // Serialize duplicate submits/retries for the same media before quota consumption.
        if(!repository.lockMedia(user,media)) throw new BusinessException(ErrorCode.NOT_FOUND,"视频不存在");
        var document=requireVersion(user,media,input.sourceVersion());
        var row=repository.find(media,input.sourceVersion());
        if(row!=null && (!"FAILED".equals(row.status()) || !input.retry())) return repository.view(row,input.sourceVersion());
        if(row!=null && (row.attempt()!=input.attempt() || row.attempt()>=3))
            throw new BusinessException(ErrorCode.CONFLICT,"目录状态已变化或已达到3次尝试上限，请刷新查看");
        if(repository.active(media)>0) throw new BusinessException(ErrorCode.CONFLICT,"此视频已有目录正在生成");
        var sources=document.chapters().stream().map(c->new Source(c.id(),c.startMs(),c.endMs(),c.transcript(),c.ocrTexts())).toList();
        int length=sources.stream().mapToInt(s->s.transcript().length()+s.ocrTexts().stream().mapToInt(String::length).sum()).sum();
        if(sources.isEmpty() || sources.size()>96 || length==0 || length>60000)
            throw new BusinessException(ErrorCode.UNPROCESSABLE,"目录生成支持1至96个片段、最多60000字的解析原文");
        quota.requireAiQuota(user);
        row=row==null?repository.insert(media,input.sourceVersion(),new Snapshot(sources)):repository.retry(row);
        return repository.view(row,input.sourceVersion());
    }
    private ReadingDocument requireVersion(long user,long media,String version) {
        var doc=reading.read(user,media);
        if(!doc.sourceVersion().equals(version)) throw new BusinessException(ErrorCode.CONFLICT,"视频解析已更新，请重新加载阅读页");
        return doc;
    }
}
