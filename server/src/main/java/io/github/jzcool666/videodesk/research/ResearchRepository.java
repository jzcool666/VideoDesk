package io.github.jzcool666.videodesk.research;

import static io.github.jzcool666.videodesk.research.ResearchModels.*;

import io.github.jzcool666.videodesk.dto.MediaSummary;
import java.sql.Statement;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class ResearchRepository {
  private final JdbcTemplate db;

  public ResearchRepository(JdbcTemplate db) {
    this.db = db;
  }

  private static final RowMapper<Project> PROJECT =
      (r, n) ->
          new Project(
              r.getLong("id"),
              r.getLong("owner_id"),
              r.getString("name"),
              r.getString("question"),
              r.getTimestamp("created_at").toLocalDateTime());
  private static final RowMapper<Evidence> EVIDENCE =
      (r, n) ->
          new Evidence(
              r.getLong("id"),
              r.getLong("project_id"),
              r.getLong("media_id"),
              r.getLong("start_ms"),
              r.getLong("end_ms"),
              r.getString("source_type"),
              r.getString("quote_text"),
              r.getString("quote_hash"),
              r.getString("note"),
              r.getString("tag"),
              r.getBoolean("confirmed"),
              r.getLong("version"),
              r.getTimestamp("created_at").toLocalDateTime(),r.getString("source_version"));

  public List<Project> projects(long user) {
    return db.query(
        "SELECT * FROM research_projects WHERE owner_id=? ORDER BY id DESC", PROJECT, user);
  }

  public List<Project> projectsForMedia(long user, long media) {
    return db.query("SELECT p.* FROM research_projects p JOIN research_project_media m ON p.id=m.project_id"
        + " WHERE p.owner_id=? AND m.media_id=? ORDER BY p.id DESC", PROJECT, user, media);
  }

  public Project ownedProject(long id, long user) {
    return db
        .query("SELECT * FROM research_projects WHERE id=? AND owner_id=?", PROJECT, id, user)
        .stream()
        .findFirst()
        .orElse(null);
  }

  public Project create(long user, CreateProject input) {
    GeneratedKeyHolder keys = new GeneratedKeyHolder();
    db.update(
        c -> {
          var s =
              c.prepareStatement(
                  "INSERT INTO research_projects(owner_id,name,question) VALUES(?,?,?)",
                  Statement.RETURN_GENERATED_KEYS);
          s.setLong(1, user);
          s.setString(2, input.name().trim());
          s.setString(3, input.question().trim());
          return s;
        },
        keys);
    return ownedProject(keys.getKey().longValue(), user);
  }

  public List<MediaSummary> media(long project) {
    return db.query(
        "SELECT m.id,m.filename,m.display_name,m.status,m.upload_time FROM media_files m JOIN"
            + " research_project_media p ON p.media_id=m.id WHERE p.project_id=? ORDER BY m.id"
            + " DESC",
        (r, n) ->
            new MediaSummary(
                r.getLong("id"),
                r.getString("filename"),
                r.getString("status"),
                null,
                r.getTimestamp("upload_time").toLocalDateTime(), r.getString("display_name")),
        project);
  }

  public boolean linked(long project, long media) {
    return db.queryForObject(
            "SELECT COUNT(*) FROM research_project_media WHERE project_id=? AND media_id=?",
            Long.class,
            project,
            media)
        > 0;
  }

  public void link(long project, long media) {
    db.update(
        "INSERT INTO research_project_media(project_id,media_id) VALUES(?,?)", project, media);
  }

  public void unlink(long project, long media) {
    db.update(
        "DELETE FROM research_project_media WHERE project_id=? AND media_id=?", project, media);
  }

  public List<Evidence> evidence(long project) {
    return db.query(
        "SELECT * FROM research_evidence WHERE project_id=? ORDER BY id DESC", EVIDENCE, project);
  }

  public Evidence card(long project, long id) {
    return db
        .query("SELECT * FROM research_evidence WHERE project_id=? AND id=?", EVIDENCE, project, id)
        .stream()
        .findFirst()
        .orElse(null);
  }

  public Evidence duplicate(long project, AdoptEvidence input, String hash) {
    // Current read sees the winning concurrent insert under MySQL REPEATABLE READ.
    return db
        .query(
            "SELECT * FROM research_evidence WHERE project_id=? AND media_id=? AND start_ms=? AND"
                + " source_type=? AND quote_hash=? FOR UPDATE",
            EVIDENCE,
            project,
            input.mediaId(),
            input.startMs(),
            input.source(),
            hash)
        .stream()
        .findFirst()
        .orElse(null);
  }

  public Evidence insert(long project, AdoptEvidence input, String hash) {
    // Upsert obtains an exclusive unique-key lock directly; catch-duplicate then
    // upgrade shared locks can deadlock when several retries arrive together.
    db.update(
        "INSERT INTO"
            + " research_evidence(project_id,media_id,start_ms,end_ms,source_type,quote_text,quote_hash,note,source_version)"
            + " VALUES(?,?,?,?,?,?,?,'',?) ON DUPLICATE KEY UPDATE id=LAST_INSERT_ID(id)",
        project,
        input.mediaId(),
        input.startMs(),
        input.endMs(),
        input.source(),
        input.quote().trim(),
        hash,"SUBTITLE".equals(input.source())?input.subtitleVersion():null);
    return duplicate(project, input, hash);
  }

  public boolean edit(long project, long id, EditEvidence input) {
    return db.update(
            "UPDATE research_evidence SET note=?,tag=?,confirmed=?,version=version+1 WHERE"
                + " project_id=? AND id=? AND version=?",
            input.note(),
            input.tag(),
            input.confirmed(),
            project,
            id,
            input.version())
        == 1;
  }

  public boolean delete(long project, long id, long version) {
    return db.update(
            "DELETE FROM research_evidence WHERE project_id=? AND id=? AND version=?",
            project,
            id,
            version)
        == 1;
  }
}
