# CLUBMATE 구조

이 문서는 현재 저장소에 구현된 동작을 설명합니다. 실행 방법과 실서비스 준비 범위는 [README.md](../README.md)를 참고하세요.

## 구성과 도메인

```mermaid
flowchart LR
    Browser["한국어 HTML / CSS / JavaScript"] -->|"세션 쿠키 + CSRF"| Spring["Spring Boot 4.1.2 / Java 21"]
    Spring --> Controllers["Auth · Club · Event · Match Controller"]
    Controllers --> Access["Access: 사용자·클럽 권한"]
    Controllers --> Services["EventService · MatchService · MatchPlanner"]
    Services --> DB["Db / Spring JDBC"]
    Controllers --> DB
    Services --> Activity["Activity: 알림·감사 로그"]
    Activity --> DB
    DB --> MySQL["MySQL 8.4 / Flyway"]
    Jobs["서버 스케줄러 / Asia-Seoul"] --> Services
    Spring --> OAuth["선택: 카카오·네이버 OAuth"]
    Browser --> Maps["선택: 카카오 지도 SDK"]
```

Spring JDBC의 SQL과 `Map<String,Object>`를 사용합니다. JPA 엔티티나 별도의 프런트 빌드 서버는 없습니다. DB의 `snake_case` 컬럼 이름을 JSON에도 사용하며, 날짜·시간은 기본적으로 시간대 오프셋 없는 ISO 로컬 문자열입니다. 앱의 기준 시간은 `Asia/Seoul`이고, MySQL도 같은 기준으로 운영해야 합니다. 원화 금액은 소수점 없는 `DECIMAL`입니다.

| 구성 | 책임 |
|---|---|
| `SecurityConfig`, `AuthController`, `SocialUserService` | 세션 로그인, BCrypt 암호화, CSRF, 선택적 소셜 로그인·연결·해제 |
| `ClubController` → `ClubService` | 클럽·회원·역할·양도·게시판 권한 |
| `BoardController` → `BoardService` | 게시글·댓글·첨부파일 |
| `AdminController` → `AdminService` | 신고·전체 관리자·알림 |
| `EventService`, `EventController` | 일정·참석·대기·취소·입금·환불·정기 일정·월별 재무 |
| `MatchService` | 개인 기록·급수·포지션, 배정 생성·수동 수정의 권한·정원 검증 |
| `MatchPlanner` | 급수·경기·휴식·레슨·풋살 포지션을 고려한 결정적 라운드 배정 |
| `ScheduleJobs` | 정기 일정 보충, 미입금 리마인드 |
| `FinanceExport` | 사용자 문자를 수식으로 해석하지 않는 Office Open XML 엑셀 생성 |
| `Db`, `Access`, `Activity` | SQL 조회·변경, 권한 확인, 사이트 알림·감사 로그 |
| `AdminBootstrap`, `DemoData` | 환경변수로 최초 관리자 생성 / demo 프로필에서만 시연 데이터 생성 |

## 권한

로그인한 회원은 마이페이지에서 카카오·네이버 계정을 명시적으로 연결할 수 있습니다. 연결 요청은 세션에 대상 회원·공급자·5분 만료 시각을 보관하고 OAuth 왕복 후 본인 소유를 확인해 적용합니다. 다른 회원에게 연결된 소셜 계정은 연결할 수 없고, 소셜 전용 계정의 마지막 로그인 수단 해제는 막습니다. 공급자의 이메일이 같아도 계정을 자동 병합하지 않습니다. 연결·해제는 감사 로그에 남습니다. OAuth 콜백은 설정한 `BASE_URL`에 `/login/oauth2/code/{registrationId}`를 붙여 생성합니다.

`platform_admin`은 서비스 전체 제재 권한이고, `memberships.role`은 클럽마다 달라지는 운영 권한입니다.

