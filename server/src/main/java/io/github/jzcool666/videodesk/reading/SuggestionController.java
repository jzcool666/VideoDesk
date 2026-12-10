// 阅读页的推荐问题从这里查询或申请生成。查询结果可直接恢复，生成请求再交给 SuggestionService。
package io.github.jzcool666.videodesk.reading;

import io.github.jzcool666.videodesk.common.Result;
import io.github.jzcool666.videodesk.identity.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/media/{id}/reading/suggestions")
public class SuggestionController {
    private final SuggestionService service;
    public SuggestionController(SuggestionService service){this.service=service;}
    @GetMapping public ResponseEntity<Result<SuggestionModels.View>> current(@PathVariable long id,@RequestParam String version,
            @RequestAttribute(AuthService.REQUEST_USER_ID) long user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.ok(service.current(user,id,version)));
    }
    @PostMapping public ResponseEntity<Result<SuggestionModels.View>> submit(@PathVariable long id,
            @Valid @RequestBody SuggestionModels.Submit input,@RequestAttribute(AuthService.REQUEST_USER_ID) long user) {
        var view=service.submit(user,id,input);
        return ResponseEntity.status("QUEUED".equals(view.status()) || "RUNNING".equals(view.status())?202:200)
                .cacheControl(CacheControl.noStore()).body(Result.ok(view));
    }
}
