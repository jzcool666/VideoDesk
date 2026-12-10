ALTER TABLE research_projects
  ADD COLUMN archived BOOLEAN NOT NULL DEFAULT FALSE,
  ADD COLUMN version BIGINT NOT NULL DEFAULT 0,
  ADD COLUMN creation_key CHAR(36) NULL,
  ADD UNIQUE KEY uk_project_creation (owner_id, creation_key);
