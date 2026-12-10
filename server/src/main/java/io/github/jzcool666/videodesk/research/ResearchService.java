// 项目里的材料先关联再采纳。用户在阅读器或检索页都能创建证据，两个入口最终共用 adopt 的原文核对逻辑。
package io.github.jzcool666.videodesk.research;

import static io.github.jzcool666.videodesk.research.ResearchModels.*;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.dto.MediaSummary;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.media.MediaService;
import io.github.jzcool666.videodesk.parsing.ParsedMediaReader;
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

  @Transactional
  public Project updateSettings(long user, long id, ProjectSettings input) {
    requireProject(user, id);
    if (!repository.updateSettings(user, id, input))
      throw new BusinessException(ErrorCode.CONFLICT, "项目设置已更新，请刷新后重新编辑");
    return requireProject(user, id);
  }

  // 阅读页允许边建项目边采纳。外层事务覆盖选择或新建项目、关联视频和写入证据；采纳失败时可以一起回滚。
  @Transactional
  public Evidence adoptFromReader(long user, ReadingAdoption input) {
    // 两个布尔值相等代表“两项都填”或“两项都没填”。阅读页必须在已有项目和新建项目之间选一个。
    if ((input.projectId() == null) == (input.newProject() == null))
      throw new IllegalArgumentException("请选择一个项目或新建项目");
    Project project;
    if (input.newProject() != null) {
      if (input.creationKey() == null) throw new IllegalArgumentException("缺少新建项目请求标识");
      project = repository.createForReading(user, input.newProject(), input.creationKey());
    } else {
      project = requireProject(user, input.projectId());
    }
    link(user, project.id(), input.evidence().mediaId());
    return adopt(user, project.id(), input.evidence());
  }

  public Evidence evidenceCard(long user, long project, long card) {
    requireProject(user, project);
    return requireCard(project, card);
  }

  // 项目 ID 来自浏览器，先用 (project, user) 查归属。后面的列表查询才能只按 project 取数据。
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

  // 工作区的检索命中只是候选片段。采纳会把可回看的时间区间和核对过的引文一起保存为项目证据。
  @Transactional
  public Evidence adopt(long user, long project, AdoptEvidence input) {
    requireProject(user, project);
    media.requireOwnedMedia(input.mediaId(), user);
    if (!repository.linked(project, input.mediaId()))
      throw new BusinessException(ErrorCode.CONFLICT, "请先将视频关联到项目");
    // 走到这里已经确认三件事：项目属于当前用户、视频属于当前用户、该项目已关联这个视频。
    var parsed = parsedMedia.read(input.mediaId());
    var context = parsed == null ? null : parsed.context("");
    if (context == null && !"SUBTITLE".equals(input.source())) throw new BusinessException(ErrorCode.UNPROCESSABLE, "请先完成视频分析或转写");
    String quote = input.quote().trim();
    // SUBTITLE 按提交的字幕版本核对；ASR 先找带时间戳的语句，也接受整段转写；OCR 在该段识别出的画面文字里找。
    // 起止毫秒都要对上，但引文可以是原文的一部分，这样保存的片段才能供用户跳回视频核验。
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
    // 引文摘要参与数据库唯一键。结束时间另行比对：同一引文、同一起点却有不同终点时，让用户核对已有卡。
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
    // 两个页面都拿到版本 3 时，先保存的页面把版本推进到 4。后一次更新匹配不到版本 3，向前端返回 409。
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
