-- ============================================================
-- Workbench에서 데이터를 살펴볼 때 쓰는 조회 쿼리 모음 (읽기 전용)
-- ============================================================
USE clubmate;
-- 한글이 깨지지 않도록 접속 문자셋을 utf8mb4 로 맞춥니다 (터미널 mysql 은 latin1 이 기본일 수 있음).
SET NAMES utf8mb4;

-- 1. 클럽별 활동 멤버 수와 남녀 인원 (가입 전 공개되는 "멤버 구성"과 같은 계산)
SELECT c.name AS `클럽`, COUNT(*) AS `멤버`,
       SUM(u.gender='MALE') AS `남성`, SUM(u.gender='FEMALE') AS `여성`, SUM(u.gender='') AS `미입력`,
       c.board_policy AS `게시판_글쓰기`
FROM clubs c JOIN memberships m ON m.club_id=c.id AND m.status='ACTIVE'
JOIN app_users u ON u.id=m.user_id
GROUP BY c.id, c.name, c.board_policy;

-- 2. 다가오는 운동의 정원 · 확정 · 대기 인원
SELECT e.title AS `운동`, e.starts_at AS `시작`, e.capacity AS `정원`,
       COALESCE(SUM(r.status='CONFIRMED'),0) AS `확정`, COALESCE(SUM(r.status='WAITLIST'),0) AS `대기`
FROM events e LEFT JOIN registrations r ON r.event_id=e.id
WHERE e.starts_at > NOW() AND e.status='OPEN'
GROUP BY e.id ORDER BY e.starts_at;

-- 3. 입금 상태별 금액 (운영진의 입금 현황과 같은 기준)
SELECT r.payment_status AS `입금상태`, COUNT(*) AS `건수`, SUM(r.amount) AS `금액`
FROM registrations r WHERE r.status <> 'CANCELLED'
GROUP BY r.payment_status;

-- 4. 노쇼 · 불참 기록이 있는 회원
SELECT u.name AS `회원`, SUM(r.attendance='NOSHOW') AS `노쇼`, SUM(r.attendance='ABSENT') AS `불참`
FROM registrations r JOIN app_users u ON u.id=r.user_id
GROUP BY u.id HAVING `노쇼` > 0 OR `불참` > 0;

-- 5. 체육관 대관 신청 현황
SELECT g.name AS `체육관`, r.starts_at AS `시작`, r.courts AS `코트`, r.total_fee AS `금액`, r.status AS `상태`
FROM gym_rentals r JOIN gyms g ON g.id=r.gym_id ORDER BY r.starts_at DESC;
