-- ============================================================
-- 1단계: DB와 접속 계정 만들기 (MySQL Workbench에서 root 연결로 한 번만 실행)
--   '여기에_비밀번호' 를 원하는 비밀번호로 바꾼 뒤 실행하세요.
--   같은 비밀번호를 서버 실행 시 DB_PASSWORD 환경 변수로 넣어 줍니다.
-- ============================================================
CREATE DATABASE IF NOT EXISTS clubmate DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS 'clubmate'@'localhost' IDENTIFIED BY '여기에_비밀번호';
GRANT ALL PRIVILEGES ON clubmate.* TO 'clubmate'@'localhost';
FLUSH PRIVILEGES;
