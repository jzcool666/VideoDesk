CREATE TABLE research_report_revisions (
 report_id BIGINT NOT NULL,
 revision_no BIGINT NOT NULL,
 content_json LONGTEXT NOT NULL,
 review_status VARCHAR(16) NOT NULL,
 change_note VARCHAR(1000) NOT NULL,
 created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
 PRIMARY KEY (report_id, revision_no),
 CONSTRAINT fk_revision_report FOREIGN KEY (report_id) REFERENCES research_reports(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