| 작업 | 일반회원 | 부운영진 `STAFF` | 클럽 관리자 `OWNER` | 전체 관리자 |
|---|---|---|---|---|
| 공개 클럽 검색·소개 보기 | 비로그인도 가능 | 가능 | 가능 | 가능 |
| 가입 후 운동 신청·내 기록·게시판 | 가능 | 가능 | 가능 | 해당 클럽 회원일 때 |
| 해당 클럽 입금·출석·회원 급수·배정·월별 엑셀 | 불가 | 가능 | 가능 | 해당 클럽 운영진일 때 |
| 가입 처리·일반회원 방출·공지 등록 | 불가 | 가능 | 가능 | 해당 클럽 운영진일 때 |
| 부운영진 지정·해제·계좌 설정·관리자 양도 | 불가 | 불가 | 가능 | 해당 클럽 관리자일 때 |
| 서비스 전체 게시글·댓글 제재, 클럽·회원 제재, 신고 종결 | 불가 | 불가 | 불가 | 가능 |

클럽 생성자가 첫 `OWNER`가 됩니다. 앱은 클럽 행을 잠그고 양도를 처리하여 관리자가 한 명인 상태를 유지합니다. 양도는 대상 회원의 수락이 필요하고 기존 관리자는 일반회원으로 바뀝니다. 관리자는 양도 전에 탈퇴할 수 없습니다. 부운영진을 방출하려면 관리자가 먼저 부운영진 권한을 해제해야 합니다.

일반회원의 운동 상세 응답에는 다른 사람의 금융 필드가 없습니다. 본인 입금 내역은 `mine`, 운영진에게는 `registrations` 전체에 반환합니다. 운동 상세의 계좌는 운영진 또는 해당 운동 참석 확정 회원에게만 반환합니다. 클럽 상세 계좌는 해당 클럽의 활동 중인 회원에게 공개됩니다. 비공개·제재 클럽은 비회원에게 기본 식별 정보만 제공합니다.

## 상태와 일관성

### 클럽·가입·소속 이력

- 클럽: `ACTIVE`, `SUSPENDED`, `CLOSED`.
- 클럽 노출: `PUBLIC`, `PRIVATE`. 가입 정책: `OPEN`, `APPROVAL`. 노출과 가입 승인은 독립 설정입니다.
- 현재 가입 상태: `PENDING`, `ACTIVE`, `REJECTED`, `EXPELLED`, `LEFT`.
- `memberships`는 클럽·회원당 현재 상태 한 행이고, `membership_periods`는 실제 가입 기간을 별도 보존합니다. 탈퇴·방출 후 재가입해도 과거 소속 기간을 개인 기록에서 볼 수 있습니다.
- 방출 상태에서는 재가입이 제한됩니다. 제한 해제 후 다시 가입 절차를 거칩니다.

### 운동·참석·출석

```mermaid
stateDiagram-v2
    [*] --> WAITLIST: 정원 초과 또는 선행 대기자 존재
    [*] --> CONFIRMED: 정원 이내 신청
    WAITLIST --> CONFIRMED: 빈자리 + 승급 마감 전 + FIFO
    WAITLIST --> CANCELLED: 신청 취소·운동 취소·탈퇴·방출
    CONFIRMED --> CANCELLED: 마감 전 취소·운동 취소·탈퇴·방출
```

운동 상태는 `OPEN` → `CANCELLED` 또는 `COMPLETED`입니다. 완료는 종료 시각 이후에만 가능합니다. 신청 상태와 실제 출석 상태는 분리됩니다. 출석은 `UNCHECKED`, `PRESENT`, `ABSENT`, `NOSHOW`이며 노쇼는 운동 종료 후 사유와 함께 기록합니다. 취소·불참·노쇼가 된 회원은 현장 배치에서 제거됩니다.

신청·취소·승급·입금 변경은 `READ_COMMITTED` 트랜잭션 안에서 클럽을 먼저, 해당 `events` 행을 다음으로 `FOR UPDATE`로 잠급니다. 여러 클럽·운동을 처리하면 ID 오름차순을 사용하고, 권한·정원·입금 상태는 잠금 후 다시 조회합니다. 정원 확인과 신청 변경을 같은 잠금 안에서 처리하므로 마지막 자리를 동시에 신청해도 정원을 초과하지 않도록 합니다. 대기 순서는 `created_at`, `id` 순입니다. 대기자 자동 확정 마감 뒤 새 신청자가 기존 대기자를 앞지르지 않습니다. 정지·비활성 회원은 승급 대상에서 제외됩니다.

승급 회원의 납부 기한은 승급 시각부터 `payment_hours`를 새로 부여하되 운동 시작을 넘지 않게 합니다. 기한 초과만으로 자동 참석 취소하지 않습니다. 신청자가 있는 운동은 요금 변경을 막고, 정원은 확정 인원 아래로 줄일 수 없습니다. 종목·코트 수·코트 정원을 바꾸면 기존 배정을 초기화하고 회원에게 변경 알림을 남깁니다.

