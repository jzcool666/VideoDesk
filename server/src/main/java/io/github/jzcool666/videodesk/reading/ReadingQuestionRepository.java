// 保存阅读问答任务、快照和回答。claim 供后台领取一项任务；history 让阅读页在重新打开后恢复已提交的问题。
package io.github.jzcool666.videodesk.reading;

import static io.github.jzcool666.videodesk.reading.ReadingQuestionModels.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class ReadingQuestionRepository {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    public ReadingQuestionRepository(JdbcTemplate db,ObjectMapper json){this.db=db;this.json=json;}
    private static final RowMapper<Row> ROW=(r,n)->new Row(r.getLong("id"),r.getLong("media_id"),
            r.getString("request_id"),r.getString("source_version"),r.getString("status"),r.getInt("attempt_count"),
            r.getString("snapshot_json"),r.getString("result_json"),r.getString("error_message"),r.getString("lease_token"));
    public boolean lockMedia(long user,long media) {
        return !db.queryForList("SELECT id FROM media_files WHERE id=? AND user_id=? FOR UPDATE",Long.class,media,user).isEmpty();
    }
    public Row find(long media,String request) {
        return db.query("SELECT * FROM reading_questions WHERE media_id=? AND request_id=?",ROW,media,request).stream().findFirst().orElse(null);
    }
    public Row findById(long media,long id) {
        return db.query("SELECT * FROM reading_questions WHERE media_id=? AND id=?",ROW,media,id).stream().findFirst().orElse(null);
    }
    public List<View> history(long media,String version) {
        return db.query("SELECT * FROM reading_questions WHERE media_id=? AND source_version=? ORDER BY id DESC LIMIT 50",ROW,media,version)
                .stream().map(this::view).toList();
    }
    public int active(long media) {
        return db.queryForObject("SELECT COUNT(*) FROM reading_questions WHERE media_id=? AND status IN ('QUEUED','RUNNING')",Integer.class,media);
    }
    public int count(long media,String version) {
        return db.queryForObject("SELECT COUNT(*) FROM reading_questions WHERE media_id=? AND source_version=?",Integer.class,media,version);
    }
    public Row insert(long media,String request,Snapshot selection) {
        db.update("INSERT INTO reading_questions(media_id,request_id,source_version,snapshot_json) VALUES(?,?,?,?)",
                media,request,selection.sourceVersion(),write(selection));
        return find(media,request);
    }
    public Row retry(Row row) {
        db.update("UPDATE reading_questions SET status='QUEUED',attempt_count=attempt_count+1,error_message=NULL,lease_token=NULL,lease_until=NULL"
                +" WHERE id=? AND status='FAILED' AND attempt_count=? AND attempt_count<3",row.id(),row.attempt());
        return find(row.mediaId(),row.requestId());
    }
    public Row claim() {
        db.update("UPDATE reading_questions SET status='FAILED',error_message='回答生成中断，请手动重试',lease_token=NULL,lease_until=NULL"
                +" WHERE status='RUNNING' AND lease_until<CURRENT_TIMESTAMP(3)");
        // 先选出候选行，再用带状态条件的 UPDATE 领取任务。两个工作线程即使读到相同 ID，也要看谁成功更新了那一行。
        var rows=db.query("SELECT * FROM reading_questions WHERE status='QUEUED' ORDER BY id LIMIT 1",ROW);
        if(rows.isEmpty())return null;
        var row=rows.getFirst();String token=UUID.randomUUID().toString();
        if(db.update("UPDATE reading_questions SET status='RUNNING',lease_token=?,lease_until=DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL 120 SECOND)"
                +" WHERE id=? AND status='QUEUED'",token,row.id())!=1)return null;
        return new Row(row.id(),row.mediaId(),row.requestId(),row.sourceVersion(),"RUNNING",row.attempt(),row.snapshot(),null,null,token);
    }
    public void complete(Row row,Answer answer,Generated generated) {
        db.update("UPDATE reading_questions SET status='COMPLETED',result_json=?,model_name=?,input_tokens=?,output_tokens=?,"
                +"error_message=NULL,lease_token=NULL,lease_until=NULL WHERE id=? AND status='RUNNING' AND lease_token=? AND lease_until>=CURRENT_TIMESTAMP(3)",
                write(answer),generated.model(),generated.inputTokens(),generated.outputTokens(),row.id(),row.leaseToken());
    }
    public void fail(Row row,String message) {
        db.update("UPDATE reading_questions SET status='FAILED',error_message=?,lease_token=NULL,lease_until=NULL WHERE id=? AND status='RUNNING' AND lease_token=?",
                message,row.id(),row.leaseToken());
    }
    public Snapshot snapshot(Row row){return read(row.snapshot(),Snapshot.class);}
    public View view(Row row){return new View(row.id(),row.requestId(),row.sourceVersion(),row.status(),row.attempt(),snapshot(row),
            row.result()==null?null:read(row.result(),Answer.class),row.error());}
    private String write(Object value){try{return json.writeValueAsString(value);}catch(Exception e){throw new IllegalStateException("问答保存失败",e);}}
    private <T>T read(String value,Class<T> type){try{return json.readValue(value,type);}catch(Exception e){throw new IllegalStateException("问答读取失败",e);}}
}
