// 健康检查给前端和启动脚本一个轻量入口，用来判断后端 HTTP 服务能否响应。
package io.github.jzcool666.videodesk.controller;

import io.github.jzcool666.videodesk.common.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {

    @GetMapping("/health")
    public Result<String> health() {
        return Result.ok("UP");
    }
}
