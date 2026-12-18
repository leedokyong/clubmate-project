-- ============================================================
-- CLUBMATE: MySQL에 데이터가 잘 들어갔는지 확인하는 쿼리
-- Workbench에서 커서를 쿼리 위에 두고 Ctrl(⌘)+Enter 로 하나씩 실행하세요.
-- (⌘+Shift+Enter 는 전체 실행)
-- ============================================================
USE clubmate;
SET NAMES utf8mb4;

-- ① 테이블이 24개 있는지 (flyway_schema_history 가 있으면 25개)
SELECT COUNT(*) AS 테이블_수
FROM information_schema.tables
WHERE table_schema = 'clubmate';

-- ② 주요 테이블에 몇 행씩 들어 있는지 한눈에
SELECT 'app_users'        AS 테이블, COUNT(*) AS 행_수 FROM app_users
UNION ALL SELECT 'clubs',            COUNT(*) FROM clubs
UNION ALL SELECT 'memberships',      COUNT(*) FROM memberships
UNION ALL SELECT 'events',           COUNT(*) FROM events
UNION ALL SELECT 'registrations',    COUNT(*) FROM registrations
UNION ALL SELECT 'posts',            COUNT(*) FROM posts
UNION ALL SELECT 'comments',         COUNT(*) FROM comments
UNION ALL SELECT 'post_attachments', COUNT(*) FROM post_attachments
UNION ALL SELECT 'notifications',    COUNT(*) FROM notifications
UNION ALL SELECT 'audit_logs',       COUNT(*) FROM audit_logs;

-- ③ 클럽별 멤버 수와 남녀 구성 (화면의 "멤버 구성"과 같은 값)
SELECT c.name AS 클럽,
       COUNT(*) AS 멤버,
       SUM(u.gender = 'MALE')   AS 남성,
       SUM(u.gender = 'FEMALE') AS 여성,
       SUM(u.gender IS NULL OR u.gender = '') AS 미입력,
       c.board_policy AS 게시판_글쓰기
FROM clubs c
JOIN memberships m ON m.club_id = c.id AND m.status = 'ACTIVE'
JOIN app_users u   ON u.id = m.user_id
GROUP BY c.id, c.name, c.board_policy
ORDER BY c.id;

-- ④ 운동 일정과 참석 현황 (확정 / 대기 / 정원)
SELECT e.id, e.title AS 운동, e.starts_at AS 시작, e.status AS 상태,
       SUM(r.status = 'CONFIRMED') AS 확정,
       SUM(r.status = 'WAITLIST')  AS 대기,
       e.capacity AS 정원
FROM events e
LEFT JOIN registrations r ON r.event_id = e.id
GROUP BY e.id
ORDER BY e.starts_at DESC;

-- ⑤ 방금 화면에서 한 일이 들어왔는지: 최근 가입자 · 최근 게시글
SELECT id, name, email, created_at FROM app_users ORDER BY id DESC LIMIT 5;
SELECT p.id, c.name AS 클럽, p.type, p.title, p.created_at
FROM posts p JOIN clubs c ON c.id = p.club_id
ORDER BY p.id DESC LIMIT 5;

-- ⑥ 첨부파일 (게시글에 파일을 올린 뒤 확인). stored_name 은 서버에 저장된 UUID 이름
SELECT a.id, a.post_id, a.original_name AS 원래_이름, a.stored_name AS 저장_이름,
       a.size_bytes AS 크기, a.created_at
FROM post_attachments a ORDER BY a.id DESC LIMIT 10;

-- ⑦ 누가 무엇을 바꿨는지 (감사 기록)
SELECT l.created_at, u.name AS 누가, l.action AS 무엇을, l.target AS 대상, l.details AS 내용
FROM audit_logs l LEFT JOIN app_users u ON u.id = l.actor_id
ORDER BY l.id DESC LIMIT 10;
