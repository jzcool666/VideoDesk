package com.example.server.reading;

import com.example.server.common.Result;
import com.example.server.service.AuthService;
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

    @GetMapping("/frames/{chapter}/{index}")
    public ResponseEntity<Result<String>> frame(@PathVariable long id, @PathVariable String chapter,
            @PathVariable int index, @RequestParam String version,
            @RequestAttribute(AuthService.REQUEST_USER_ID) long user) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Result.ok(service.frame(user, id, version, chapter, index)));
    }
}
