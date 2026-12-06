-- 클럽 게시판 글쓰기 권한(운영진이 관리)과 회원 성별(선택 입력, 클럽에는 비율만 공개)
ALTER TABLE clubs ADD COLUMN board_policy VARCHAR(20) NOT NULL DEFAULT 'STAFF';
ALTER TABLE clubs ADD CONSTRAINT ck_clubs_board_policy CHECK(board_policy IN ('STAFF','MEMBERS'));
ALTER TABLE app_users ADD COLUMN gender VARCHAR(10) NOT NULL DEFAULT '';
ALTER TABLE app_users ADD CONSTRAINT ck_app_users_gender CHECK(gender IN ('','MALE','FEMALE'));
