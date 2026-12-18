CREATE TABLE `app_users` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(60) NOT NULL,
  `email` varchar(190) NOT NULL,
  `password_hash` varchar(255) NOT NULL,
  `region` varchar(100) NOT NULL DEFAULT '',
  `bio` varchar(1000) NOT NULL DEFAULT '',
  `platform_admin` tinyint(1) NOT NULL DEFAULT '0',
  `enabled` tinyint(1) NOT NULL DEFAULT '1',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `gender` varchar(10) NOT NULL DEFAULT '',
  PRIMARY KEY (`id`)
);

CREATE TABLE `assignments` (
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
  FOREIGN KEY (`event_id`) REFERENCES `events` (`id`),
  FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`)
);

CREATE TABLE `audit_logs` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `club_id` bigint DEFAULT NULL,
  `actor_id` bigint NOT NULL,
  `action` varchar(60) NOT NULL,
  `target` varchar(120) NOT NULL,
  `details` varchar(2000) NOT NULL DEFAULT '',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  FOREIGN KEY (`club_id`) REFERENCES `clubs` (`id`),
  FOREIGN KEY (`actor_id`) REFERENCES `app_users` (`id`)
);

CREATE TABLE `clubs` (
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
  `board_policy` varchar(20) NOT NULL DEFAULT 'STAFF',
  PRIMARY KEY (`id`)
);

CREATE TABLE `comments` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `post_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `body` varchar(2000) NOT NULL,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  FOREIGN KEY (`post_id`) REFERENCES `posts` (`id`),
  FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`)
);

CREATE TABLE `equipment_products` (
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
  PRIMARY KEY (`id`)
);

CREATE TABLE `event_spaces` (
  `event_id` bigint NOT NULL,
  `space_no` int NOT NULL,
  `label` varchar(80) NOT NULL,
  `capacity` int NOT NULL,
  PRIMARY KEY (`event_id`,`space_no`),
  FOREIGN KEY (`event_id`) REFERENCES `events` (`id`)
);

CREATE TABLE `events` (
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
  FOREIGN KEY (`club_id`) REFERENCES `clubs` (`id`),
  FOREIGN KEY (`recurrence_id`) REFERENCES `recurrence_rules` (`id`)
);

CREATE TABLE `gym_operators` (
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
  FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`),
  FOREIGN KEY (`reviewed_by`) REFERENCES `app_users` (`id`)
);

CREATE TABLE `gym_rentals` (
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
  FOREIGN KEY (`gym_id`) REFERENCES `gyms` (`id`),
  FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`)
);

CREATE TABLE `gyms` (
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
  FOREIGN KEY (`operator_id`) REFERENCES `gym_operators` (`id`)
);

CREATE TABLE `membership_periods` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `club_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `role` varchar(20) NOT NULL,
  `joined_at` datetime NOT NULL,
  `left_at` datetime DEFAULT NULL,
  `end_reason` varchar(20) DEFAULT NULL,
  PRIMARY KEY (`id`),
  FOREIGN KEY (`club_id`) REFERENCES `clubs` (`id`),
  FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`)
);

CREATE TABLE `memberships` (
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
  FOREIGN KEY (`club_id`) REFERENCES `clubs` (`id`),
  FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`)
);

CREATE TABLE `notifications` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `type` varchar(40) NOT NULL,
  `title` varchar(150) NOT NULL,
  `body` varchar(1000) NOT NULL,
  `link` varchar(250) NOT NULL DEFAULT '',
  `is_read` tinyint(1) NOT NULL DEFAULT '0',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`)
);

CREATE TABLE `operation_locks` (
  `lock_key` varchar(64) NOT NULL,
  PRIMARY KEY (`lock_key`)
);

CREATE TABLE `post_attachments` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `post_id` bigint NOT NULL,
  `original_name` varchar(255) NOT NULL,
  `stored_name` varchar(100) NOT NULL,
  `content_type` varchar(100) NOT NULL,
  `size_bytes` bigint NOT NULL,
  `uploaded_by` bigint NOT NULL,
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  FOREIGN KEY (`post_id`) REFERENCES `posts` (`id`),
  FOREIGN KEY (`uploaded_by`) REFERENCES `app_users` (`id`)
);

CREATE TABLE `posts` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `club_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `type` varchar(20) NOT NULL DEFAULT 'GENERAL',
  `title` varchar(150) NOT NULL,
  `body` text NOT NULL,
  `deleted` tinyint(1) NOT NULL DEFAULT '0',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  FOREIGN KEY (`club_id`) REFERENCES `clubs` (`id`),
  FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`)
);

CREATE TABLE `recurrence_rules` (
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
  FOREIGN KEY (`club_id`) REFERENCES `clubs` (`id`)
);

CREATE TABLE `registrations` (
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
  FOREIGN KEY (`event_id`) REFERENCES `events` (`id`),
  FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`),
  FOREIGN KEY (`checked_by`) REFERENCES `app_users` (`id`)
);

CREATE TABLE `report_reviews` (
  `report_id` bigint NOT NULL,
  `category` varchar(30) NOT NULL,
  `summary` varchar(500) NOT NULL,
  `method` varchar(20) NOT NULL,
  `model` varchar(100) NOT NULL DEFAULT '',
  `source_fingerprint` varchar(64) NOT NULL,
  `error_message` varchar(250) NOT NULL DEFAULT '',
  `reviewed_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`report_id`),
  FOREIGN KEY (`report_id`) REFERENCES `reports` (`id`)
);

CREATE TABLE `reports` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `reporter_id` bigint NOT NULL,
  `target_type` varchar(20) NOT NULL,
  `target_id` bigint NOT NULL,
  `reason` varchar(1000) NOT NULL,
  `status` varchar(20) NOT NULL DEFAULT 'OPEN',
  `resolution` varchar(1000) NOT NULL DEFAULT '',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  FOREIGN KEY (`reporter_id`) REFERENCES `app_users` (`id`)
);

CREATE TABLE `social_accounts` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `provider` varchar(20) NOT NULL,
  `subject` varchar(190) NOT NULL,
  PRIMARY KEY (`id`),
  FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`)
);

CREATE TABLE `sport_profiles` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `sport` varchar(30) NOT NULL,
  `grade` varchar(5) DEFAULT NULL,
  `primary_position` varchar(40) NOT NULL DEFAULT '',
  `secondary_position` varchar(40) NOT NULL DEFAULT '',
  PRIMARY KEY (`id`),
  FOREIGN KEY (`user_id`) REFERENCES `app_users` (`id`)
);

CREATE TABLE `transfer_requests` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `club_id` bigint NOT NULL,
  `from_user_id` bigint NOT NULL,
  `to_user_id` bigint NOT NULL,
  `status` varchar(20) NOT NULL DEFAULT 'PENDING',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  FOREIGN KEY (`club_id`) REFERENCES `clubs` (`id`),
  FOREIGN KEY (`from_user_id`) REFERENCES `app_users` (`id`),
  FOREIGN KEY (`to_user_id`) REFERENCES `app_users` (`id`)
);
