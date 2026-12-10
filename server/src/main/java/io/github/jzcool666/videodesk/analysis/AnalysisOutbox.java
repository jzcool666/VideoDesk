// 提交请求先把待发送消息记进数据库。即使提交之后消息队列暂时不可用，scan 仍能找到记录，再次尝试投递。
package io.github.jzcool666.videodesk.analysis;

import io.github.jzcool666.videodesk.dto.AnalysisMode;
import io.github.jzcool666.videodesk.dto.AnalysisTaskMsg;
import java.util.*;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Transactional submission intent; broker timeouts can replay a stable request identity. */
@Service
public class AnalysisOutbox {
  private static final Logger log = LoggerFactory.getLogger(AnalysisOutbox.class);
  private final JdbcTemplate db;
  private final RocketMQTemplate mq;
  private final String topic;
  private final boolean enabled;

  public AnalysisOutbox(
      JdbcTemplate db,
      RocketMQTemplate mq,
      @Value("${rocketmq.topic.video-analysis:videodesk-analysis-topic}") String topic,
      @Value("${analysis.outbox.enabled:true}") boolean enabled) {
    this.db = db;
    this.mq = mq;
    this.topic = topic;
    this.enabled = enabled;
  }

  public boolean lockMedia(long media) {
    return !db.queryForList("SELECT id FROM media_files WHERE id=? FOR UPDATE", Long.class, media)
        .isEmpty();
  }

  public boolean active(long media, String goal, AnalysisMode mode) {
    return db.queryForObject(
            "SELECT COUNT(*) FROM analysis_outbox WHERE media_id=? AND user_goal=? AND mode=? AND"
                + " status IN ('PENDING','SENT')",
            Long.class,
            media,
            goal,
            mode.name())
        > 0;
  }

  public void enqueue(AnalysisTaskMsg message) {
    enqueue(message, () -> {});
  }

  public void enqueue(AnalysisTaskMsg message, Runnable acceptedNotification) {
    if (!TransactionSynchronizationManager.isActualTransactionActive())
      throw new IllegalStateException("Outbox enqueue requires a transaction");
    String request = UUID.randomUUID().toString();
    message.setRequestId(request);
    db.update(
        "INSERT INTO analysis_outbox(media_id,request_id,action,content_hash,user_goal,mode)"
            + " VALUES(?,?,?,?,?,?)",
        message.getMediaId(),
        request,
        message.getAction(),
        message.getContentHash(),
        message.getUserGoal(),
        message.getMode());
    // 在事务成功提交后才发消息。如果用户的提交回滚，消费者就不会先收到一条数据库里找不到的任务。
    TransactionSynchronizationManager.registerSynchronization(
        new TransactionSynchronization() {
          @Override
          public void afterCommit() {
            try {
              acceptedNotification.run();
            } catch (RuntimeException error) {
              log.warn("analysis_acceptance_event_failed media={}", message.getMediaId());
            }
            if (enabled) deliver(message);
          }
        });
  }

  public boolean completed(AnalysisTaskMsg message) {
    if (message.getRequestId() == null) return false;
    return db.queryForObject(
            "SELECT COUNT(*) FROM analysis_outbox WHERE media_id=? AND request_id=? AND"
                + " status='DONE'",
            Long.class,
            message.getMediaId(),
            message.getRequestId())
        > 0;
  }

  public void complete(AnalysisTaskMsg message) {
    if (message.getRequestId() != null)
      db.update(
          "UPDATE analysis_outbox SET status='DONE',active_released=TRUE,error_message=NULL WHERE"
              + " media_id=? AND request_id=?",
          message.getMediaId(),
          message.getRequestId());
  }

  public void deliver(AnalysisTaskMsg message) {
    try {
      if (completed(message)) return;
      // 这里完成的是投递。
      // 消费者可能很快写入 DONE，下面的 UPDATE 限定 PENDING，避免把已完成任务改回 SENT。
      mq.convertAndSend(topic, message);
      // A fast consumer may finish before this update: DONE must never become SENT again.
      db.update(
          "UPDATE analysis_outbox SET status='SENT',error_message=NULL WHERE media_id=? AND"
              + " request_id=? AND status='PENDING'",
          message.getMediaId(),
          message.getRequestId());
    } catch (RuntimeException error) {
      log.warn(
          "analysis_outbox_delivery_failed media={} request={}",
          message.getMediaId(),
          message.getRequestId());
      try {
        db.update(
            "UPDATE analysis_outbox SET"
                + " attempt_count=attempt_count+1,next_attempt_at=DATE_ADD(CURRENT_TIMESTAMP(3),INTERVAL"
                + " 10 SECOND),error_message='消息投递待恢复' WHERE media_id=? AND request_id=? AND"
                + " status='PENDING'",
            message.getMediaId(),
            message.getRequestId());
      } catch (RuntimeException ignored) {
        log.warn("analysis_outbox_retry_record_failed media={}", message.getMediaId());
      }
    }
  }

  @Scheduled(fixedDelay = 3000)
  public void scan() {
    if (!enabled) return;
    var rows =
        db.query(
            "SELECT * FROM analysis_outbox WHERE status='PENDING' AND"
                + " next_attempt_at<=CURRENT_TIMESTAMP(3) ORDER BY id LIMIT 10",
            (r, n) -> {
              var message =
                  new AnalysisTaskMsg(
                      r.getLong("media_id"),
                      r.getString("action"),
                      r.getString("content_hash"),
                      r.getString("user_goal"),
                      r.getString("mode"));
              message.setRequestId(r.getString("request_id"));
              return message;
            });
    rows.forEach(this::deliver);
  }
}
