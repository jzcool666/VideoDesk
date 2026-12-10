// 管理员查看或重跑失败任务的 HTTP 入口。先校验当前用户权限，再把失败记录 ID 交给业务服务。
package io.github.jzcool666.videodesk.controller;

import io.github.jzcool666.videodesk.analysis.FailedAnalysisTaskService;
import io.github.jzcool666.videodesk.common.Result;
import io.github.jzcool666.videodesk.dto.FailedTaskView;
import io.github.jzcool666.videodesk.identity.AuthService;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/failed-analysis")
public class AdminController {

    private final FailedAnalysisTaskService failedTaskService;
    private final AuthService authService;

    public AdminController(FailedAnalysisTaskService failedTaskService, AuthService authService) {
        this.failedTaskService = failedTaskService;
        this.authService = authService;
    }

    @GetMapping
    public Result<List<FailedTaskView>> latest(
            @RequestAttribute(AuthService.REQUEST_USER_ID) Long userId) {
        authService.requireAdmin(userId);
        return Result.ok(failedTaskService.latest().stream()
                .map(FailedTaskView::from)
                .toList());
    }

    @PostMapping("/{id}/replay")
    public ResponseEntity<Result<Void>> replay(
            @PathVariable Long id,
            @RequestAttribute(AuthService.REQUEST_USER_ID) Long userId) {
        authService.requireAdmin(userId);
        failedTaskService.replay(id);
        // 重新入队是异步受理，用 202 表达“已接单”而非“已完成”。
        return ResponseEntity.accepted().body(Result.ok());
    }
}