### 입금·환불

```mermaid
stateDiagram-v2
    [*] --> UNPAID
    UNPAID --> REQUESTED: 회원의 이체 신고
    REQUESTED --> CONFIRMED: 운영진 통장 확인
    UNPAID --> CONFIRMED: 운영진 직접 확인
    REQUESTED --> RECHECK: 금액·내역 재확인
    CONFIRMED --> RECHECK: 잘못된 확인 정정
    RECHECK --> REQUESTED: 회원 정정 신고
    CONFIRMED --> REFUND_DUE: 참석·운동 취소
    REQUESTED --> REFUND_DUE: 취소 건의 실제 입금 확인
    REFUND_DUE --> REFUNDED: 운영진 실제 반환 후 기록
```

참가비는 신청 당시 `fee + lesson_fee`를 `registrations.amount`에 저장합니다. 계좌도 운동 생성 당시 값으로 저장하여 클럽 계좌가 바뀌어도 기존 운동의 안내 계좌가 조용히 바뀌지 않습니다. 참가비 또는 레슨 추가비가 있는 운동·정기 규칙은 은행·계좌번호·예금주가 모두 있어야 등록할 수 있습니다.

회원의 신고는 돈이 들어왔다는 증거가 아니므로 자동 확인하지 않습니다. 운영진이 확인 버튼을 누른 시각을 `paid_at`, 실제 반환 후 환불 완료 버튼을 누른 시각을 `refunded_at`에 기록합니다. 이는 은행 거래 시각을 자동 수집한 값이 아닙니다. 취소 시 `REQUESTED`는 유지하여 이체 주장을 잃지 않게 하고, 운영진이 확인하면 `REFUND_DUE`로 전환합니다.

현재는 전액 납부·전액 환불만 지원합니다. 금액 불일치 확인은 차단하고, 정정·추가 이체가 필요한 건은 운영진이 회원과 확인해야 합니다. 일부 금액만 받은 상태를 매출로 확정하거나 일부만 환불하는 별도 원장은 없습니다.

월별 조회는 다음과 같습니다.

| 기준 | 입금 확인액 | 환불 완료액 | 청구 예정·미확인액 |
|---|---|---|---|
| `payment` | `paid_at`이 선택월인 수입 | `refunded_at`이 선택월인 반환 | 운동 시작월 기준 현재 내역 |
| `event` | 해당월 운동의 전체 확인 수입 | 해당월 운동의 전체 완료 환불 | 해당월 운동 기준 현재 내역 |

입금 후 다음 달 환불해도 원 입금월의 수입을 지우지 않습니다. `period_received`, `period_refunded`가 조회기간 기여액이며 엑셀에도 별도 열로 내보냅니다. 선택월 입금 중 현재 환불 대기인 금액은 `refund_due`에 표시합니다. 이는 은행 자동 대사나 회계 장부를 대체하는 기능이 아닙니다.

### 정기 일정·알림

정기 규칙은 요일(월=1, 일=7), 로컬 시작 시각, 지속 시간, 정원·요금·공간, 각 마감 시간, 생성 주 수를 가집니다. 규칙 행을 잠그고 `(recurrence_id, starts_at)`의 유일 조건으로 중복 생성을 막습니다. 등록·재개 시 즉시 생성하고, 한국시간 매시간 10분에 부족한 일정을 보충합니다. 중지 시 이미 생성된 일정은 유지합니다. 정지 클럽이나 계좌가 비어 있는 유료 규칙은 새 일정을 만들지 않습니다.

10분마다 미입금 리마인드를 검사합니다. `CONFIRMED` 참석 중 입금 상태 `UNPAID`·`RECHECK`, 양수 참가비, 기한 24시간 이내인 건만 대상으로 삼고 `reminded_at`으로 24시간 안의 반복 안내를 막습니다. 이미 `REQUESTED`인 회원은 독촉하지 않습니다. 작업은 서버 실행 시간에 의존하며 `SCHEDULING_ENABLED=false`로 예약 작업을 비활성화할 수 있습니다.

