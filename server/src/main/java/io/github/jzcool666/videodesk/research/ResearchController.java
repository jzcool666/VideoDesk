// 研究项目 API 的入口。打开工作区时查资料和证据，采纳时发 POST，编辑和删除分别携带卡片版本。
package io.github.jzcool666.videodesk.research;

import static io.github.jzcool666.videodesk.research.ResearchModels.*;

import io.github.jzcool666.videodesk.common.Result;
import io.github.jzcool666.videodesk.dto.MediaSummary;
import io.github.jzcool666.videodesk.identity.AuthService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.*;

/** 研究工作区的 HTTP 入口。读「采纳证据」可以从 adopt 开始，再跟进 ResearchService.adopt 和 ResearchRepository.insert。 */
@RestController
@RequestMapping("/research/projects")
public class ResearchController {
  private final ResearchService service;

  public ResearchController(ResearchService service) {
    this.service = service;
  }

  @GetMapping
  public Result<List<Project>> projects(@RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @RequestParam(required = false) Long mediaId) {
    return Result.ok(mediaId == null ? service.projects(user) : service.projectsForMedia(user, mediaId));
  }

  @PostMapping
  public Result<Project> create(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @Valid @RequestBody CreateProject input) {
    return Result.ok(service.create(user, input));
  }

  @PatchMapping("/{project}")
  public Result<Project> update(@RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project, @Valid @RequestBody ProjectSettings input) {
    return Result.ok(service.updateSettings(user, project, input));
  }

  @PostMapping("/reading-adoptions")
  public Result<Evidence> adoptFromReader(@RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @Valid @RequestBody ReadingAdoption input) {
    return Result.ok(service.adoptFromReader(user, input));
  }

  @GetMapping("/{project}/evidence/{card}")
  public Result<Evidence> card(@RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project, @PathVariable long card) {
    return Result.ok(service.evidenceCard(user, project, card));
  }

  @GetMapping("/{project}/media")
  public Result<List<MediaSummary>> media(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user, @PathVariable long project) {
    return Result.ok(service.media(user, project));
  }

  @PostMapping("/{project}/media")
  public Result<Void> link(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @Valid @RequestBody LinkMedia input) {
    service.link(user, project, input.mediaId());
    return Result.ok();
  }

  @DeleteMapping("/{project}/media/{media}")
  public Result<Void> unlink(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @PathVariable long media) {
    service.unlink(user, project, media);
    return Result.ok();
  }

  @GetMapping("/{project}/evidence")
  public Result<List<Evidence>> evidence(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user, @PathVariable long project) {
    return Result.ok(service.evidence(user, project));
  }

  // 以在项目 7 采纳一段视频为例：project 来自路径中的 7，user 来自登录拦截器写入的请求属性，
  // input 来自请求体。@Valid 先检查字段格式，引文是否真的出现在这段视频里由 Service 核对。
  @PostMapping("/{project}/evidence")
  public Result<Evidence> adopt(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @Valid @RequestBody AdoptEvidence input) {
    return Result.ok(service.adopt(user, project, input));
  }

  @PostMapping("/{project}/evidence/{card}/edit")
  public Result<Evidence> edit(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @PathVariable long card,
      @Valid @RequestBody EditEvidence input) {
    return Result.ok(service.edit(user, project, card, input));
  }

  @DeleteMapping("/{project}/evidence/{card}")
  public Result<Void> delete(
      @RequestAttribute(AuthService.REQUEST_USER_ID) Long user,
      @PathVariable long project,
      @PathVariable long card,
      @RequestParam long version) {
    if (version < 0) throw new IllegalArgumentException("版本号不合法");
    service.delete(user, project, card, version);
    return Result.ok();
  }
}
