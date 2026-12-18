-- ============================================================
-- CLUBMATE 전체 테이블 구조 (MySQL Workbench에서 바로 실행 가능)
--
-- 이 파일이 CLUBMATE 테이블의 원본입니다. 서버는 테이블을 만들지 않고,
-- 여기서 만든 MySQL 테이블에 데이터를 읽고 씁니다.
--
-- 테이블을 바꿀 때: Workbench에서 ALTER TABLE 로 바꾼 뒤
--   ./database/export-schema.sh 로 이 파일을 다시 뽑습니다. (자세한 순서: database/README.md)
-- ============================================================

CREATE DATABASE IF NOT EXISTS clubmate DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE clubmate;
-- 한글이 깨지지 않도록 접속 문자셋을 utf8mb4 로 맞춥니다 (터미널 mysql 은 latin1 이 기본일 수 있음).
SET NAMES utf8mb4;

-- 테이블끼리 서로 참조(FK)하므로 만드는 동안만 FK 검사를 끕니다.
SET FOREIGN_KEY_CHECKS = 0;

CREATE TABLE IF NOT EXISTS `app_users` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(60) NOT NULL,
  `email` varchar(190) NOT NULL,
  `password_hash` varchar(255) NOT NULL,
  `region` varchar(100) NOT NULL DEFAULT '',
  `bio` varchar(1000) NOT NULL DEFAULT '',
  `platform_admin` tinyint(1) NOT NULL DEFAULT '0',
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `nickname_key` varchar(120) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci GENERATED ALWAYS AS (lower(trim(`name`))) STORED,
  `email_key` varchar(380) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci GENERATED ALWAYS AS (lower(trim(`email`))) STORED,
  `gender` varchar(10) NOT NULL DEFAULT '',
  PRIMARY KEY (`id`),
  UNIQUE KEY `email` (`email`),
  UNIQUE KEY `ux_app_users_nickname_key` (`nickname_key`),
  UNIQUE KEY `ux_app_users_email_key` (`email_key`),
  CONSTRAINT `ck_app_users_gender` CHECK ((`gender` in (_utf8mb4'',_utf8mb4'MALE',_utf8mb4'FEMALE')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `assignments` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `event_id` bigint NOT NULL,
  `round_no` int NOT NULL,
  `resource_label` varchar(80) NOT NULL DEFAULT '',
  `group_label` varchar(80) NOT NULL DEFAULT '',
  `category` varchar(20) NOT NULL,
  `side` varchar(20) NOT NULL DEFAULT '',
  `user_id` bigint NOT NULL,
  `position` varchar(40) NOT NULL DEFAULT '',
  PRIMARY KEY (`id`),
  UNIQUE KEY `event_id` (`event_id`,`round_no`,`user_id`),
  KEY `user_id` (`user_id`),
  CONSTRAINT `assignments_ibfk_1` FOREIGN KEY (`event_id`) REFERENCES `events` (`id`),
  CONSTRAINT `assignments_ibfk_2` FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`),
  CONSTRAINT `assignments_chk_1` CHECK ((`category` in (_utf8mb4'GAME',_utf8mb4'REST',_utf8mb4'LESSON')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `audit_logs` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `club_id` bigint DEFAULT NULL,
  `actor_id` bigint NOT NULL,
  `action` varchar(60) NOT NULL,
  `target` varchar(120) NOT NULL,
  `details` varchar(2000) NOT NULL DEFAULT '',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `actor_id` (`actor_id`),
  KEY `ix_audit_club` (`club_id`,`created_at`),
  CONSTRAINT `audit_logs_ibfk_1` FOREIGN KEY (`club_id`) REFERENCES `clubs` (`id`),
  CONSTRAINT `audit_logs_ibfk_2` FOREIGN KEY (`actor_id`) REFERENCES `app_users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `clubs` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(100) NOT NULL,
  `sport` varchar(30) NOT NULL,
  `region` varchar(100) NOT NULL,
  `description` varchar(3000) NOT NULL DEFAULT '',
  `venue` varchar(200) NOT NULL DEFAULT '',
  `latitude` decimal(10,7) DEFAULT NULL,
  `longitude` decimal(10,7) DEFAULT NULL,
  `visibility` varchar(20) NOT NULL DEFAULT 'PUBLIC',
  `join_policy` varchar(20) NOT NULL DEFAULT 'APPROVAL',
  `bank_name` varchar(40) NOT NULL DEFAULT '',
  `bank_account` varchar(100) NOT NULL DEFAULT '',
  `bank_holder` varchar(60) NOT NULL DEFAULT '',
  `status` varchar(20) NOT NULL DEFAULT 'ACTIVE',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `address` varchar(200) NOT NULL DEFAULT '',
  `club_name_key` varchar(200) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci GENERATED ALWAYS AS (lower(trim(`name`))) STORED,
  `board_policy` varchar(20) NOT NULL DEFAULT 'STAFF',
  PRIMARY KEY (`id`),
  UNIQUE KEY `ux_clubs_name_key` (`club_name_key`),
  CONSTRAINT `ck_clubs_board_policy` CHECK ((`board_policy` in (_utf8mb4'STAFF',_utf8mb4'MEMBERS'))),
  CONSTRAINT `clubs_chk_1` CHECK ((`visibility` in (_utf8mb4'PUBLIC',_utf8mb4'PRIVATE'))),
  CONSTRAINT `clubs_chk_2` CHECK ((`join_policy` in (_utf8mb4'OPEN',_utf8mb4'APPROVAL'))),
  CONSTRAINT `clubs_chk_3` CHECK ((`status` in (_utf8mb4'ACTIVE',_utf8mb4'SUSPENDED',_utf8mb4'CLOSED')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `comments` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `post_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `body` varchar(2000) NOT NULL,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `post_id` (`post_id`),
  KEY `user_id` (`user_id`),
  CONSTRAINT `comments_ibfk_1` FOREIGN KEY (`post_id`) REFERENCES `posts` (`id`),
  CONSTRAINT `comments_ibfk_2` FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `equipment_products` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(150) NOT NULL,
  `sport` varchar(30) NOT NULL,
  `level` varchar(20) NOT NULL DEFAULT 'ALL',
  `price` decimal(12,0) NOT NULL,
  `stock` int NOT NULL DEFAULT '0',
  `description` varchar(2000) NOT NULL DEFAULT '',
  `merchant` varchar(100) NOT NULL DEFAULT '',
  `affiliate_url` varchar(1000) NOT NULL DEFAULT '',
  `active` tinyint(1) NOT NULL DEFAULT '1',
  `demo` tinyint(1) NOT NULL DEFAULT '0',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `ix_equipment_search` (`active`,`sport`,`price`),
  CONSTRAINT `equipment_products_chk_1` CHECK ((`price` between 0 and 100000000)),
  CONSTRAINT `equipment_products_chk_2` CHECK ((`stock` between 0 and 100000)),
  CONSTRAINT `equipment_products_chk_3` CHECK ((`level` in (_utf8mb4'BEGINNER',_utf8mb4'INTERMEDIATE',_utf8mb4'ADVANCED',_utf8mb4'ALL'))),
  CONSTRAINT `equipment_products_chk_4` CHECK ((`sport` in (_utf8mb4'BADMINTON',_utf8mb4'TENNIS',_utf8mb4'FUTSAL',_utf8mb4'BASKETBALL',_utf8mb4'RUNNING',_utf8mb4'VOLLEYBALL',_utf8mb4'OTHER')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `event_spaces` (
  `event_id` bigint NOT NULL,
  `space_no` int NOT NULL,
  `label` varchar(80) NOT NULL,
  `capacity` int NOT NULL,
  PRIMARY KEY (`event_id`,`space_no`),
  UNIQUE KEY `event_id` (`event_id`,`label`),
  CONSTRAINT `event_spaces_ibfk_1` FOREIGN KEY (`event_id`) REFERENCES `events` (`id`),
  CONSTRAINT `event_spaces_chk_1` CHECK ((`space_no` between 1 and 50)),
  CONSTRAINT `event_spaces_chk_2` CHECK ((`capacity` between 0 and 1000))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `events` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `club_id` bigint NOT NULL,
  `recurrence_id` bigint DEFAULT NULL,
  `title` varchar(150) NOT NULL,
  `sport` varchar(30) NOT NULL,
  `location` varchar(200) NOT NULL DEFAULT '',
  `starts_at` datetime NOT NULL,
  `ends_at` datetime NOT NULL,
  `capacity` int NOT NULL,
  `fee` decimal(12,0) NOT NULL DEFAULT '0',
  `lesson_fee` decimal(12,0) NOT NULL DEFAULT '0',
  `courts` int NOT NULL DEFAULT '1',
  `court_capacity` int NOT NULL DEFAULT '4',
  `cancel_until` datetime NOT NULL,
  `promotion_until` datetime NOT NULL,
  `payment_due` datetime NOT NULL,
  `payment_hours` int NOT NULL DEFAULT '24',
  `status` varchar(20) NOT NULL DEFAULT 'OPEN',
  `bank_name` varchar(40) NOT NULL DEFAULT '',
  `bank_account` varchar(100) NOT NULL DEFAULT '',
  `bank_holder` varchar(60) NOT NULL DEFAULT '',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `recurrence_id` (`recurrence_id`,`starts_at`),
  KEY `ix_events_club_date` (`club_id`,`starts_at`),
  CONSTRAINT `events_ibfk_1` FOREIGN KEY (`club_id`) REFERENCES `clubs` (`id`),
  CONSTRAINT `events_ibfk_2` FOREIGN KEY (`recurrence_id`) REFERENCES `recurrence_rules` (`id`),
  CONSTRAINT `events_chk_1` CHECK ((`capacity` > 0)),
  CONSTRAINT `events_chk_2` CHECK ((`ends_at` > `starts_at`)),
  CONSTRAINT `events_chk_3` CHECK ((`status` in (_utf8mb4'OPEN',_utf8mb4'CANCELLED',_utf8mb4'COMPLETED')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `gym_operators` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `business_name` varchar(100) NOT NULL,
  `business_number` char(10) NOT NULL,
  `representative` varchar(50) NOT NULL,
  `phone` varchar(30) NOT NULL,
  `note` varchar(500) NOT NULL DEFAULT '',
  `status` varchar(20) NOT NULL DEFAULT 'PENDING',
  `review_reason` varchar(500) NOT NULL DEFAULT '',
  `reviewed_by` bigint DEFAULT NULL,
  `reviewed_at` datetime DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_gym_operator_user` (`user_id`),
  UNIQUE KEY `uq_gym_operator_business` (`business_number`),
  KEY `reviewed_by` (`reviewed_by`),
  KEY `ix_gym_operator_status` (`status`,`created_at`),
  CONSTRAINT `gym_operators_ibfk_1` FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`),
  CONSTRAINT `gym_operators_ibfk_2` FOREIGN KEY (`reviewed_by`) REFERENCES `app_users` (`id`),
  CONSTRAINT `gym_operators_chk_1` CHECK ((`status` in (_utf8mb4'PENDING',_utf8mb4'APPROVED',_utf8mb4'REJECTED',_utf8mb4'SUSPENDED')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `gym_operator_documents` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `operator_id` bigint NOT NULL,
  `original_name` varchar(255) NOT NULL,
  `stored_name` varchar(100) NOT NULL,
  `content_type` varchar(100) NOT NULL,
  `size_bytes` bigint NOT NULL,
  `uploaded_by` bigint NOT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_gym_operator_documents_operator` (`operator_id`),
  UNIQUE KEY `uk_gym_operator_documents_stored` (`stored_name`),
  KEY `fk_gym_operator_documents_user` (`uploaded_by`),
  CONSTRAINT `fk_gym_operator_documents_operator` FOREIGN KEY (`operator_id`) REFERENCES `gym_operators` (`id`),
  CONSTRAINT `fk_gym_operator_documents_user` FOREIGN KEY (`uploaded_by`) REFERENCES `app_users` (`id`),
  CONSTRAINT `ck_gym_operator_documents_size` CHECK (((`size_bytes` > 0) and (`size_bytes` <= 5242880)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `gym_rentals` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `gym_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `starts_at` datetime NOT NULL,
  `ends_at` datetime NOT NULL,
  `courts` int NOT NULL,
  `hourly_fee` decimal(12,0) NOT NULL,
  `total_fee` decimal(14,0) NOT NULL,
  `status` varchar(20) NOT NULL DEFAULT 'REQUESTED',
  `message` varchar(500) NOT NULL DEFAULT '',
  `operator_note` varchar(500) NOT NULL DEFAULT '',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `decided_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `ix_gym_rentals_schedule` (`gym_id`,`status`,`starts_at`),
  KEY `ix_gym_rentals_user` (`user_id`,`created_at`),
  CONSTRAINT `gym_rentals_ibfk_1` FOREIGN KEY (`gym_id`) REFERENCES `gyms` (`id`),
  CONSTRAINT `gym_rentals_ibfk_2` FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`),
  CONSTRAINT `gym_rentals_chk_1` CHECK ((`courts` >= 1)),
  CONSTRAINT `gym_rentals_chk_2` CHECK ((`starts_at` < `ends_at`)),
  CONSTRAINT `gym_rentals_chk_3` CHECK ((`status` in (_utf8mb4'REQUESTED',_utf8mb4'APPROVED',_utf8mb4'REJECTED',_utf8mb4'CANCELLED')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `gyms` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `operator_id` bigint NOT NULL,
  `name` varchar(100) NOT NULL,
  `region` varchar(50) NOT NULL,
  `address` varchar(200) NOT NULL,
  `sports` varchar(200) NOT NULL,
  `courts` int NOT NULL,
  `hourly_fee` decimal(12,0) NOT NULL,
  `open_hour` int NOT NULL DEFAULT '6',
  `close_hour` int NOT NULL DEFAULT '23',
  `phone` varchar(30) NOT NULL,
  `description` varchar(2000) NOT NULL DEFAULT '',
  `active` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `operator_id` (`operator_id`),
  KEY `ix_gyms_search` (`active`,`region`),
  CONSTRAINT `gyms_ibfk_1` FOREIGN KEY (`operator_id`) REFERENCES `gym_operators` (`id`),
  CONSTRAINT `gyms_chk_1` CHECK ((`courts` between 1 and 30)),
  CONSTRAINT `gyms_chk_2` CHECK ((`hourly_fee` between 0 and 10000000)),
  CONSTRAINT `gyms_chk_3` CHECK ((`open_hour` between 0 and 23)),
  CONSTRAINT `gyms_chk_4` CHECK ((`close_hour` between 1 and 24)),
  CONSTRAINT `gyms_chk_5` CHECK ((`open_hour` < `close_hour`))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `membership_periods` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `club_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `role` varchar(20) NOT NULL,
  `joined_at` datetime NOT NULL,
  `left_at` datetime DEFAULT NULL,
  `end_reason` varchar(20) DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `club_id` (`club_id`),
  KEY `user_id` (`user_id`),
  CONSTRAINT `membership_periods_ibfk_1` FOREIGN KEY (`club_id`) REFERENCES `clubs` (`id`),
  CONSTRAINT `membership_periods_ibfk_2` FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `memberships` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `club_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `role` varchar(20) NOT NULL DEFAULT 'MEMBER',
  `status` varchar(20) NOT NULL DEFAULT 'PENDING',
  `skill_grade` varchar(5) DEFAULT NULL,
  `message` varchar(500) NOT NULL DEFAULT '',
  `joined_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `left_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `club_id` (`club_id`,`user_id`),
  KEY `user_id` (`user_id`),
  CONSTRAINT `memberships_ibfk_1` FOREIGN KEY (`club_id`) REFERENCES `clubs` (`id`),
  CONSTRAINT `memberships_ibfk_2` FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`),
  CONSTRAINT `ck_membership_skill_value` CHECK (((`skill_grade` is null) or (`skill_grade` in (_utf8mb4'A',_utf8mb4'B',_utf8mb4'C',_utf8mb4'D',_utf8mb4'E')))),
  CONSTRAINT `memberships_chk_1` CHECK ((`role` in (_utf8mb4'OWNER',_utf8mb4'STAFF',_utf8mb4'MEMBER'))),
  CONSTRAINT `memberships_chk_2` CHECK ((`status` in (_utf8mb4'PENDING',_utf8mb4'ACTIVE',_utf8mb4'REJECTED',_utf8mb4'EXPELLED',_utf8mb4'LEFT')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `notifications` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `type` varchar(40) NOT NULL,
  `title` varchar(150) NOT NULL,
  `body` varchar(1000) NOT NULL,
  `link` varchar(250) NOT NULL DEFAULT '',
  `is_read` tinyint(1) NOT NULL DEFAULT '0',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `ix_notifications_user` (`user_id`,`is_read`,`created_at`),
  CONSTRAINT `notifications_ibfk_1` FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `operation_locks` (
  `lock_key` varchar(64) NOT NULL,
  PRIMARY KEY (`lock_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `post_attachments` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `post_id` bigint NOT NULL,
  `original_name` varchar(255) NOT NULL,
  `stored_name` varchar(100) NOT NULL,
  `content_type` varchar(100) NOT NULL,
  `size_bytes` bigint NOT NULL,
  `uploaded_by` bigint NOT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_post_attachments_stored` (`stored_name`),
  KEY `idx_post_attachments_post` (`post_id`),
  KEY `fk_post_attachments_user` (`uploaded_by`),
  CONSTRAINT `fk_post_attachments_post` FOREIGN KEY (`post_id`) REFERENCES `posts` (`id`),
  CONSTRAINT `fk_post_attachments_user` FOREIGN KEY (`uploaded_by`) REFERENCES `app_users` (`id`),
  CONSTRAINT `ck_post_attachments_size` CHECK (((`size_bytes` > 0) and (`size_bytes` <= 5242880)))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `posts` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `club_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `type` varchar(20) NOT NULL DEFAULT 'GENERAL',
  `title` varchar(150) NOT NULL,
  `body` text NOT NULL,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `club_id` (`club_id`),
  KEY `user_id` (`user_id`),
  CONSTRAINT `posts_ibfk_1` FOREIGN KEY (`club_id`) REFERENCES `clubs` (`id`),
  CONSTRAINT `posts_ibfk_2` FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `recurrence_rules` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `club_id` bigint NOT NULL,
  `title` varchar(150) NOT NULL,
  `sport` varchar(30) NOT NULL,
  `location` varchar(200) NOT NULL DEFAULT '',
  `day_of_week` int NOT NULL,
  `start_time` time NOT NULL,
  `duration_minutes` int NOT NULL,
  `capacity` int NOT NULL,
  `fee` decimal(12,0) NOT NULL DEFAULT '0',
  `lesson_fee` decimal(12,0) NOT NULL DEFAULT '0',
  `courts` int NOT NULL DEFAULT '1',
  `court_capacity` int NOT NULL DEFAULT '4',
  `payment_hours` int NOT NULL DEFAULT '24',
  `cancel_hours` int NOT NULL DEFAULT '12',
  `promotion_hours` int NOT NULL DEFAULT '3',
  `weeks_ahead` int NOT NULL DEFAULT '4',
  `active` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `club_id` (`club_id`),
  CONSTRAINT `recurrence_rules_ibfk_1` FOREIGN KEY (`club_id`) REFERENCES `clubs` (`id`),
  CONSTRAINT `recurrence_rules_chk_1` CHECK ((`day_of_week` between 1 and 7))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `registrations` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `event_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `status` varchar(20) NOT NULL,
  `payment_status` varchar(20) NOT NULL DEFAULT 'UNPAID',
  `amount` decimal(12,0) NOT NULL DEFAULT '0',
  `due_at` datetime DEFAULT NULL,
  `payer_name` varchar(60) DEFAULT NULL,
  `reported_amount` decimal(12,0) DEFAULT NULL,
  `paid_at` datetime DEFAULT NULL,
  `refunded_at` datetime DEFAULT NULL,
  `checked_by` bigint DEFAULT NULL,
  `attendance` varchar(20) NOT NULL DEFAULT 'UNCHECKED',
  `attendance_note` varchar(500) NOT NULL DEFAULT '',
  `lesson` tinyint(1) NOT NULL DEFAULT '0',
  `reminded_at` datetime DEFAULT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `event_id` (`event_id`,`user_id`),
  KEY `user_id` (`user_id`),
  KEY `checked_by` (`checked_by`),
  KEY `ix_registrations_wait` (`event_id`,`status`,`created_at`),
  CONSTRAINT `registrations_ibfk_1` FOREIGN KEY (`event_id`) REFERENCES `events` (`id`),
  CONSTRAINT `registrations_ibfk_2` FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`),
  CONSTRAINT `registrations_ibfk_3` FOREIGN KEY (`checked_by`) REFERENCES `app_users` (`id`),
  CONSTRAINT `registrations_chk_1` CHECK ((`status` in (_utf8mb4'CONFIRMED',_utf8mb4'WAITLIST',_utf8mb4'CANCELLED'))),
  CONSTRAINT `registrations_chk_2` CHECK ((`payment_status` in (_utf8mb4'UNPAID',_utf8mb4'REQUESTED',_utf8mb4'CONFIRMED',_utf8mb4'RECHECK',_utf8mb4'REFUND_DUE',_utf8mb4'REFUNDED'))),
  CONSTRAINT `registrations_chk_3` CHECK ((`attendance` in (_utf8mb4'UNCHECKED',_utf8mb4'PRESENT',_utf8mb4'ABSENT',_utf8mb4'NOSHOW')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `report_reviews` (
  `report_id` bigint NOT NULL,
  `category` varchar(30) NOT NULL,
  `summary` varchar(500) NOT NULL,
  `method` varchar(20) NOT NULL,
  `model` varchar(100) NOT NULL DEFAULT '',
  `source_fingerprint` varchar(64) NOT NULL,
  `error_message` varchar(250) NOT NULL DEFAULT '',
  `reviewed_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`report_id`),
  CONSTRAINT `report_reviews_ibfk_1` FOREIGN KEY (`report_id`) REFERENCES `reports` (`id`),
  CONSTRAINT `report_reviews_chk_1` CHECK ((`category` in (_utf8mb4'AD_SPAM',_utf8mb4'ABUSE',_utf8mb4'FRAUD_SUSPECT',_utf8mb4'OTHER'))),
  CONSTRAINT `report_reviews_chk_2` CHECK ((`method` in (_utf8mb4'RULES',_utf8mb4'GEMINI')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `reports` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `reporter_id` bigint NOT NULL,
  `target_type` varchar(20) NOT NULL,
  `target_id` bigint NOT NULL,
  `reason` varchar(1000) NOT NULL,
  `status` varchar(20) NOT NULL DEFAULT 'OPEN',
  `resolution` varchar(1000) NOT NULL DEFAULT '',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `reporter_id` (`reporter_id`),
  CONSTRAINT `reports_ibfk_1` FOREIGN KEY (`reporter_id`) REFERENCES `app_users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `social_accounts` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `provider` varchar(20) NOT NULL,
  `subject` varchar(190) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `provider` (`provider`,`subject`),
  UNIQUE KEY `ux_social_user_provider` (`user_id`,`provider`),
  CONSTRAINT `social_accounts_ibfk_1` FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `sport_profiles` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `sport` varchar(30) NOT NULL,
  `grade` varchar(5) DEFAULT NULL,
  `primary_position` varchar(40) NOT NULL DEFAULT '',
  `secondary_position` varchar(40) NOT NULL DEFAULT '',
  PRIMARY KEY (`id`),
  UNIQUE KEY `user_id` (`user_id`,`sport`),
  CONSTRAINT `sport_profiles_ibfk_1` FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`),
  CONSTRAINT `ck_profile_grade_sport` CHECK (((`sport` in (_utf8mb4'BADMINTON',_utf8mb4'TENNIS')) or (`grade` is null))),
  CONSTRAINT `ck_profile_grade_value` CHECK (((`grade` is null) or (`grade` in (_utf8mb4'A',_utf8mb4'B',_utf8mb4'C',_utf8mb4'D',_utf8mb4'E')))),
  CONSTRAINT `ck_profile_position_pair` CHECK (((`secondary_position` = _utf8mb4'') or ((`primary_position` <> _utf8mb4'') and (`secondary_position` <> `primary_position`)))),
  CONSTRAINT `ck_profile_position_sport` CHECK (((`sport` = _utf8mb4'FUTSAL') or ((`primary_position` = _utf8mb4'') and (`secondary_position` = _utf8mb4'')))),
  CONSTRAINT `ck_profile_position_value` CHECK (((`primary_position` in (_utf8mb4'',_utf8mb4'GK',_utf8mb4'FW',_utf8mb4'MF',_utf8mb4'DF')) and (`secondary_position` in (_utf8mb4'',_utf8mb4'GK',_utf8mb4'FW',_utf8mb4'MF',_utf8mb4'DF')))),
  CONSTRAINT `ck_profile_sport` CHECK ((`sport` in (_utf8mb4'BADMINTON',_utf8mb4'TENNIS',_utf8mb4'FUTSAL',_utf8mb4'RUNNING',_utf8mb4'BASKETBALL',_utf8mb4'VOLLEYBALL',_utf8mb4'OTHER')))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
CREATE TABLE IF NOT EXISTS `transfer_requests` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `club_id` bigint NOT NULL,
  `from_user_id` bigint NOT NULL,
  `to_user_id` bigint NOT NULL,
  `status` varchar(20) NOT NULL DEFAULT 'PENDING',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `club_id` (`club_id`),
  KEY `from_user_id` (`from_user_id`),
  KEY `to_user_id` (`to_user_id`),
  CONSTRAINT `transfer_requests_ibfk_1` FOREIGN KEY (`club_id`) REFERENCES `clubs` (`id`),
  CONSTRAINT `transfer_requests_ibfk_2` FOREIGN KEY (`from_user_id`) REFERENCES `app_users` (`id`),
  CONSTRAINT `transfer_requests_ibfk_3` FOREIGN KEY (`to_user_id`) REFERENCES `app_users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;



-- 기본 데이터: 서버가 동시 처리용 잠금에 쓰는 행
INSERT IGNORE INTO `operation_locks` VALUES ('ADMIN_BOOTSTRAP');
INSERT IGNORE INTO `operation_locks` VALUES ('DEMO_SEED');
INSERT IGNORE INTO `operation_locks` VALUES ('GLOBAL_NAMES');
INSERT IGNORE INTO `operation_locks` VALUES ('SOCIAL_LOGIN');

SET FOREIGN_KEY_CHECKS = 1;
