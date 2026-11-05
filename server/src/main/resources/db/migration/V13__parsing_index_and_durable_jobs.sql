-- Versioned search-index lifecycle. Metadata lives here, independently of job rows,
-- so a failed or replayed job can never masquerade as a ready index.
CREATE TABLE media_index_state (
    media_id BIGINT NOT NULL,
    source_version CHAR(64) NULL,
    chunker_version VARCHAR(32) NOT NULL,
    embedding_config_id VARCHAR(255) NULL,
    embedding_model VARCHAR(160) NULL,
    embedding_revision VARCHAR(64) NULL,
    embedding_dimension INT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'NOT_BUILT',
    remote_present BOOLEAN NOT NULL DEFAULT FALSE,
    last_error VARCHAR(300) NULL,
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (media_id),
    CONSTRAINT fk_media_index_state_media FOREIGN KEY (media_id) REFERENCES media_files(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE media_index_jobs (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    media_id BIGINT NOT NULL,
    request_id CHAR(36) NOT NULL,
    expected_source_version CHAR(64) NOT NULL,
    chunker_version VARCHAR(32) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'QUEUED',
    attempt_count INT NOT NULL DEFAULT 0,
    lease_token VARCHAR(64) NULL,
    lease_until TIMESTAMP(3) NULL,
    result_source_version CHAR(64) NULL,
    result_embedding_config_id VARCHAR(255) NULL,
    result_embedding_model VARCHAR(160) NULL,
    result_embedding_revision VARCHAR(64) NULL,
    result_embedding_dimension INT NULL,
    remote_present BOOLEAN NOT NULL DEFAULT FALSE,
    error_message VARCHAR(300) NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_media_index_request (media_id, request_id),
    KEY idx_media_index_queue (status, id),
    CONSTRAINT fk_media_index_job_media FOREIGN KEY (media_id) REFERENCES media_files(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Durable standalone transcription / explicit reparse. A row is recoverable after a
-- process exit; RUNNING rows expire into FAILED and are never paid-retried automatically.
CREATE TABLE transcription_jobs (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    media_id BIGINT NOT NULL,
    kind VARCHAR(16) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'QUEUED',
    attempt_count INT NOT NULL DEFAULT 1,
    lease_token VARCHAR(64) NULL,
    lease_until TIMESTAMP(3) NULL,
    result_source_version CHAR(64) NULL,
    error_message VARCHAR(300) NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    KEY idx_transcription_queue (status, id),
    KEY idx_transcription_media (media_id, id),
    CONSTRAINT fk_transcription_job_media FOREIGN KEY (media_id) REFERENCES media_files(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Durable submission intent. The HTTP request returns only after this row exists, so a
-- crash between acceptance and broker delivery is recoverable by the outbox scanner.
CREATE TABLE analysis_outbox (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    media_id BIGINT NOT NULL,
    request_id CHAR(36) NOT NULL,
    action VARCHAR(32) NOT NULL,
    content_hash VARCHAR(128) NOT NULL,
    user_goal VARCHAR(500) NOT NULL,
    mode VARCHAR(32) NOT NULL DEFAULT 'GENERAL',
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    attempt_count INT NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    active_released BOOLEAN NOT NULL DEFAULT FALSE,
    error_message VARCHAR(300) NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_analysis_outbox_request (media_id, request_id),
    KEY idx_analysis_outbox_scan (status, next_attempt_at, id),
    CONSTRAINT fk_analysis_outbox_media FOREIGN KEY (media_id) REFERENCES media_files(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
