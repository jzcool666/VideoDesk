// 阅读问答的 HTTP 入口。
// 查历史和提交问题走不同方法，选择文字或帧后的校验继续读 ReadingQuestionService。
package io.github.jzcool666.videodesk.reading;

import io.github.jzcool666.videodesk.common.Result;
import io.github.jzcool666.videodesk.identity.AuthService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/media/{id}/reading/questions")
public class ReadingQuestionController {
    private final ReadingQuestionService service;
    public ReadingQuestionController(ReadingQuestionService service){this.service=service;}
    @GetMapping("/{question}/frame") public ResponseEntity<Result<String>> frame(@PathVariable long id,
            @PathVariable long question,@RequestParam String version,@RequestAttribute(AuthService.REQUEST_USER_ID) long user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.ok(service.frame(user,id,question,version)));
    }
    @GetMapping public ResponseEntity<Result<List<ReadingQuestionModels.View>>> history(@PathVariable long id,
            @RequestParam String version,@RequestAttribute(AuthService.REQUEST_USER_ID) long user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.ok(service.history(user,id,version)));
    }
    @PostMapping public ResponseEntity<Result<ReadingQuestionModels.View>> submit(@PathVariable long id,
            @Valid @RequestBody ReadingQuestionModels.Submit input,@RequestAttribute(AuthService.REQUEST_USER_ID) long user) {
        var view=service.submit(user,id,input);
        return ResponseEntity.status(List.of("QUEUED","RUNNING").contains(view.status())?202:200)
                .cacheControl(CacheControl.noStore()).body(Result.ok(view));
    }
}
