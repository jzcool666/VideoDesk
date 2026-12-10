// 图文阅读、历史分析和证据帧的 HTTP 入口。打开阅读器先跟 read，点击帧图片再跟 frame。
package io.github.jzcool666.videodesk.reading;

import io.github.jzcool666.videodesk.common.Result;
import io.github.jzcool666.videodesk.identity.AuthService;
import io.github.jzcool666.videodesk.parsing.AnalysisResultReader.HistoryEntry;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/media/{id}/reading")
public class VideoReadingController {
    private final VideoReadingService service;
    public VideoReadingController(VideoReadingService service) { this.service = service; }

    @GetMapping
    public ResponseEntity<Result<ReadingDocument>> read(@PathVariable long id,
            @RequestAttribute(AuthService.REQUEST_USER_ID) long user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.ok(service.read(user, id)));
    }

    @GetMapping("/history")
    public ResponseEntity<Result<List<HistoryEntry>>> history(@PathVariable long id,
            @RequestAttribute(AuthService.REQUEST_USER_ID) long user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.ok(service.history(user, id)));
    }

    @GetMapping("/history/{digest:[0-9a-f]{64}}")
    public ResponseEntity<Result<String>> historicalMarkdown(@PathVariable long id, @PathVariable String digest,
            @RequestAttribute(AuthService.REQUEST_USER_ID) long user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Result.ok(service.historicalMarkdown(user, id, digest)));
    }

    @GetMapping("/frames/{chapter}/{index}")
    public ResponseEntity<Result<String>> frame(@PathVariable long id, @PathVariable String chapter,
            @PathVariable int index, @RequestParam String version,
            @RequestAttribute(AuthService.REQUEST_USER_ID) long user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Result.ok(service.frame(user, id, version, chapter, index)));
    }
}
