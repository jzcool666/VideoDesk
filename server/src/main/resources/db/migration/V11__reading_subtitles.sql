CREATE TABLE reading_subtitles (
 media_id BIGINT NOT NULL,
 revision BIGINT NOT NULL,
 filename VARCHAR(160) NOT NULL,
 content_hash CHAR(64) NOT NULL,
 cues_json LONGTEXT NOT NULL,
 created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY (media_id,revision),
 CONSTRAINT fk_reading_subtitles_media FOREIGN KEY (media_id) REFERENCES media_files(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
ALTER TABLE research_evidence ADD COLUMN source_version VARCHAR(100) NULL;
