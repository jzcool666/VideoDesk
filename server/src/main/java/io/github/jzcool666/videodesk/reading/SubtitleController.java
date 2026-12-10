// 用户导入、读取或清除字幕的接口。
// 沿 SubtitleService 进入保存流程，格式问题再追到 SubtitleParser。
package io.github.jzcool666.videodesk.reading;

import io.github.jzcool666.videodesk.common.Result;
import io.github.jzcool666.videodesk.identity.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/media/{id}/reading/subtitles")
public class SubtitleController {
    private final SubtitleService service;
    public SubtitleController(SubtitleService service){this.service=service;}
    @GetMapping public ResponseEntity<Result<SubtitleService.Bundle>> current(@PathVariable long id,@RequestAttribute(AuthService.REQUEST_USER_ID) long user){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.ok(service.owned(user,id)));
    }
    @PostMapping public ResponseEntity<Result<SubtitleService.Bundle>> save(@PathVariable long id,@RequestAttribute(AuthService.REQUEST_USER_ID) long user,
                                                                         @Valid @RequestBody SubtitleService.Input input){
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.ok(service.save(user,id,input)));
    }
}
