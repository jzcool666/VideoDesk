// 保存目录任务及其快照。前端按视频和版本读取状态，后台按任务状态领取工作，这两条查询服务不同的入口。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.TopicOutlineModels.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class TopicOutlineRepository {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    public TopicOutlineRepository(JdbcTemplate db,ObjectMapper json) {this.db=db;this.json=json;}
    private static final RowMapper<Row> ROW=(r,n)->new Row(r.getLong("id"),r.getLong("media_id"),
            r.getString("source_version"),r.getString("status"),r.getInt("attempt_count"),
            r.getString("snapshot_json"),r.getString("result_json"),r.getString("error_message"),r.getString("lease_token"));
    public boolean lockMedia(long user,long media) {
        return !db.queryForList("SELECT id FROM media_files WHERE id=? AND user_id=? FOR UPDATE",Long.class,media,user).isEmpty();
    }
    public Row find(long media,String version) {
        return db.query("SELECT * FROM reading_topic_outlines WHERE media_id=? AND source_version=?",ROW,media,version)
                .stream().findFirst().orElse(null);
    }
    public int active(long media) {
        return db.queryForObject("SELECT COUNT(*) FROM reading_topic_outlines WHERE media_id=? AND status IN ('QUEUED','RUNNING')",Integer.class,media);
    }
    public Row insert(long media,String version,Snapshot snapshot) {
        db.update("INSERT INTO reading_topic_outlines(media_id,source_version,snapshot_json) VALUES(?,?,?)",media,version,write(snapshot));
        return find(media,version);
    }
    public Row retry(Row row) {
        db.update("UPDATE reading_topic_outlines SET status='QUEUED',attempt_count=attempt_count+1,error_message=NULL,lease_token=NULL,lease_until=NULL"
                +" WHERE id=? AND status='FAILED' AND attempt_count=? AND attempt_count<3",row.id(),row.attempt());
        return find(row.mediaId(),row.sourceVersion());
    }
    public Row claim() {
        db.update("UPDATE reading_topic_outlines SET status='FAILED',error_message='目录生成中断，请手动重试',lease_token=NULL,lease_until=NULL"
                +" WHERE status='RUNNING' AND lease_until<CURRENT_TIMESTAMP(3)");
        var candidates=db.query("SELECT * FROM reading_topic_outlines WHERE status='QUEUED' ORDER BY id LIMIT 1",ROW);
        if(candidates.isEmpty())return null;
        var row=candidates.getFirst();String token=UUID.randomUUID().toString();
        if(db.update("UPDATE reading_topic_outlines SET status='RUNNING',lease_token=?,lease_until=DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL 120 SECOND)"
                +" WHERE id=? AND status='QUEUED'",token,row.id())!=1)return null;
        return new Row(row.id(),row.mediaId(),row.sourceVersion(),"RUNNING",row.attempt(),row.snapshot(),null,null,token);
    }
    public void complete(Row row,List<Node> nodes,Generated result) {
        db.update("UPDATE reading_topic_outlines SET status='COMPLETED',result_json=?,model_name=?,input_tokens=?,output_tokens=?,"
                +"error_message=NULL,lease_token=NULL,lease_until=NULL WHERE id=? AND status='RUNNING' AND lease_token=? AND lease_until>=CURRENT_TIMESTAMP(3)",
                write(nodes),result.model(),result.inputTokens(),result.outputTokens(),row.id(),row.leaseToken());
    }
    public void fail(Row row,String message) {
        db.update("UPDATE reading_topic_outlines SET status='FAILED',error_message=?,lease_token=NULL,lease_until=NULL"
                +" WHERE id=? AND status='RUNNING' AND lease_token=?",message,row.id(),row.leaseToken());
    }
    public Snapshot snapshot(Row row) {return read(row.snapshot(),Snapshot.class);}
    public View view(Row row,String version) {
        return row==null?View.empty(version):new View(row.id(),version,row.status(),row.attempt(),row.error(),
                row.result()==null?List.of():List.of(read(row.result(),Node[].class)));
    }
    private String write(Object value) {
        try{return json.writeValueAsString(value);}catch(Exception e){throw new IllegalStateException("目录保存失败",e);}
    }
    private <T>T read(String value,Class<T> type) {
        try{return json.readValue(value,type);}catch(Exception e){throw new IllegalStateException("目录读取失败",e);}
    }
}
