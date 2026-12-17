-- 게시글 첨부파일 (강의 7장 파일 업로드). MySQL에는 database/schema.sql 에 같은 테이블이 있습니다.
CREATE TABLE post_attachments (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 post_id BIGINT NOT NULL,
 original_name VARCHAR(255) NOT NULL,
 stored_name VARCHAR(100) NOT NULL,
 content_type VARCHAR(100) NOT NULL,
 size_bytes BIGINT NOT NULL,
 uploaded_by BIGINT NOT NULL,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 CONSTRAINT uk_post_attachments_stored UNIQUE (stored_name),
 CONSTRAINT ck_post_attachments_size CHECK (size_bytes > 0 AND size_bytes <= 5242880),
 FOREIGN KEY (post_id) REFERENCES posts(id),
 FOREIGN KEY (uploaded_by) REFERENCES app_users(id)
);
CREATE INDEX idx_post_attachments_post ON post_attachments(post_id);