모든 알림은 `notifications`의 사이트 내 알림입니다. 가입, 참석·승급, 이체 신고·확인, 공지·일정 변경, 제재·신고 결과 등에서 생성됩니다. 외부 메시지 발송이나 실시간 푸시 서버는 없습니다.

클럽 생성·수정 화면에서는 지도 키가 있을 때 카카오 JavaScript SDK의 장소 키워드 검색을 사용합니다. 결과 선택 시 장소명·주소·좌표를 채우고 클럽에 저장하며, 키가 없으면 직접 입력합니다. 실제 키를 사용한 장소 검색과 OAuth 왕복은 별도 검증이 필요합니다.

## 급수·포지션·배정

- 종목: `BADMINTON`, `FUTSAL`, `TENNIS`, `BASKETBALL`, `RUNNING`, `VOLLEYBALL`, `OTHER`.
- 급수: `A`~`E`, 미설정 가능. 클럽 공식 급수 > 본인 종목별 급수 순으로 적용합니다.
- 풋살 포지션: `GK`, `FW`, `MF`, `DF`. 주·보조 포지션은 서로 달라야 합니다.
- 배정 입력은 참석 확정·활동 중인 클럽 회원 중 `PRESENT` 또는 `UNCHECKED`인 사람입니다. 대기·취소·불참·노쇼·비활성 회원은 제외합니다.
- `BALANCED`는 팀 간 급수 균형을, `SIMILAR`는 유사 급수 그룹을 우선합니다. 배드민턴은 복식 4명, 풋살은 양 팀 합계 10명입니다. 다른 종목은 `court_capacity`를 사용합니다.
- 레슨은 레슨 그룹과 공간을 따로 사용하고, 수용 인원을 넘으면 휴식합니다. 경기·휴식 횟수와 파트너·상대 중복을 고려해 최대 12라운드를 만듭니다. 참가 규모에 따라 모든 조건을 동시에 충족할 수 없으므로 수동 조정이 가능합니다.
- 자동 생성은 해당 운동의 기존 배정을 교체합니다. 수동 수정도 라운드당 한 사람 한 배치, 공간별 정원과 양 팀·골키퍼 슬롯을 검사합니다.

## 주요 API

`POST` · `PUT` · `DELETE` 요청에는 `/api/csrf`에서 받은 토큰을 응답의 `headerName`에 맞춰 전달합니다. 로그인·로그아웃 후 토큰을 새로 읽습니다. 이메일 로그인만 폼 인코딩이며 그 외 입력은 JSON입니다. 오류는 HTTP 상태와 `{ "message": "한국어 설명" }` 형태입니다. 조회는 GET, 생성은 POST, 수정은 PUT, 삭제·탈퇴·취소는 DELETE입니다.

| 기능 | 메서드·경로 |
|---|---|
| 초기 상태·CSRF | `GET /api/bootstrap`, `GET /api/csrf` |
| 가입·로그인·로그아웃 | `POST /api/auth/register`, `/api/auth/login`, `/api/auth/logout` |
| 소셜 연결 조회·연결·해제 | `GET /api/profile/links`, `POST /api/profile/links/{provider}`, `DELETE /api/profile/links/{provider}` |
| 클럽 검색·상세·생성 | `GET /api/clubs?search=&sport=&region=`, `GET /api/clubs/{id}`, `POST /api/clubs` |
| 클럽 가입·탈퇴 | `POST /api/clubs/{id}/join`, `DELETE /api/clubs/{id}/membership` |
| 회원 승인·권한·방출 | `PUT /api/clubs/{id}/members/{userId}` |
| 클럽 설정·삭제·급수 | `PUT /api/clubs/{id}`, `DELETE /api/clubs/{id}`, `PUT /api/clubs/{id}/members/{userId}/skill` |
| 관리자 양도 | `GET /api/clubs/{id}/transfers`, `POST /api/clubs/{id}/transfers`, `PUT /api/clubs/{id}/transfers/{requestId}` |
| 운동 목록·상세·등록 | `GET /api/events?clubId=`, `GET /api/events/{id}`, `POST /api/clubs/{id}/events` |
| 운동 변경·종료 | `PUT /api/events/{id}`, `POST /api/events/{id}/close` |
| 참석 신청·취소·이체 신고 | `POST /api/events/{id}/join`, `DELETE /api/events/{id}/join`, `POST /api/events/{id}/report-payment` |
| 입금·환불·출석 처리 | `PUT /api/events/{id}/registrations/{userId}` |
| 정기 일정 | `GET /api/clubs/{id}/recurrences`, `POST /api/clubs/{id}/recurrences`, `PUT /api/clubs/{id}/recurrences/{ruleId}` |
| 자동 배정·수동 이동 | `POST /api/events/{id}/assign`, `PUT /api/events/{id}/assignments` |
| 월별 현황·엑셀 | `GET /api/clubs/{id}/finance?month=2026-11&basis=payment`, 동일 경로의 `finance.xlsx` |
| 개인 정보·종목 프로필 | `GET /api/profile`, `PUT /api/profile`, `PUT /api/profile/sports` |
| 공지·게시판·댓글 | `POST /api/clubs/{id}/posts`, `GET /api/posts/{id}`, `POST /api/posts/{id}/comments` |
| 게시글·댓글 삭제 | `DELETE /api/posts/{id}`, `DELETE /api/comments/{id}` |
| 첨부파일 올리기·받기 | `POST /api/posts/{id}/attachments` (multipart `file`), `GET /api/attachments/{id}` |
| 알림·감사 로그 | `GET /api/notifications`, `PUT /api/notifications/read`, `GET /api/clubs/{id}/audit` |
| 신고·전체 관리자 | `POST /api/reports`, `GET /api/admin`, `POST /api/admin/action` |

