// 管理一条视频当前的字幕和版本。采纳时 matches 用字幕版本、起止时间与引文核对用户看到的那一条。
package io.github.jzcool666.videodesk.reading;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.dto.TranscriptSegment;
import io.github.jzcool666.videodesk.exception.BusinessException;
import io.github.jzcool666.videodesk.media.MediaService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SubtitleService {
    public record Bundle(long revision,String filename,String hash,List<TranscriptSegment> cues) {
        @com.fasterxml.jackson.annotation.JsonProperty("version") public String version(){return revision+":"+hash;}
        public static Bundle empty(){return new Bundle(0,"","",List.of());}
    }
    public record Input(@NotNull @Size(max=160) String filename,@NotNull @Size(max=500000) String content,
                        @NotNull @PositiveOrZero Long baseRevision) {}
    private final JdbcTemplate db;private final ObjectMapper json;private final MediaService media;private final SubtitleParser parser;
    public SubtitleService(JdbcTemplate db,ObjectMapper json,MediaService media,SubtitleParser parser){this.db=db;this.json=json;this.media=media;this.parser=parser;}
    public Bundle current(long mediaId) {
        return current(mediaId,false);
    }
    private Bundle current(long mediaId,boolean lock) {
        var rows=db.query("SELECT revision,filename,content_hash,cues_json FROM reading_subtitles WHERE media_id=? ORDER BY revision DESC LIMIT 1"+(lock?" FOR UPDATE":""),
                (r,n)->new Bundle(r.getLong(1),r.getString(2),r.getString(3),decode(r.getString(4))),mediaId);
        return rows.isEmpty()?Bundle.empty():rows.getFirst();
    }
    public Bundle owned(long user,long id){media.requireOwnedMedia(id,user);return current(id);}
    @Transactional public Bundle save(long user,long id,Input input) {
        if(db.queryForList("SELECT id FROM media_files WHERE id=? AND user_id=? FOR UPDATE",Long.class,id,user).isEmpty())
            throw new BusinessException(ErrorCode.NOT_FOUND,"视频不存在");
        var current=current(id,true);List<TranscriptSegment> cues;
        try{cues=input.content().isEmpty() && input.filename().isEmpty()?List.of():parser.parse(input.filename(),input.content());}
        catch(IllegalArgumentException e){throw new BusinessException(ErrorCode.INVALID_ARGUMENT,e.getMessage());}
        String encoded=encode(cues),hash=hash(encoded);
        if(current.revision()>0 && current.hash().equals(hash))return current;
        if(current.revision()!=input.baseRevision())throw new BusinessException(ErrorCode.CONFLICT,"字幕已被其他页面修改，请重新加载后操作");
        if(current.revision()>=20)throw new BusinessException(ErrorCode.UNPROCESSABLE,"此视频已达到20个字幕版本上限");
        db.update("INSERT INTO reading_subtitles(media_id,revision,filename,content_hash,cues_json) VALUES(?,?,?,?,?)",
                id,current.revision()+1,cues.isEmpty()?"":input.filename(),hash,encoded);
        return new Bundle(current.revision()+1,cues.isEmpty()?"":input.filename(),hash,cues);
    }
    @Transactional public boolean matches(long user,long mediaId,String version,long start,long end,String quote) {
        if(db.queryForList("SELECT id FROM media_files WHERE id=? AND user_id=? FOR UPDATE",Long.class,mediaId,user).isEmpty())return false;
        // A locking read sees the current head even when the surrounding evidence transaction already read other tables.
        var bundle=current(mediaId,true);
        return bundle.version().equals(version) && bundle.cues().stream().anyMatch(c->c.startMs()==start && c.endMs()==end && c.text().contains(quote));
    }
    private List<TranscriptSegment> decode(String text){try{return List.of(json.readValue(text,TranscriptSegment[].class));}catch(Exception e){throw new IllegalStateException("字幕读取失败",e);}}
    private String encode(Object value){try{return json.writeValueAsString(value);}catch(Exception e){throw new IllegalStateException("字幕保存失败",e);}}
    private String hash(String text){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
}
