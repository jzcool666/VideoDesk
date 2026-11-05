CREATE TABLE research_projects (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  owner_id BIGINT NOT NULL,
  name VARCHAR(120) NOT NULL,
  question VARCHAR(2000) NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  KEY idx_research_owner (owner_id,id),
  CONSTRAINT fk_research_owner FOREIGN KEY (owner_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE research_project_media (
  project_id BIGINT NOT NULL,
  media_id BIGINT NOT NULL,
  PRIMARY KEY (project_id,media_id),
  CONSTRAINT fk_research_media_project FOREIGN KEY (project_id) REFERENCES research_projects(id),
  CONSTRAINT fk_research_media_video FOREIGN KEY (media_id) REFERENCES media_files(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE research_evidence (
  id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
  project_id BIGINT NOT NULL,
  media_id BIGINT NOT NULL,
  start_ms BIGINT NOT NULL,
  end_ms BIGINT NOT NULL,
  source_type VARCHAR(8) NOT NULL,
  quote_text TEXT NOT NULL,
  quote_hash CHAR(64) NOT NULL,
  note TEXT NOT NULL,
  tag VARCHAR(80) NOT NULL DEFAULT '',
  confirmed BOOLEAN NOT NULL DEFAULT FALSE,
  version BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  UNIQUE KEY uk_research_quote (project_id,media_id,start_ms,source_type,quote_hash),
  KEY idx_research_evidence (project_id,id),
  CONSTRAINT fk_research_evidence_media FOREIGN KEY (project_id,media_id)
    REFERENCES research_project_media(project_id,media_id),
  CONSTRAINT ck_research_range CHECK (start_ms >= 0 AND end_ms > start_ms)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
