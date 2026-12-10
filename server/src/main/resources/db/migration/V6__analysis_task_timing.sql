CREATE TABLE analysis_task_timing (
 media_id BIGINT NOT NULL,
 goal_digest CHAR(64) NOT NULL,
 run_id CHAR(36) NOT NULL,
 started_at_ms BIGINT NOT NULL,
 finished_at_ms BIGINT NULL,
 PRIMARY KEY(media_id,goal_digest),
 CONSTRAINT fk_analysis_timing_media FOREIGN KEY(media_id) REFERENCES media_files(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
