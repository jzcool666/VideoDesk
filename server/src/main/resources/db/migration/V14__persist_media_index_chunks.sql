-- VideoDesk V13 already creates the four index/transcription/outbox tables.
-- Preserve that executed migration and add only the column introduced upstream.
-- Existing rows remain readable; missing derived data is rebuilt only on explicit request.
ALTER TABLE media_index_state
    ADD COLUMN chunks_json LONGTEXT NULL AFTER embedding_dimension;
