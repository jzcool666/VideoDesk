// 主题目录由这里查询或提交生成；同一视频重新解析后要携带新的来源版本，以便服务端选择正确目录。
package io.github.jzcool666.videodesk.reading;

import io.github.jzcool666.videodesk.common.Result;
import io.github.jzcool666.videodesk.identity.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/media/{id}/reading/outline")
public class TopicOutlineController {
    private final TopicOutlineService service;
    public TopicOutlineController(TopicOutlineService service){this.service=service;}
    @GetMapping public ResponseEntity<Result<TopicOutlineModels.View>> current(@PathVariable long id,@RequestParam String version,
            @RequestAttribute(AuthService.REQUEST_USER_ID) long user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.ok(service.current(user,id,version)));
    }
    @PostMapping public ResponseEntity<Result<TopicOutlineModels.View>> submit(@PathVariable long id,
            @Valid @RequestBody TopicOutlineModels.Submit input,@RequestAttribute(AuthService.REQUEST_USER_ID) long user) {
        var view=service.submit(user,id,input);
        return ResponseEntity.status("QUEUED".equals(view.status()) || "RUNNING".equals(view.status())?202:200)
                .cacheControl(CacheControl.noStore()).body(Result.ok(view));
    }
}
