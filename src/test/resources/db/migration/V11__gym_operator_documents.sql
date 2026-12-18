-- 체육관 운영자 신청서에 붙이는 사업자등록증 (운영자 1명당 1장, 다시 올리면 교체)
CREATE TABLE gym_operator_documents (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 operator_id BIGINT NOT NULL,
 original_name VARCHAR(255) NOT NULL,
 stored_name VARCHAR(100) NOT NULL,
 content_type VARCHAR(100) NOT NULL,
 size_bytes BIGINT NOT NULL,
 uploaded_by BIGINT NOT NULL,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 CONSTRAINT uk_gym_operator_documents_operator UNIQUE (operator_id),
 CONSTRAINT uk_gym_operator_documents_stored UNIQUE (stored_name),
 CONSTRAINT ck_gym_operator_documents_size CHECK (size_bytes > 0 AND size_bytes <= 5242880),
 FOREIGN KEY (operator_id) REFERENCES gym_operators(id),
 FOREIGN KEY (uploaded_by) REFERENCES app_users(id)
);