정기 규칙 생성 예시는 다음과 같습니다. 클럽 계좌 등록과 운영진 로그인이 선행되어야 합니다.

```json
{
  "title": "매주 화요일 저녁 배드민턴",
  "sport": "BADMINTON",
  "location": "마포 생활체육관",
  "day_of_week": 2,
  "start_time": "20:00",
  "duration_minutes": 120,
  "capacity": 20,
  "fee": 8000,
  "lesson_fee": 12000,
  "courts": 3,
  "court_capacity": 4,
  "payment_hours": 24,
  "cancel_hours": 12,
  "promotion_hours": 3,
  "weeks_ahead": 4
}
```

회원 관리 `action`은 `APPROVE`, `REJECT`, `PROMOTE`, `DEMOTE`, `EXPEL`, `UNBAN`이고 방출은 사유가 필요합니다. 입금·출석 처리 `action`은 `CONFIRM_PAYMENT`, `RECHECK`, `REFUNDED`, `ATTENDANCE`입니다. 재확인·환불 완료에는 `note`, 노쇼에는 `attendance: "NOSHOW"`와 `note`가 필요합니다. 자동 배정은 `{ "rounds": 4, "mode": "BALANCED" }`를 받습니다. 요청별 자세한 검증 조건은 각 서비스 메서드와 테스트가 기준입니다.

## ER 구조

