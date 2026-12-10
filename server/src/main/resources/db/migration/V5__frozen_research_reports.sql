CREATE TABLE research_reports (
 id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 project_id BIGINT NOT NULL,
 request_key VARCHAR(64) NOT NULL,
 request_hash CHAR(64) NOT NULL,
 snapshot_json LONGTEXT NOT NULL,
 status VARCHAR(16) NOT NULL DEFAULT 'QUEUED',
 attempt_count INT NOT NULL DEFAULT 0,
 lease_token VARCHAR(64) NULL,
 lease_until TIMESTAMP(3) NULL,
 next_run_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 result_json LONGTEXT NULL,
 model_name VARCHAR(160) NULL,
 input_tokens INT NULL,
 output_tokens INT NULL,
 error_message VARCHAR(500) NULL,
 version BIGINT NOT NULL DEFAULT 0,
 created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
 UNIQUE KEY uk_research_report_request (project_id,request_key),
 KEY idx_research_report_queue (status,next_run_at),
 CONSTRAINT fk_report_project FOREIGN KEY (project_id) REFERENCES research_projects(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE research_report_media (
 report_id BIGINT NOT NULL,
 media_id BIGINT NOT NULL,
 PRIMARY KEY(report_id,media_id),
 CONSTRAINT fk_report_reference FOREIGN KEY(report_id) REFERENCES research_reports(id),
 CONSTRAINT fk_report_media FOREIGN KEY(media_id) REFERENCES media_files(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
