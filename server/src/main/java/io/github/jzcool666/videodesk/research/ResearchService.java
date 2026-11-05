package io.github.jzcool666.videodesk.research;

import static io.github.jzcool666.videodesk.research.ResearchModels.*;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.dto.MediaSummary;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.parsing.ParsedMediaReader;
import io.github.jzcool666.videodesk.service.MediaService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ResearchService {
  private final ResearchRepository repository;
  private final MediaService media;
  private final ParsedMediaReader parsedMedia;
  private final io.github.jzcool666.videodesk.reading.SubtitleService subtitles;

  public ResearchService(
      ResearchRepository repository, MediaService media, ParsedMediaReader parsedMedia, io.github.jzcool666.videodesk.reading.SubtitleService subtitles) {
    this.repository = repository;
    this.media = media;
    this.parsedMedia = parsedMedia;
    this.subtitles=subtitles;
  }

  public List<Project> projects(long user) {
    return repository.projects(user);
  }

  public List<Project> projectsForMedia(long user, long mediaId) {
    media.requireOwnedMedia(mediaId, user);
    return repository.projectsForMedia(user, mediaId);
  }

  public Project create(long user, CreateProject input) {
    return repository.create(user, input);
  }

  public Project requireProject(long user, long project) {
    Project result = repository.ownedProject(project, user);
    if (result == null) throw new BusinessException(ErrorCode.NOT_FOUND, "研究项目不存在");
    return result;
  }

  public List<MediaSummary> media(long user, long project) {
    requireProject(user, project);
    return repository.media(project);
  }

  @Transactional
  public void link(long user, long project, long mediaId) {
    requireProject(user, project);
    media.requireOwnedMedia(mediaId, user);
    try {
      repository.link(project, mediaId);
    } catch (DuplicateKeyException ignored) {
      /* Linking an existing relation is idempotent. */
    } catch (DataIntegrityViolationException conflict) {
      throw new BusinessException(ErrorCode.CONFLICT, "视频已变化，请刷新后重新关联");
    }
  }

  @Transactional
  public void unlink(long user, long project, long mediaId) {
    requireProject(user, project);
    try {
      repository.unlink(project, mediaId);
    } catch (DataIntegrityViolationException conflict) {
      throw new BusinessException(ErrorCode.CONFLICT, "视频仍有证据卡引用，请先处理证据卡");
    }
  }

  public List<Evidence> evidence(long user, long project) {
    requireProject(user, project);
    return repository.evidence(project);
  }

  @Transactional
  public Evidence adopt(long user, long project, AdoptEvidence input) {
    requireProject(user, project);
    media.requireOwnedMedia(input.mediaId(), user);
    if (!repository.linked(project, input.mediaId()))
      throw new BusinessException(ErrorCode.CONFLICT, "请先将视频关联到项目");
    var parsed = parsedMedia.read(input.mediaId());
    var context = parsed == null ? null : parsed.context("");
    if (context == null && !"SUBTITLE".equals(input.source())) throw new BusinessException(ErrorCode.UNPROCESSABLE, "请先完成视频分析或转写");
    String quote = input.quote().trim();
    boolean matches =
        "SUBTITLE".equals(input.source())?subtitles.matches(user,input.mediaId(),input.subtitleVersion(),input.startMs(),input.endMs(),quote):
        ("ASR".equals(input.source()) && context.segments().stream().flatMap(s->s.transcriptCues().stream())
                .anyMatch(c->c.startMs()==input.startMs() && c.endMs()==input.endMs() && c.text().contains(quote))) || context.segments().stream()
            .filter(s -> s.startMs() == input.startMs() && s.endMs() == input.endMs())
            .anyMatch(
                s ->
                    switch (input.source()) {
                      case "ASR" -> s.transcript().contains(quote);
                      case "OCR" -> s.ocrTexts().stream().anyMatch(text -> text.contains(quote));
                      default -> false;
                    });
    if (quote.isBlank() || !matches)
      throw new BusinessException(ErrorCode.INVALID_ARGUMENT, "引文或时间区间与原始解析不一致，请重新检索");
    String hash = hash(quote);
    try {
      var saved=repository.insert(project, input, hash);
      if(saved.endMs()!=input.endMs())throw new BusinessException(ErrorCode.CONFLICT,"已有同起点的原文证据使用不同结束时间，请先核对已有证据卡");
      return saved;
    } catch (DataIntegrityViolationException conflict) {
      throw new BusinessException(ErrorCode.CONFLICT, "项目资料已变化，请刷新后重试");
    }
  }

  @Transactional
  public Evidence edit(long user, long project, long cardId, EditEvidence input) {
    requireProject(user, project);
    requireCard(project, cardId);
    if (!repository.edit(project, cardId, input))
      throw new BusinessException(ErrorCode.CONFLICT, "证据卡已被其他页面修改，请刷新后再编辑");
    return requireCard(project, cardId);
  }

  public void delete(long user, long project, long cardId, long version) {
    requireProject(user, project);
    requireCard(project, cardId);
    if (!repository.delete(project, cardId, version))
      throw new BusinessException(ErrorCode.CONFLICT, "证据卡版本已变化，请刷新后重试");
  }

  private Evidence requireCard(long project, long id) {
    Evidence result = repository.card(project, id);
    if (result == null) throw new BusinessException(ErrorCode.NOT_FOUND, "证据卡不存在");
    return result;
  }

  private String hash(String text) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
