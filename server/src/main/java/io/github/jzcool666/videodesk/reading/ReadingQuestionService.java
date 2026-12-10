// 把“就这一段提问”落实为有来源的任务。submit 先核对资料版本及选区，然后把问题与当时的材料一起保存。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.ReadingQuestionModels.*;

import io.github.jzcool666.videodesk.ai.AiQuotaService;
import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.exception.BusinessException;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ReadingQuestionService {
    private final VideoReadingService reading;
    private final ReadingQuestionRepository repository;
    private final AiQuotaService quota;
    private final ReadingFrameImages images;
    public ReadingQuestionService(VideoReadingService reading,ReadingQuestionRepository repository,AiQuotaService quota,ReadingFrameImages images) {
        this.reading=reading;this.repository=repository;this.quota=quota;this.images=images;
    }
    public List<View> history(long user,long media,String version) {
        requireVersion(user,media,version);
        return repository.history(media,version);
    }
    public String frame(long user,long media,long id,String version) {
        requireVersion(user,media,version);
        var row=repository.findById(media,id);
        if(row==null || !row.sourceVersion().equals(version))throw new BusinessException(ErrorCode.NOT_FOUND,"问答不存在");
        var selection=repository.snapshot(row);
        if(!"FRAME".equals(selection.source()) || selection.frame()==null)throw new BusinessException(ErrorCode.NOT_FOUND,"问答没有关联画面");
        // History must show the same bytes used by the model, not a replaced object at the same path.
        try{return images.dataUrl(selection.frame());}
        catch(ReadingQuestionModel.Failure e){throw new BusinessException(ErrorCode.UNPROCESSABLE,e.getMessage());}
    }
    @Transactional
    public View submit(long user,long media,Submit input) {
        // Serialize ownership, idempotency and quota decisions for this media.
        if(!repository.lockMedia(user,media))throw new BusinessException(ErrorCode.NOT_FOUND,"视频不存在");
        var doc=requireVersion(user,media,input.sourceVersion());
        var chapter=VideoReadingService.selectionChapter(doc,input.chapterId());
        if(chapter==null || "SUBTITLE".equals(input.source())!=input.chapterId().startsWith("subtitle-"))
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT,"片段或字幕来源不存在");
        String quote=input.quote().trim(),question=input.question().trim();
        boolean visual="FRAME".equals(input.source());
        var originals=List.of("ASR","SUBTITLE").contains(input.source())?List.of(chapter.transcript()):"OCR".equals(input.source())?chapter.ocrTexts():List.<String>of();
        if(question.isBlank() || question.length()>500 || (visual
                ? !quote.isEmpty() || input.frameIndex()==null || chapter.frames().stream().noneMatch(f->f.index()==input.frameIndex())
                : input.frameIndex()!=null || quote.isBlank() || quote.length()>12000 || !originals.stream().anyMatch(text->text.contains(quote))))
            throw new BusinessException(ErrorCode.INVALID_ARGUMENT,visual?"请选择当前片段中的有效画面，并填写不超过500字的问题":"请选择不超过12000字的连续原文，并填写不超过500字的问题");
        // 客户端重发时可能沿用同一请求标识。读回当时的选区和问题后比对，才能区分网络重试和另一道新问题。
        var row=repository.find(media,input.requestId());
        var saved=row==null?null:repository.snapshot(row);
        var selection=new Snapshot(input.sourceVersion(),chapter.id(),chapter.startMs(),chapter.endMs(),input.source(),quote,question,saved==null?null:saved.frame());
        if(row!=null) {
            if(!saved.equals(selection) || (visual && (saved.frame()==null || saved.frame().index()!=input.frameIndex())))
                throw new BusinessException(ErrorCode.CONFLICT,"提交标识已用于其他问题，请重新提交");
            if(!"FAILED".equals(row.status()) || !input.retry())return repository.view(row);
            if(row.attempt()!=input.attempt() || row.attempt()>=3)
                throw new BusinessException(ErrorCode.CONFLICT,"回答状态已变化或已达到3次尝试上限，请刷新查看");
        } else if(input.retry())throw new BusinessException(ErrorCode.CONFLICT,"待重试的问题不存在，请重新加载");
        if(repository.active(media)>0)throw new BusinessException(ErrorCode.CONFLICT,"此视频已有问题正在回答，请等待完成");
        if(row==null && repository.count(media,input.sourceVersion())>=50)
            throw new BusinessException(ErrorCode.UNPROCESSABLE,"本解析版本已达到50条问答上限");
        // 画面问题在首次提交时记录实际图片摘要；以后重试或查看历史，都可以验证对应的是当时那一帧。
        if(visual && row==null) {
            var frame=images.freeze(input.frameIndex(),reading.frameSource(user,media,input.sourceVersion(),chapter.id(),input.frameIndex()));
            selection=new Snapshot(selection.sourceVersion(),selection.chapterId(),selection.startMs(),selection.endMs(),selection.source(),selection.quote(),selection.question(),frame);
        }
        quota.requireAiQuota(user);
        return repository.view(row==null?repository.insert(media,input.requestId(),selection):repository.retry(row));
    }
    private ReadingDocument requireVersion(long user,long media,String version) {
        var doc=reading.read(user,media);
        if(!doc.sourceVersion().equals(version))throw new BusinessException(ErrorCode.CONFLICT,"视频解析已更新，请重新加载阅读页");
        return doc;
    }
}
