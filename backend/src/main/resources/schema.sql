
CREATE TABLE IF NOT EXISTS app_user (id BIGINT AUTO_INCREMENT PRIMARY KEY, username VARCHAR(64) UNIQUE NOT NULL,
 password_hash VARCHAR(100) NOT NULL, display_name VARCHAR(64), role VARCHAR(32), department VARCHAR(32), enabled BOOLEAN DEFAULT TRUE);
CREATE TABLE IF NOT EXISTS knowledge_base (id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(128), description VARCHAR(512),
 owner_department VARCHAR(32), created_at TIMESTAMP);
CREATE TABLE IF NOT EXISTS kb_document (id BIGINT AUTO_INCREMENT PRIMARY KEY, kb_id BIGINT, title VARCHAR(256),
 file_name VARCHAR(256), content_type VARCHAR(128), version INT DEFAULT 1, status VARCHAR(32), error_message VARCHAR(1024),
 visible_departments VARCHAR(256) DEFAULT '', visible_roles VARCHAR(256) DEFAULT '', raw_text CLOB,
 content_hash VARCHAR(64), chunk_count INT DEFAULT 0, created_at TIMESTAMP, updated_at TIMESTAMP);
CREATE TABLE IF NOT EXISTS kb_chunk (id BIGINT AUTO_INCREMENT PRIMARY KEY, document_id BIGINT, kb_id BIGINT,
 seq INT, page_no INT, text VARCHAR(4000), embedding CLOB, visible_departments VARCHAR(256) DEFAULT '', visible_roles VARCHAR(256) DEFAULT '');
CREATE INDEX IF NOT EXISTS idx_chunk_doc ON kb_chunk(document_id);
CREATE TABLE IF NOT EXISTS ticket (id BIGINT AUTO_INCREMENT PRIMARY KEY, title VARCHAR(256), description VARCHAR(4000),
 status VARCHAR(32), priority VARCHAR(32), category VARCHAR(64), requester VARCHAR(64), assignee VARCHAR(64),
 department VARCHAR(32), ai_suggestion VARCHAR(4000), ai_draft_reply VARCHAR(4000), ai_citations VARCHAR(512),
 created_at TIMESTAMP, updated_at TIMESTAMP);
CREATE TABLE IF NOT EXISTS qa_log (id BIGINT AUTO_INCREMENT PRIMARY KEY, username VARCHAR(64), department VARCHAR(32),
 question VARCHAR(2000), answer VARCHAR(4000), refused BOOLEAN, citation_chunk_ids VARCHAR(512), top_score DOUBLE,
 latency_ms BIGINT, input_tokens INT, output_tokens INT, cost_usd DOUBLE, provider VARCHAR(64), model VARCHAR(64),
 feedback INT, created_at TIMESTAMP);
CREATE TABLE IF NOT EXISTS eval_question (id BIGINT AUTO_INCREMENT PRIMARY KEY, question VARCHAR(2000),
 expected_keyword VARCHAR(256), expect_refusal BOOLEAN, as_department VARCHAR(32), as_role VARCHAR(32));
CREATE TABLE IF NOT EXISTS eval_run (id BIGINT AUTO_INCREMENT PRIMARY KEY, total INT, citation_hits INT,
 correct_refusals INT, citation_hit_rate DOUBLE, refusal_accuracy DOUBLE, avg_latency_ms DOUBLE,
 total_cost_usd DOUBLE, detail_json VARCHAR(8000), created_at TIMESTAMP);
