-- 체육관 대관: 사업자 신청(운영자 승인) → 체육관·대여료 등록 → 회원 대관 신청 → 체육관 운영자 승인
CREATE TABLE gym_operators (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 user_id BIGINT NOT NULL,
 business_name VARCHAR(100) NOT NULL,
 business_number CHAR(10) NOT NULL,
 representative VARCHAR(50) NOT NULL,
 phone VARCHAR(30) NOT NULL,
 note VARCHAR(500) NOT NULL DEFAULT '',
 status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
 review_reason VARCHAR(500) NOT NULL DEFAULT '',
 reviewed_by BIGINT NULL,
 reviewed_at DATETIME NULL,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 CONSTRAINT uq_gym_operator_user UNIQUE(user_id),
 CONSTRAINT uq_gym_operator_business UNIQUE(business_number),
 FOREIGN KEY(user_id) REFERENCES app_users(id),
 FOREIGN KEY(reviewed_by) REFERENCES app_users(id),
 CHECK(status IN ('PENDING','APPROVED','REJECTED','SUSPENDED'))
);
CREATE INDEX ix_gym_operator_status ON gym_operators(status,created_at);

CREATE TABLE gyms (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 operator_id BIGINT NOT NULL,
 name VARCHAR(100) NOT NULL,
 region VARCHAR(50) NOT NULL,
 address VARCHAR(200) NOT NULL,
 sports VARCHAR(200) NOT NULL,
 courts INT NOT NULL,
 hourly_fee DECIMAL(12,0) NOT NULL,
 open_hour INT NOT NULL DEFAULT 6,
 close_hour INT NOT NULL DEFAULT 23,
 phone VARCHAR(30) NOT NULL,
 description VARCHAR(2000) NOT NULL DEFAULT '',
 active BOOLEAN NOT NULL DEFAULT TRUE,
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 FOREIGN KEY(operator_id) REFERENCES gym_operators(id),
 CHECK(courts BETWEEN 1 AND 30),
 CHECK(hourly_fee BETWEEN 0 AND 10000000),
 CHECK(open_hour BETWEEN 0 AND 23),
 CHECK(close_hour BETWEEN 1 AND 24),
 CHECK(open_hour < close_hour)
);
CREATE INDEX ix_gyms_search ON gyms(active,region);

CREATE TABLE gym_rentals (
 id BIGINT AUTO_INCREMENT PRIMARY KEY,
 gym_id BIGINT NOT NULL,
 user_id BIGINT NOT NULL,
 starts_at DATETIME NOT NULL,
 ends_at DATETIME NOT NULL,
 courts INT NOT NULL,
 hourly_fee DECIMAL(12,0) NOT NULL,
 total_fee DECIMAL(14,0) NOT NULL,
 status VARCHAR(20) NOT NULL DEFAULT 'REQUESTED',
 message VARCHAR(500) NOT NULL DEFAULT '',
 operator_note VARCHAR(500) NOT NULL DEFAULT '',
 created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
 decided_at DATETIME NULL,
 FOREIGN KEY(gym_id) REFERENCES gyms(id),
 FOREIGN KEY(user_id) REFERENCES app_users(id),
 CHECK(courts >= 1),
 CHECK(starts_at < ends_at),
 CHECK(status IN ('REQUESTED','APPROVED','REJECTED','CANCELLED'))
);
CREATE INDEX ix_gym_rentals_schedule ON gym_rentals(gym_id,status,starts_at);
CREATE INDEX ix_gym_rentals_user ON gym_rentals(user_id,created_at);