```mermaid
erDiagram
    app_users ||--o{ social_accounts : "로그인 공급자"
    app_users ||--o{ memberships : "현재 가입"
    clubs ||--o{ memberships : "현재 회원"
    app_users ||--o{ membership_periods : "소속 기간"
    clubs ||--o{ membership_periods : "소속 이력"
    app_users ||--o{ sport_profiles : "종목별 자기 프로필"
    clubs ||--o{ recurrence_rules : "정기 규칙"
    clubs ||--o{ events : "운동 일정"
    recurrence_rules o|--o{ events : "선택적 생성 원본"
    events ||--o{ registrations : "참석 신청"
    app_users ||--o{ registrations : "참석·입금"
    events ||--o{ assignments : "라운드 배치"
    app_users ||--o{ assignments : "배치 대상"
    app_users ||--o{ notifications : "사이트 알림"
    clubs ||--o{ posts : "게시판"
    app_users ||--o{ posts : "작성"
    posts ||--o{ comments : "댓글"
    app_users ||--o{ comments : "작성"
    app_users ||--o{ reports : "신고 접수"
    clubs o|--o{ audit_logs : "클럽 또는 서비스 조치"
    app_users ||--o{ audit_logs : "처리자"
    clubs ||--o{ transfer_requests : "관리자 양도"
    app_users ||--o{ transfer_requests : "요청자·수락자"

    app_users {
        bigint id PK
        string email UK
        string password_hash
        boolean platform_admin
        boolean enabled
    }
    social_accounts {
        bigint id PK
        bigint user_id FK
        string provider
        string subject
    }
    clubs {
        bigint id PK
        string sport
        string visibility
        string join_policy
        string status
        string bank_account
    }
    memberships {
        bigint id PK
        bigint club_id FK
        bigint user_id FK
        string role
        string status
        string skill_grade
    }
    membership_periods {
        bigint id PK
        bigint club_id FK
        bigint user_id FK
        datetime joined_at
        datetime left_at
        string end_reason
    }
    sport_profiles {
        bigint id PK
        bigint user_id FK
        string sport
        string grade
        string primary_position
        string secondary_position
    }
    recurrence_rules {
        bigint id PK
        bigint club_id FK
        int day_of_week
        time start_time
        int weeks_ahead
        boolean active
    }
    events {
        bigint id PK
        bigint club_id FK
        bigint recurrence_id FK
        datetime starts_at
        datetime ends_at
        int capacity
        decimal fee
        string status
    }
    registrations {
        bigint id PK
        bigint event_id FK
        bigint user_id FK
        string status
        string payment_status
        decimal amount
        datetime paid_at
        datetime refunded_at
        string attendance
        boolean lesson
    }
    assignments {
        bigint id PK
        bigint event_id FK
        bigint user_id FK
        int round_no
        string category
        string resource_label
        string side
    }
    notifications {
        bigint id PK
        bigint user_id FK
        string type
        boolean is_read
    }
    posts {
        bigint id PK
        bigint club_id FK
        bigint user_id FK
        string type
        boolean deleted
    }
    comments {
        bigint id PK
        bigint post_id FK
        bigint user_id FK
        boolean deleted
    }
    reports {
        bigint id PK
        bigint reporter_id FK
        string target_type
        bigint target_id
        string status
    }
    audit_logs {
        bigint id PK
        bigint club_id FK
        bigint actor_id FK
        string action
        string target
    }
    transfer_requests {
        bigint id PK
        bigint club_id FK
        bigint from_user_id FK
        bigint to_user_id FK
        string status
    }
```

중요한 유일 조건은 `(provider, subject)`, `(club_id, user_id)`, `(user_id, sport)`, `(recurrence_id, starts_at)`, `(event_id, user_id)`, `(event_id, round_no, user_id)`입니다. 신고 대상 `target_type + target_id`는 여러 테이블을 가리키므로 단일 DB 외래키 대신 API에서 대상 존재와 열람 권한을 검사합니다. 게시글·댓글 삭제와 클럽 폐쇄는 기록을 물리 제거하는 대신 플래그·상태를 바꿉니다.

## 검증과 확장 경계

실제 MySQL 8.4.11에서 수정 전 경쟁 조건 7개를 재현하고 수정 후 동시성 테스트 68개가 통과했습니다. 재현 순서와 실제 관찰값, 실행 방법은 [CONCURRENCY.md](CONCURRENCY.md)에 정리했습니다.

테스트는 H2 MySQL 호환 모드에서 실제 SQL, 트랜잭션과 동시 신청을 사용합니다. 별도 일회용 MySQL 8.4.11에서는 동시성·스키마 마이그레이션을 확인했습니다. 실제 운영 환경의 MySQL 구성·부하, Docker 이미지 실행, 외부 로그인 공급자와 지도 API 키의 실제 왕복 검증은 별도로 수행해야 합니다.

세션 공유, 비밀번호 복구·이메일 인증, 계정 삭제·보존 정책, 요청 빈도 제한, 대규모 검색·페이지 처리, 백업·복구·모니터링은 실서비스 확장 작업입니다. 문자·알림톡, 은행 자동 대사, 부분환불, PG, 유료 이용권·광고 판매, 체육관 실제 예약, 공식 대회 대진·승패 기록은 현재 구현 범위 밖입니다.

## 클럽 운동 주소 변경

V4 마이그레이션으로 `clubs.address VARCHAR(200)`를 추가했습니다. 생성 API는 `address`를 필수로 저장하며, 수정 API는 전달된 주소를 저장합니다. `venue`는 선택 장소명입니다. 위도·경도는 사용자 입력에서 숨기고 지도 검색 결과에만 사용합니다. 직접 주소를 바꾸면 예전 위치 정보를 제거합니다. 공개 범위와 운영진 수정 권한은 기존 정책을 따릅니다.
