// 在数据库里验证人工修订的版本竞争。两个写入基于同一版时，检查最终保存的记录与冲突结果。
package io.github.jzcool666.videodesk.research.report;

import static io.github.jzcool666.videodesk.research.report.ReportDatabaseProbe.check;
import static io.github.jzcool666.videodesk.research.report.ReportModels.*;

import io.github.jzcool666.videodesk.common.ErrorCode;
import io.github.jzcool666.videodesk.exception.BusinessException;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

final class ReportReviewDatabaseChecks {
  static void conflict(Runnable work, String name) {
    try {
      work.run();
      throw new AssertionError(name);
    } catch (BusinessException e) {
      check(e.errorCode() == ErrorCode.CONFLICT, name);
    }
  }

  static void run(
      JdbcTemplate db,
      TransactionTemplate tx,
      ReportRepository repo,
      long user,
      long project,
      long report)
      throws Exception {
    var revisions = new ReportReviewRepository(db, repo);
    var service = new ReportReviewService(repo, revisions, null, new ReportValidator());
    var original = repo.detail(project, report);
    var content = original.result();
    var input = new EditRevision(0L, content, "Synthetic review, not owner verification");
    try {
      tx.execute(s -> service.edit(user + 100000, project, report, input));
      throw new AssertionError("foreign edit");
    } catch (BusinessException e) {
      check(e.errorCode() == ErrorCode.NOT_FOUND, "foreign owner cannot edit report");
    }
    var pool = Executors.newFixedThreadPool(4);
    var wins = new AtomicInteger();
    var conflicts = new AtomicInteger();
    try {
      List<Future<?>> tasks = new ArrayList<>();
      for (int i = 0; i < 4; i++)
        tasks.add(
            pool.submit(
                () -> {
                  try {
                    tx.execute(s -> service.edit(user, project, report, input));
                    wins.incrementAndGet();
                  } catch (BusinessException e) {
                    if (e.errorCode() != ErrorCode.CONFLICT) throw e;
                    conflicts.incrementAndGet();
                  }
                }));
      for (var task : tasks) task.get(15, TimeUnit.SECONDS);
    } finally {
      pool.shutdown();
    }
    check(
        wins.get() == 1 && conflicts.get() == 3 && revisions.list(report).size() == 1,
        "four concurrent editors append one revision and three conflicts");
    var saved = revisions.latest(report);
    check(
        saved.number() == 1 && saved.status().equals("DRAFT"),
        "first edit persists unconfirmed revision");
    conflict(
        () -> tx.execute(s -> service.edit(user, project, report, input)),
        "lost-response edit retry cannot append duplicate");
    var confirmed =
        tx.execute(
            s ->
                service.confirm(
                    user,
                    project,
                    report,
                    new ConfirmRevision(1L, true, "Synthetic fixture confirmation")));
    check(
        confirmed.number() == 2
            && confirmed.status().equals("CONFIRMED")
            && confirmed.content().equals(content),
        "confirmation appends exact saved content");
    conflict(
        () ->
            tx.execute(
                s ->
                    service.confirm(
                        user, project, report, new ConfirmRevision(1L, true, "Duplicate"))),
        "stale confirmation cannot duplicate history");
    conflict(
        () ->
            tx.execute(
                s ->
                    service.confirm(
                        user, project, report, new ConfirmRevision(2L, true, "Duplicate"))),
        "already confirmed version cannot be confirmed again");
    var edited = new Draft("Human correction", content.sections(), content.limitations());
    var third =
        tx.execute(
            s ->
                service.edit(user, project, report, new EditRevision(2L, edited, "Correct title")));
    check(
        third.number() == 3 && third.status().equals("DRAFT"),
        "editing confirmed report creates new unconfirmed version");
    check(
        revisions.get(report, 2).status().equals("CONFIRMED")
            && revisions.get(report, 2).content().equals(content),
        "historical confirmed content is immutable");
    check(
        repo.detail(project, report).result().equals(original.result())
            && repo.detail(project, report).snapshot().equals(original.snapshot()),
        "human edits never mutate model result or frozen evidence");
    check(
        new ReportReviewRepository(db, repo)
            .latest(report)
            .content()
            .title()
            .equals("Human correction"),
        "new repository instance restores persisted latest revision");
    try {
      var bad =
          new Draft(
              "Bad",
              List.of(
                  new Section(
                      "Findings", List.of(new Claim("Bad citation", List.of(Long.MAX_VALUE))))),
              List.of());
      tx.execute(s -> service.edit(user, project, report, new EditRevision(3L, bad, "Bad")));
      throw new AssertionError("foreign reference");
    } catch (BusinessException e) {
      check(
          e.errorCode() == ErrorCode.INVALID_ARGUMENT && revisions.latest(report).number() == 3,
          "foreign citation rejected without partial revision");
    }
  }
}
