// 在实际数据库上把解析、索引和任务状态串起来。读 run 中的检查，可对照后台领取工作和状态写回的结果。
package io.github.jzcool666.videodesk.parsing;

import io.github.jzcool666.videodesk.ai.AiQuotaService;
import io.github.jzcool666.videodesk.analysis.AgentCheckpointService;
import io.github.jzcool666.videodesk.analysis.AnalysisOutbox;
import io.github.jzcool666.videodesk.dto.AnalysisMode;
import io.github.jzcool666.videodesk.dto.AnalysisTaskMsg;
import io.github.jzcool666.videodesk.dto.TaskStatus;
import io.github.jzcool666.videodesk.dto.TranscriptSegment;
import io.github.jzcool666.videodesk.dto.VideoChunk;
import io.github.jzcool666.videodesk.dto.VideoContext;
import io.github.jzcool666.videodesk.entity.MediaFile;
import io.github.jzcool666.videodesk.mapper.AgentCheckpointMapper;
import io.github.jzcool666.videodesk.media.MediaService;
import io.github.jzcool666.videodesk.repository.AgentCheckpointRepository;
import io.github.jzcool666.videodesk.retrieval.EmbeddingIdentity;
import io.github.jzcool666.videodesk.retrieval.MediaIndexService;
import io.github.jzcool666.videodesk.retrieval.VersionedVectorIndex;
import io.github.jzcool666.videodesk.retrieval.VideoChunkingService;
import io.github.jzcool666.videodesk.retrieval.VideoChunkingService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.apache.rocketmq.spring.core.RocketMQTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs only inside ReportDatabaseProbe's isolated owned media fixture; never calls external models.
 */
public final class ArchitectureDatabaseChecks {
  private static void check(boolean condition, String name) {
    if (!condition) throw new AssertionError(name);
    System.out.println("PASS " + name);
  }

