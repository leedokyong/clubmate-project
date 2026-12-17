# database — CLUBMATE 테이블은 MySQL에서 관리합니다

서버(Spring)는 **테이블을 만들지 않습니다.** MySQL에 미리 만들어 둔 테이블에 접속해서 데이터를 읽고 쓰기만 합니다.
테이블을 만들고 바꾸는 일은 이 폴더의 SQL로 MySQL Workbench에서 합니다.

```
MySQL Workbench ── schema.sql 실행 ──▶ MySQL (clubmate DB, 테이블 24개)
                                          ▲   │
                         INSERT/UPDATE    │   │  SELECT
                                          │   ▼
                                  Spring 서버 (repository/Db.java)
```

| 파일 | 언제 쓰나 |
|---|---|
| `00_create_database_and_user.sql` | 처음 한 번. root로 접속해 `clubmate` DB와 `clubmate` 계정을 만듭니다. |
| `schema.sql` | **테이블의 원본.** 빈 DB에 테이블 24개와 기본 행을 만듭니다. (CREATE TABLE) |
| `data_demo.sql` | 시연용 데이터 264행. 클럽 3개 · 회원 28명 · 운동 · 입금 · 출석 · 게시판 · 체육관 대관. (INSERT) |
| `sample_queries.sql` | 클럽별 멤버 · 남녀 수, 운동 정원, 입금 현황, 노쇼, 대관 현황 조회 예시입니다. (SELECT) |
| `export-schema.sh` | MySQL에서 테이블을 바꾼 뒤 `schema.sql`을 다시 뽑습니다. |

### 전체 DB 구문 한눈에 보기

| 위치 | 내용 |
|---|---|
| `database/00_create_database_and_user.sql` | DB · 계정 만들기 (`CREATE DATABASE`, `CREATE USER`, `GRANT`) |
| `database/schema.sql` | 지금의 전체 테이블 구조 (`CREATE TABLE` 24개, 인덱스 · FK · CHECK 포함) |
| `database/data_demo.sql` | 시연 데이터 (`INSERT`) |
| `database/sample_queries.sql` | 조회 예시 (`SELECT … GROUP BY`) |
| `src/test/resources/db/migration/V1~V10` | 테이블이 만들어진 **변경 이력** (V1 기본 테이블 → V9 게시판 권한 · 성별 → V10 게시글 첨부파일). 자동 테스트도 이 파일로 테이블을 만듭니다. |
| `src/main/java/kr/clubmate/service/*.java` | 서버가 실행하는 SQL(`SELECT … FOR UPDATE` 등)은 각 서비스 클래스 안에 있습니다. |

### 시연 데이터 넣는 방법 두 가지

- **Workbench로 넣기**: `schema.sql` 다음에 `data_demo.sql`을 실행합니다. 서버를 켜기 전에도 데이터가 보입니다. 날짜는 모두 `CURDATE()` 기준 식(예: `TIMESTAMP(CURDATE() + INTERVAL 1 DAY, '20:00:00')`)이라 **언제 실행해도 다가오는 운동과 지난 운동이 함께** 보입니다. 파일 첫머리의 `SET NAMES utf8mb4`로 터미널에서 실행해도 한글이 깨지지 않습니다.
- **서버로 넣기**: 테이블만 만든 상태에서 `demo` 프로필로 서버를 켜면 같은 데이터가 **오늘 날짜 기준**으로 자동으로 들어갑니다.
- 시연 계정 비밀번호는 모두 `Clubmate123!` 입니다. `data_demo.sql`은 이미 데이터가 있는 DB에 실행하면 id가 겹쳐 오류가 나니, 빈 테이블에서만 실행하세요.

## 처음 세팅 (팀원 컴퓨터에서도 같은 순서)

1. Workbench에서 **root**로 연결 → `00_create_database_and_user.sql` 열기 → 비밀번호를 바꾸고 실행(⚡).
2. 같은 연결에서 `schema.sql` 실행 → SCHEMAS 새로고침하면 `clubmate`에 테이블이 보입니다. (데이터까지 바로 보고 싶으면 이어서 `data_demo.sql` 실행)
3. 서버 실행 (IntelliJ 실행 설정의 환경 변수, 또는 터미널):
   ```bash
   DB_USERNAME=clubmate DB_PASSWORD=정한_비밀번호 ./mvnw spring-boot:run -Dspring-boot.run.profiles=demo
   ```
   - `demo` 프로필이면 시연용 계정 · 클럽이 MySQL에 들어갑니다.
   - 2번을 빼먹으면 서버가 켜지지 않고 "MySQL Workbench에서 database/schema.sql 을 실행한 뒤…" 라는 안내를 띄웁니다. (`config/MySqlSchemaCheck.java`)

## 테이블을 바꾸고 싶을 때

1. Workbench에서 `ALTER TABLE …`로 MySQL 테이블을 바꿉니다.
2. `schema.sql`을 다시 뽑습니다. 이 파일을 공유하면 팀원도 같은 구조가 됩니다.
   ```bash
   DB_PASSWORD=비밀번호 ./database/export-schema.sh
   ```
3. 자동 테스트도 같은 구조로 돌도록, 같은 `ALTER` 문을 `src/test/resources/db/migration/V10__설명.sql`로 추가합니다.
   - 테스트는 MySQL 대신 메모리 DB(H2)를 쓰고, 그 폴더의 `V1~V10` 파일로 매번 테이블을 새로 만듭니다.
   - 이미 있는 V 파일은 고치지 말고 다음 번호로 새로 추가하세요.

## 데이터를 Workbench에서 직접 고쳐도 되나요?

됩니다. 서버는 매번 MySQL에서 읽기 때문에 Workbench에서 바꾼 값이 화면에 바로 보입니다.
다만 상태값(예: `status`, `payment_status`)은 정해진 값만 들어가도록 `CHECK` 제약이 걸려 있어서, 잘못된 값은 MySQL이 거부합니다.