  public static void run(JdbcTemplate db, long media) throws Exception {
    var manager = new DataSourceTransactionManager(Objects.requireNonNull(db.getDataSource()));
    var tx = new TransactionTemplate(manager);
    var json = new ObjectMapper();
    var mapper =
        (AgentCheckpointMapper)
            Proxy.newProxyInstance(
                AgentCheckpointMapper.class.getClassLoader(),
                new Class[] {AgentCheckpointMapper.class},
                (proxy, method, args) -> {
                  return switch (method.getName()) {
                    case "findPayload", "findPayloadForUpdate" -> {
                      var rows =
                          db.queryForList(
                              "SELECT payload FROM agent_checkpoints WHERE media_id=? AND"
                                  + " checkpoint_key=?"
                                  + (method.getName().endsWith("ForUpdate") ? " FOR UPDATE" : ""),
                              String.class,
                              args[0],
                              args[1]);
                      yield rows.isEmpty() ? null : rows.getFirst();
                    }
                    case "upsert" -> {
                      db.update(
                          "INSERT INTO agent_checkpoints(media_id,checkpoint_key,stage,payload)"
                              + " VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE"
                              + " stage=VALUES(stage),payload=VALUES(payload)",
                          args);
                      yield null;
                    }
                    case "toString" -> "Isolated checkpoint mapper";
                    default -> throw new UnsupportedOperationException(method.getName());
                  };
                });
    var redis = new StringRedisTemplate();
    var repository = new AgentCheckpointRepository(redis, json, mapper);
    var checkpoints = new AgentCheckpointService(redis, json, repository);
    var parsed = new CheckpointParsedMediaStore(checkpoints, repository, mapper, json, db);
    var initial =
        new VideoContext(
            "fixture",
            "",
            List.of(new VideoContext.VideoSegment(0, 60000, "old", List.of("OCR"), List.of())));
    check(
        tx.execute(s -> parsed.save(media, initial, null)) == ParsedMediaStore.SaveOutcome.SAVED,
        "initial parse persists");
    var gate = new CountDownLatch(1);
    var pool = Executors.newFixedThreadPool(2);
    try {
      List<Future<ParsedMediaStore.SaveOutcome>> writes = new ArrayList<>();
      for (String text : List.of("writer one", "writer two"))
        writes.add(
            pool.submit(
                () -> {
                  gate.await();
                  return tx.execute(
                      s ->
                          parsed.save(
                              media,
                              new VideoContext(
                                  "fixture",
                                  "",
                                  List.of(
                                      new VideoContext.VideoSegment(
                                          0, 60000, text, List.of("OCR"), List.of()))),
                              SourceVersions.of(initial)));
                }));
      gate.countDown();
      var outcomes =
          List.of(writes.get(0).get(10, TimeUnit.SECONDS), writes.get(1).get(10, TimeUnit.SECONDS));
      check(
          outcomes.contains(ParsedMediaStore.SaveOutcome.SAVED)
              && outcomes.contains(ParsedMediaStore.SaveOutcome.STALE),
          "concurrent parse saves cannot overwrite a newer version");
    } finally {
      pool.shutdownNow();
    }
    long owner = db.queryForObject("SELECT user_id FROM media_files WHERE id=?", Long.class, media);
    var mediaService =
        new MediaService(null, null, null, null, null, null, null, null) {
          @Override
          public MediaFile requireOwnedMedia(Long id, Long user) {
            if (id != media || user != owner) throw new SecurityException("fixture scope");
            var file = new MediaFile();
            file.setId(media);
            file.setUserId(owner);
            file.setFilePath("fixture");
            return file;
          }

          @Override
          public String readableSource(String source) {
            return source;
          }

          @Override
          public void invalidateUserList(Long user) {}
        };
    var calls = new AtomicInteger();
    var asr =
        new SegmentedTranscriptionService(null, null) {
          @Override
          public List<TranscriptSegment> transcribeOnce(
              String path, java.nio.file.Path directory, String trace) {
            calls.incrementAndGet();
            return List.of(new TranscriptSegment(1250, 3750, "fresh timed original"));
          }
        };
    try (var jobs = new TranscriptionJobs(db, manager, mediaService, parsed, asr, null, null)) {
      check(jobs.queue(media, "TRANSCRIBE"), "transcription submission durable");
      check(!jobs.queue(media, "TRANSCRIBE"), "duplicate transcription does not enqueue twice");
      TranscriptionJobs.Job job;
      try(var restarted=new TranscriptionJobs(db,manager,mediaService,parsed,asr,null,null)){
        job=restarted.claim();
      }
      check(job!=null,"another worker instance claims the persisted queued task");
      check(
          jobs.status(mediaService.requireOwnedMedia(media, owner)).state()
              == TaskStatus.State.PROCESSING,
          "running task keeps public processing status");
      check(
          !jobs.queue(media, "REPARSE"),
          "reparse and transcription share a media admission boundary");
      db.update(
          "UPDATE transcription_jobs SET lease_until=DATE_SUB(CURRENT_TIMESTAMP(3),INTERVAL 1"
              + " SECOND) WHERE id=?",
          job.id());
      check(jobs.claim() == null, "expired transcription requires manual retry");
      check(jobs.queue(media, "TRANSCRIBE"), "manual transcription retry accepted");
      var retry = jobs.claim();
      jobs.process(retry);
      check(
          calls.get() == 1
              && parsed.read(media).segments().getFirst().transcriptCues().getFirst().startMs()
                  == 1250,
          "timed ASR feeds canonical reading source");
      jobs.fail(job, "late failure");
      check(
          "COMPLETED"
              .equals(
                  db.queryForObject(
                      "SELECT status FROM transcription_jobs WHERE id=?",
                      String.class,
                      retry.id())),
          "late transcription cannot replace completed state");
      for(int attempt=1;attempt<=3;attempt++){
        check(jobs.queue(media,"TRANSCRIBE"),"manual retry admitted within attempt limit");
        jobs.fail(jobs.claim(),"fixture failure");
      }
      try{jobs.queue(media,"TRANSCRIBE");throw new AssertionError("fourth transcription attempt admitted");}
      catch(io.github.jzcool666.videodesk.exception.BusinessException expected){
        check(expected.errorCode()==io.github.jzcool666.videodesk.common.ErrorCode.CONFLICT,"transcription attempt limit is durable");
      }
      check(calls.get()==1,"failed retries do not automatically call ASR");
    }
    var identity = new EmbeddingIdentity("fixture-provider", "fixture-model", "v1");
    var builds = new AtomicInteger();
    var chunker =
        new VideoChunkingService(null, null, null) {
          @Override
          public List<VideoChunk> build(List<VideoContext.VideoSegment> segments) {
            builds.incrementAndGet();
            var segment = segments.getFirst();
            return List.of(
                new VideoChunk(
                    segment.startMs(),
                    segment.endMs(),
                    "summary",
                    List.of(),
                    segments,
                    List.of(1.0, 0.0)));
          }
        };
    var remotePresent = new AtomicBoolean(false);
    var remoteFail = new AtomicBoolean(true);
    var vectors =
        new VersionedVectorIndex("http://127.0.0.1:1", "", "fixture", true, json) {
          @Override
          public boolean replace(long m, String source, String config, List<VideoChunk> chunks) {
            if (remoteFail.get()) throw new IllegalStateException("fixture outage");
            remotePresent.set(true);
            return true;
          }

          @Override
          public boolean exists(long m, String source, String config, int dimension) {
            return remotePresent.get();
          }
        };
    var quota =
        new AiQuotaService(null) {
          @Override
          public void requireAiQuota(Long user) {}
        };
    var indexes =
        new MediaIndexService(db, manager, parsed, chunker, identity, vectors, json, quota);
    try {
      var version = parsed.read(media).sourceVersion();
      String request = UUID.randomUUID().toString();
      var first = indexes.submit(owner, media, request, version);
      check(
          "QUEUED".equals(indexes.view(media).status()),
          "index queue is visible before vectors exist");
      check(
          first.equals(indexes.submit(owner, media, request, version)),
          "index replay returns same job");
      var indexJob = indexes.claim();
      check("RUNNING".equals(indexes.view(media).status()), "claimed index status stays visible");
      indexes.process(indexJob);
      check(
          "FAILED".equals(indexes.view(media).status()),
          "remote failure remains explicit with local fallback");
      remoteFail.set(false);
      indexes.submit(owner, media, UUID.randomUUID().toString(), version);
      indexes.process(indexes.claim());
      check(
          "READY".equals(indexes.view(media).status()) && builds.get() == 1,
          "explicit remote repair reuses paid derived data");
      indexes.process(indexJob);
      check("READY".equals(indexes.view(media).status()),"late index executor cannot overwrite completed replacement");
      remotePresent.set(false);
      check("STALE".equals(indexes.view(media).status()), "missing remote generation is detected");
      var changedModel =
          new MediaIndexService(
              db,
              manager,
              parsed,
              chunker,
              new EmbeddingIdentity("fixture-provider", "same-dimension-other-model", "v1"),
              vectors,
              json,
              quota);
      try {
        check(
            changedModel
                .chunks(media, parsed.read(media).segments())
                .getFirst()
                .embedding()
                .isEmpty(),
            "same dimension other model cannot reuse vectors");
      } finally {
        changedModel.close();
      }
    } finally {
      indexes.close();
    }
    var liveVectors =
        new VersionedVectorIndex(
            System.getenv("QDRANT_URL"),
            System.getenv("QDRANT_API_KEY"),
            "fixture_index",
            true,
            json);
    var indexed = chunker.build(parsed.read(media).segments());
    String generation = parsed.read(media).sourceVersion();
    check(
        liveVectors.replace(media, generation, identity.fingerprint(), indexed)
            && liveVectors.exists(media, generation, identity.fingerprint(), 2),
        "real Qdrant versioned upload and presence check");
    check(
        liveVectors.search(media, generation, identity.fingerprint(), List.of(1.0, 0.0), 3).size()
            == 1,
        "real Qdrant search is generation scoped");
    liveVectors.deleteMedia(media);
    check(
        !liveVectors.exists(media, generation, identity.fingerprint(), 2),
        "real Qdrant owned media cleanup");
    var storageClient =
        io.minio.MinioClient.builder()
            .endpoint(System.getenv("MINIO_ENDPOINT"))
            .credentials(System.getenv("MINIO_ACCESS_KEY"), System.getenv("MINIO_SECRET_KEY"))
            .build();
    var storage =
        new io.github.jzcool666.videodesk.infrastructure.storage.MinioUtils(
            storageClient, System.getenv("MINIO_BUCKET"), System.getenv("MINIO_ENDPOINT"));
    var original =
        java.nio.file.Files.readAllBytes(java.nio.file.Path.of("client/e2e/fixtures/frame.png"));
    String originalFrame =
        storage.uploadObject(
            "evidence-frames/fixture-" + UUID.randomUUID() + ".png",
            new java.io.ByteArrayInputStream(original),
            original.length,
            "image/png");
    var copier = new EvidenceFrameCopier(storage);
    var originalContext =
        new VideoContext(
            "fixture-source",
            "",
            List.of(
                new VideoContext.VideoSegment(
                    0,
                    60000,
                    "source",
                    List.of("OCR"),
                    List.of(originalFrame),
                    List.of(new VideoContext.FrameRef(originalFrame, 1250L)),
                    List.of(new TranscriptSegment(1250, 3750, "source")))));
    VideoContext target = null;
    try {
      target = copier.copyForTarget("fixture-target", originalContext);
      var segment = target.segments().getFirst();
      check(
          !segment.evidenceFrames().getFirst().equals(originalFrame)
              && segment.frameRefs().getFirst().timestampMs() == 1250L,
          "real S3 reuse creates owned frame and preserves timestamp");
      copier.discard(originalContext);
      var restored =
          storage.readManagedFile(segment.evidenceFrames().getFirst(), "evidence-frames", 2000000);
      check(
          Arrays.equals(original, restored),
          "deleting source frames leaves target picture readable");
    } finally {
      copier.discard(originalContext);
      if (target != null) copier.discard(target);
    }
    var deliveries = new ArrayList<AnalysisTaskMsg>();
    var outboxRef = new AtomicReference<AnalysisOutbox>();
    var mq =
        new RocketMQTemplate() {
          @Override
          public void convertAndSend(String topic, Object payload) {
            var message = (AnalysisTaskMsg) payload;
            deliveries.add(message);
            if (deliveries.size() == 1) throw new IllegalStateException("fixture broker timeout");
            outboxRef.get().complete(message);
          }
        };
    var outbox = new AnalysisOutbox(db, mq, "fixture", true);
    outboxRef.set(outbox);
    var message =
        new AnalysisTaskMsg(media, AnalysisTaskMsg.START_ANALYSIS, "hash", "fixture goal");
    tx.executeWithoutResult(
        s -> {
          outbox.lockMedia(media);
          outbox.enqueue(message);
        });
    check(
        outbox.active(media, "fixture goal", AnalysisMode.GENERAL),
        "broker failure retains durable accepted task");
    db.update(
        "UPDATE analysis_outbox SET next_attempt_at=DATE_SUB(CURRENT_TIMESTAMP(3),INTERVAL 10 SECOND) "
            + "WHERE media_id=? AND request_id=?", media, message.getRequestId());
    outbox.scan();
    long replayed = deliveries.stream().filter(d -> message.getRequestId().equals(d.getRequestId())).count();
    boolean terminal = outbox.completed(message);
    check(terminal && replayed == 2,
        "outbox replay keeps identity and fast completion remains terminal (deliveries="
            + replayed + ", completed=" + terminal + ")");
    int beforeTerminalReplay = deliveries.size();
    outbox.deliver(message);
    check(deliveries.size() == beforeTerminalReplay, "completed outbox does not deliver again");
    db.update("DELETE FROM agent_checkpoints WHERE media_id=?", media);
  }
}
