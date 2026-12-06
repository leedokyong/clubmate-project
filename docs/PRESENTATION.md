# CLUBMATE 발표용 코드 설명

> 발표 때 이 순서대로 설명하면 됩니다. 각 절에는 **어떤 파일의 몇 번째 줄을 열어서 보여주면 되는지**를 적어 두었습니다.
> 코드 예시는 원본을 읽기 쉽게 줄바꿈하고 일부를 줄인 것입니다. 실제 코드는 경로를 따라가서 보여 주세요.

---

## 1. 한 줄 소개 (30초)

배드민턴·풋살 같은 **생활체육 클럽 운영 도구**입니다.
클럽 가입 → 운동 참석 신청(정원·대기자) → 계좌이체 확인 → 출석 → **코트 배정**까지 한 곳에서 처리합니다.
추가로 AI(Gemini)를 **판단 보조용으로만** 쓰는 기능 두 개(신고 검토, 장비 추천)가 있습니다.

## 2. 기술 스택과 선택 이유

| 영역 | 사용 기술 | 이유 (교수님이 물으면) |
|---|---|---|
| 서버 | Java 21, Spring Boot 4.1, Spring MVC | 수업에서 배운 스프링 MVC 구조 그대로 |
| 보안 | Spring Security (세션 로그인, BCrypt, CSRF), OAuth2(카카오·네이버, 선택) | 비밀번호는 BCrypt 해시만 저장, 모든 POST에 CSRF 토큰 |
| DB | **MySQL** (Workbench로 테이블 관리) + Spring JDBC(`JdbcTemplate`) | 동시성 제어를 위해 SQL 잠금(`SELECT … FOR UPDATE`)을 직접 써야 해서 JPA 대신 SQL을 직접 작성 |
| 화면 | HTML + CSS + 순수 JavaScript (SPA) | 별도 빌드 도구 없이 스프링이 정적 파일로 제공 |
| AI | Google Gemini API (서버에서만 호출) | 키를 브라우저에 노출하지 않음, 결과는 참고용 |
| 테스트 | JUnit 5, MockMvc, H2(MySQL 호환 모드) | 동시 신청 같은 경쟁 상황까지 테스트 |

## 3. 전체 구조

### 3-1. 폴더(패키지) 구조 — `src/main/java/kr/clubmate/`

역할별로 폴더를 나눴습니다. 요청은 위에서 아래 순서로 흐릅니다.

| 폴더 | 하는 일 | 대표 클래스 |
|---|---|---|
| `controller/` | URL을 받고 JSON을 돌려주는 입구. 업무 규칙은 넣지 않음 | `ClubController`, `EventController`, `GymController` |
| `service/` | 업무 규칙 · 트랜잭션 · 행 잠금 · 권한 확인 · 알림 | `EventService`, `MatchService`, `GymService`, `Access`, `Activity` |
| `domain/` | DB 없이 동작하는 규칙과 값 | `Actor`(로그인 사용자), `MatchPlanner`(팀 나누기), `EventSpaces`(코트 · 구장) |
| `repository/` | MySQL 접근 (JdbcTemplate 래퍼) | `Db` |
| `config/` | 보안 · 로그인 설정, 관리자 계정 준비 | `SecurityConfig`, `AdminBootstrap` |
| `common/` | 입력 검증, 이름 규칙, 오류 응답 | `Input`, `Names`, `ApiErrors` |
| `ai/` | Gemini 호출과 호출량 제한 | `GeminiGateway`, `AiRequestBudget` |
| `demo/` | `demo` 프로필에서만 넣는 시연 데이터 | `DemoData`, `ExtraDemoData` |

DB 파일도 두 곳으로 나눴습니다.

- `database/schema.sql` : 테이블의 **원본**. MySQL Workbench에서 실행해 MySQL에 테이블을 만듭니다. 서버는 테이블을 만들지 않고, MySQL에 있는 테이블에 데이터를 읽고 쓰기만 합니다.
- `database/sample_queries.sql` : Workbench에서 데이터를 살펴보는 조회 예시입니다.
- 서버가 켜질 때 `config/MySqlSchemaCheck`가 테이블이 있는지 확인하고, 없으면 "schema.sql을 먼저 실행하세요"라고 안내하며 멈춥니다.
- `src/test/resources/db/migration/V1~V9` : 자동 테스트가 메모리 DB(H2)에 같은 테이블을 만들 때만 씁니다.

### 3-2. 요청 흐름

```
브라우저 (static/index.html + app.js)
   │  fetch('/api/...')  + 세션 쿠키 + CSRF 헤더
   ▼
config/SecurityConfig ── 로그인 여부 / CSRF 검사
   ▼
controller/   (ClubController, EventController, ...)       ← URL과 JSON 입출력만
   ▼
service/      (EventService, MatchService, GymService, ...) ← 업무 규칙, 트랜잭션, 잠금
   │            ├─ service/Access   : "이 사람이 이 클럽의 회원/운영진/관리자인가?"
   │            ├─ service/Activity : 알림 · 감사 로그 기록
   │            └─ domain/          : MatchPlanner 등 DB 없는 규칙
   ▼
repository/Db (JdbcTemplate)  ◄──►  MySQL  (테이블은 Workbench에서 database/schema.sql로 생성)
```

- 계층은 수업과 같은 **Controller → Service → Repository(DB)** 순서입니다.
- 오류는 어디서 나든 `common/ApiErrors`(`@RestControllerAdvice`)가 `{ "message": "한국어 설명" }` JSON으로 바꿔서 돌려줍니다.

## 4. 요청 하나 따라가기: "운동 참석 신청" (발표의 핵심, 3분)

이 흐름 하나만 설명해도 프로젝트 구조가 다 보입니다.

### ① 브라우저 — `static/app.js:40` `api()` 함수

```js
async function api(path, body) {
  const headers = { Accept: 'application/json' };
  if (body !== undefined) {                 // POST 요청이면
    if (!S.csrf) await csrf();              // /api/csrf 에서 토큰을 받아
    headers[S.csrf.headerName] = S.csrf.token;   // 헤더에 넣는다
    headers['Content-Type'] = 'application/json';
  }
  const r = await fetch(path, { credentials: 'same-origin', method: body ? 'POST' : 'GET',
                                headers, body: JSON.stringify(body) });
  ...
  if (!r.ok) throw new Error(data.message);  // 서버가 보낸 한국어 오류 메시지를 그대로 보여줌
}
```

- 모든 서버 호출이 이 함수 하나를 거칩니다. 그래서 CSRF 토큰과 오류 처리를 한 곳에서 해결합니다.
- 화면 이동은 `#/events/3` 같은 **해시 주소**를 `route()`(`app.js:58`)가 보고 해당 화면 함수를 부르는 방식입니다.

### ② 보안 필터 — `config/SecurityConfig.java:60`

```java
http.authorizeHttpRequests(a -> a
    .requestMatchers("/", "/app.js", "/api/csrf", "/api/auth/register", ...).permitAll()
    .requestMatchers(GET, "/api/clubs", "/api/clubs/*").permitAll()   // 클럽 둘러보기는 비로그인 허용
    .anyRequest().authenticated());                                     // 나머지는 로그인 필요
http.formLogin(f -> f.loginProcessingUrl("/api/auth/login")
    .successHandler((req,res,auth) -> json(res, 200, "{\"ok\":true}"))  // 화면 이동 대신 JSON 응답
    .failureHandler(...));
```

- SPA라서 로그인 성공·실패 시 페이지를 옮기지 않고 **JSON을 돌려주도록** 핸들러를 바꿨습니다.
- 비밀번호는 `BCryptPasswordEncoder(12)`(19번째 줄)로 해시합니다.

### ③ 컨트롤러 — `controller/EventController.java:22`

```java
@PostMapping("/events/{id}/join")
public Object join(@PathVariable long id, @RequestBody Map<String,Object> input) {
    return events.join(id, input);
}
```

컨트롤러는 URL을 받아 서비스로 넘기기만 합니다. 규칙은 전부 서비스에 있습니다.

### ④ 서비스 — `service/EventService.java:173` `join()`

```java
@Transactional(isolation = READ_COMMITTED)
public Map<String,Object> join(long eventId, Map<String,Object> input) {
    Actor actor = access.current();                 // 로그인한 사람
    Map<String,Object> event = event(eventId, true); // ★ 클럽 → 운동 순서로 행 잠금
    access.member(clubId, actor);                    // 클럽 회원인지 확인
    openFuture(event);                               // 모집 중이고 아직 시작 전인지

    promote(eventId);                                // 먼저 기다리던 대기자부터 채움 (새치기 방지)
    int count = SELECT COUNT(*) ... status='CONFIRMED';
    boolean earlierWaiting = 대기자가 남아 있는가;
    String status = (count < capacity && !earlierWaiting) ? "CONFIRMED" : "WAITLIST";

    INSERT INTO registrations(..., status, payment_status='UNPAID', amount=참가비+레슨비, ...);
    activity.notify(...);                            // "참석 확정" 또는 "대기자 등록" 알림
    return Map.of("status", status);
}
```

**여기서 강조할 점: 동시성**

- 정원 18명에 마지막 1자리를 두 명이 **동시에** 누르면, 둘 다 "17명이네, 들어가도 되겠다"라고 판단해 19명이 될 수 있습니다.
- 그래서 `event(eventId, true)`(`service/EventService.java:69`)에서 `SELECT * FROM events WHERE id=? FOR UPDATE`로 **운동 행을 잠급니다.**
  두 번째 요청은 첫 번째 트랜잭션이 끝날 때까지 기다렸다가, 바뀐 인원수를 다시 세서 `WAITLIST`가 됩니다.
- 잠금 순서는 항상 **클럽 → 운동**입니다. 순서를 섞으면 두 요청이 서로를 기다리는 **교착 상태(deadlock)**가 생기기 때문입니다.
- 실제 MySQL로 동시 요청 테스트를 돌린 기록이 `docs/CONCURRENCY.md`에 있습니다.

### ⑤ DB 접근 — `repository/Db.java`

```java
public List<Map<String,Object>> all(String sql, Object... args)   // 여러 행 조회
public Map<String,Object> one(String sql, Object... args)          // 한 행, 없으면 404
public long insert(String sql, Object... args)                     // INSERT 후 생성된 id 반환
public int update(String sql, Object... args)
```

- `JdbcTemplate`을 감싼 작은 도우미입니다. 모든 SQL은 `?` 자리표시자를 쓰므로 **SQL 인젝션이 막힙니다.**
- 결과를 `Map`으로 받아 그대로 JSON으로 내보냅니다. (엔티티 클래스가 없는 대신 코드가 짧음)

### ⑥ 오류 응답 — `common/ApiErrors.java`

```java
@ExceptionHandler(ResponseStatusException.class)
ResponseEntity<Map<String,String>> rule(ResponseStatusException e) {
    return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", e.getReason()));
}
```

- 서비스에서 `Access.require(조건, "이미 신청한 운동입니다.")`처럼 던지면 400 + 그 메시지가 화면 토스트로 뜹니다.
- 동시 수정 충돌은 409 "다른 요청이 먼저 처리되고 있습니다"로 바꿔 줍니다.

## 5. 권한 처리 — `service/Access.java`

| 메서드 | 의미 | 실패 시 |
|---|---|---|
| `current()` | 로그인한 사용자 | 401 |
| `member(clubId, actor)` | 그 클럽의 활동 중인 회원인가 | 403 |
| `staff(clubId, actor)` | 운영진(OWNER 또는 STAFF)인가 | 403 |
| `owner(clubId, actor)` | 클럽 관리자인가 | 403 |

서비스 메서드 첫 줄에서 항상 이 중 하나를 부릅니다. 예: 입금 확인·출석은 `access.staff(...)`, 관리자 양도는 `access.owner(...)`.
**화면에서 버튼을 숨기는 것만으로는 보안이 아니고, 서버에서 다시 확인한다**는 점을 말하면 좋습니다.

## 6. 이번에 추가한 기능들

### 6-1. 입금 확인 → 출석 일괄 처리 — `service/EventService.java:279` `bulkAttendance()`

```java
for (long userId : selected) {
    if (참석확정 아님 || 이미 출석체크됨 || 탈퇴회원 || (유료인데 입금확인 전)) continue;   // 건너뜀
    db.update("UPDATE registrations SET attendance='PRESENT' " +
              "WHERE id=? AND status='CONFIRMED' AND attendance='UNCHECKED' " +
              "AND (amount=0 OR payment_status='CONFIRMED')", id);
}
return Map.of("changed", changed, "skipped", skipped);
```

- **입금 확인된 사람만** 출석 처리됩니다. 조건을 `WHERE` 절에도 한 번 더 넣어서, 그사이 상태가 바뀌어도 잘못 출석되지 않습니다.
- 같은 버튼을 두 번 눌러도 이미 `PRESENT`인 사람은 바뀌지 않습니다. 이렇게 여러 번 실행해도 결과가 같은 성질을 **멱등성**이라고 합니다.

### 6-2. 관리자 혼자 남으면 탈퇴 = 클럽 삭제 — `controller/ClubController.java:100` `leave()`

- 관리자가 탈퇴하려고 하면 활동 회원 수를 셉니다.
  - 나 혼자면 → "클럽 탈퇴 (클럽 삭제)"로 안내합니다. 이 경로는 `deleteClub()`(94번째 줄)로 갑니다.
    - 실수를 막기 위해 클럽 이름을 다시 입력해야 합니다.
    - 확인 안 된 입금이나 환불이 남아 있으면 삭제를 막습니다.
    - 통과하면 클럽을 `CLOSED`로 바꾸고, 예정된 운동과 정기 일정을 멈추고, 가입 대기자를 거절 처리합니다.
  - 다른 회원이 있으면 → "관리자 양도 후 탈퇴"를 요구합니다. 관리자가 없는 클럽이 생기지 않게 하기 위해서입니다.
- 행을 실제로 지우지 않고 `CLOSED` 상태로 두는 이유는, 입금·환불 기록 같은 **금전 기록을 보존**해야 하기 때문입니다.

### 6-3. 코트 배정과 "다음 투입" — `service/MatchService.java:138` `generate()`, `domain/MatchPlanner.java`

- 배정 대상은 **참석 확정 + 출석한 회원**입니다. `present_only` 옵션을 켜면 실제로 출석한 사람만 대상이 됩니다.
- 종목별 규칙:
  - 라운드(여러 판 로테이션)는 **농구만** 쓸 수 있습니다. 다른 종목은 단일 배정만 합니다. (`check("BASKETBALL".equals(sport) || rounds == 1, ...)`)
  - 배드민턴은 코트당 4명이고, 풋살은 구장 하나에 정한 인원만큼 들어갑니다.
- `MatchPlanner`는 급수 균형(`BALANCED`) 또는 비슷한 급수끼리(`SIMILAR`)를 기준으로 후보를 비교해 팀을 나눕니다.
  - 같은 입력에는 항상 같은 결과가 나옵니다(결정적). AI를 쓰지 않습니다.
  - 자세한 규칙은 `docs/MATCHING.md`에 있습니다.
- 코트에 못 들어간 사람은 **"다음 투입"**(`NEXT_UP`) 줄과 **"휴식 구역"**으로 나뉩니다. 운영진은 화면에서 눌러서 옮기거나 두 사람 자리를 바꿉니다.
- 코트 화면 주소는 `#/events/{id}/court`입니다. 운동이 시작되면 운동 상세 화면에 들어가는 배너가 뜹니다.

### 6-4. AI 신고 검토 보조 — `service/ReportReviewService.java:34` `review()`

```java
Map<String,Object> generated = gemini.generate(
    "광고 AD_SPAM, 욕설 ABUSE, 사기 의심 FRAUD_SUSPECT, 나머지 OTHER로 분류하고 한 줄로 요약. " +
    "삭제·정지 결정을 내리지 마세요.", 신고내용, JSON스키마);
if (!CATEGORIES.contains(category) || summary.length() > 180) throw new Unavailable();  // 이상한 답은 버림
INSERT INTO report_reviews(category, summary, ...)   // 참고용 라벨만 저장
```

- **AI는 분류와 요약만 합니다.** 이 클래스에는 글을 삭제하거나 정지하는 코드가 아예 없고, 최종 조치는 관리자가 직접 합니다.
- AI 응답은 정해진 JSON 형식(스키마)으로만 받고, 허용된 분류값이 아니면 버립니다.
- API 키가 없거나 호출에 실패해도 기본 분류로 화면이 계속 동작합니다.

### 6-5. AI 장비 추천 — `service/EquipmentService.java` `recommend()`, `advice()`

사용자가 "20만원 안에서 중고도 괜찮으니 신발이랑 라켓 추천해줘"처럼 말하면, **Gemini가 직접 장비를 골라** 짧게 정리해 줍니다. 광고·제휴 상품은 섞지 않습니다.

```
1) 화면에서 예산을 만원 단위로 받아 원으로 바꿔 서버에 보냄 (20 → 200,000원)
   종목·예산을 비워 두면 문장에서 찾고("배드민턴", "20만원"), 그래도 없으면 Gemini가 판단
2) Gemini에게 요청 문장 · 종목 · 수준 · 예산만 보내고, 정해진 JSON 형식으로만 답하게 함 (responseJsonSchema)
     summary(2문장) / items(품목·제품·새 제품/중고·예상 가격대·한 줄 이유, 최대 4개) / tips(최대 3개)
3) 서버가 답을 검증·정리 → 링크·태그 문자 제거, 빈 품목 버림, 뒤바뀐 가격 범위 정리,
   예상 합계를 서버가 직접 더해 예산 초과 여부 계산, 쇼핑 검색 링크는 서버가 제품명으로 만듦
4) 화면: 요약 → 품목별 한 줄 카드 → "예상 합계 14.5~18만원 / 예산 20만원" → 팁
```

- 가격은 **AI가 추정한 시세**라고 화면에 밝히고, 구매 전에 판매처에서 확인하라고 안내합니다.
- 모델이 링크를 넣어도 지우고, 검색 링크는 서버가 만듭니다. 이상한 사이트로 보내는 것을 막기 위해서입니다.
- 키가 없거나 Gemini가 실패하거나 형식이 틀리면, 엉뚱한 답 대신 "지금은 AI 추천을 받을 수 없어요"라고 안내합니다.
- 테스트(`GeminiFeatureTests`)에서 가짜 Gemini 응답으로 링크 제거, 예산 초과 계산, 실패 시 안내를 확인합니다.

### 6-6. AI 호출 공통 — `ai/GeminiGateway.java:43` `generate()`

- API 키는 프로젝트 폴더의 `gemini.properties`(커밋 안 됨) 또는 환경 변수 `GEMINI_API_KEY`에만 있고, 브라우저로 보내지 않습니다.
  - `application.yml`의 `spring.config.import: optional:file:./gemini.properties` 한 줄로 이 파일을 읽습니다. 파일이 없어도 서버는 정상으로 뜹니다.
- `Semaphore(3)`로 동시 호출을 3개로 제한하고, 타임아웃은 20초입니다. 응답 크기도 제한합니다.
- 실패하면 `Unavailable` 예외 하나로 통일하고, 각 기능은 AI 없이 동작하는 방식으로 넘어갑니다.

### 6-7. 체육관 대관 — `service/GymService.java`

누구나 체육관을 올리면 가짜 업체가 생길 수 있어서, **승인 단계를 두 번** 거치게 했습니다.

```
체육관 운영자 ──(사업자 정보로 신청)──▶ 전체 관리자 승인 ──▶ 체육관 · 대여료 등록
회원 ──(날짜 · 시간 · 코트 수로 대관 신청)──▶ 체육관 운영자 승인/거절 ──▶ 알림
```

- **사업자등록번호 검증** `service/GymService.java:32` `validBusinessNumber()`
  - 국세청 체크섬(가중치 1,3,7,1,3,7,1,3,5)으로 10자리 형식을 먼저 걸러 냅니다.
  - 실제 영업 중인지는 전체 관리자가 홈택스에서 확인하고 승인합니다. (국세청 API 연동은 다음 단계)
  - 같은 번호로 다른 계정이 다시 신청할 수 없게 DB에 `UNIQUE`를 걸었습니다.
- **대여료는 체육관 운영자만** 등록합니다. 승인되지 않았거나 정지된 운영자는 `403`을 받습니다. 남의 체육관도 수정할 수 없습니다.
- **금액은 서버가 계산**합니다. `코트 1면·1시간 대여료 × 시간 × 코트 수`. 화면에 보이는 예상 금액은 참고용입니다.
  - 신청할 때 대여료를 `gym_rentals.hourly_fee`에 복사해 둡니다. 나중에 운영자가 값을 올려도 이미 접수된 금액은 바뀌지 않습니다.
- **겹치는 예약 막기** `service/GymService.java:154` `freeCourts()`, `:164` `decide()`
  - 승인할 때 체육관 행을 `FOR UPDATE`로 잠그고, 겹치는 시간의 **1시간 단위마다** 이미 승인된 코트 수를 더합니다.
  - 가장 붐비는 시간에 남은 코트가 부족하면 승인되지 않습니다. 두 운영자 화면에서 동시에 눌러도 잠금 때문에 한쪽만 통과합니다.
- 예약 현황은 **시간과 코트 수만** 공개하고, 누가 빌렸는지는 보여 주지 않습니다.
- 신청 · 승인 · 거절 · 취소 · 운영자 승인 결과가 모두 알림으로 갑니다.

### 6-7-1. 소셜 로그인 (카카오 · 네이버 · 구글) — `config/SecurityConfig.java`, `service/SocialUserService.java`

- 세 곳 모두 Spring Security OAuth2 로그인을 쓰고, 키가 있을 때만 버튼이 켜집니다. 키가 없으면 "준비 중"으로 꺼집니다.
- 구글은 `openid`를 빼고 `profile`, `email`만 요청합니다. `openid`가 있으면 Spring이 별도의 OIDC 경로로 보내 우리 회원 처리(`SocialUserService`)를 건너뛰기 때문입니다.
- 회원은 이메일이 아니라 **공급자 + 공급자 고유 ID**(구글은 `sub`)로 구분합니다. 이메일을 바꿔도 같은 계정으로 로그인됩니다.
- 처음 로그인하는 사람이 동시에 여러 번 들어와도 계정이 하나만 생기도록 잠금을 겁니다. (`SocialConcurrencyTests`)

### 6-8. 알림 읽음 · 불참/노쇼 알림

- 알림함을 열면 새 알림을 서버에서 읽음 처리하고, 사이드바의 숫자가 바로 사라집니다. 그 화면에서는 무엇이 새 알림이었는지 `NEW`로 한 번 더 보여 줍니다.
- 운영진이 출석을 **불참**이나 **노쇼**로 바꾸면 본인에게 알림이 갑니다. (`service/EventService.java`의 `attendanceNotice()`)
  - 상태가 실제로 **바뀔 때만** 보내서, 같은 값을 다시 저장해도 알림이 중복되지 않습니다.

### 6-9. 게시판은 운영진이 관리 · 가입 전 멤버 구성 공개 — `controller/ClubController.java`

- **게시판 글쓰기 권한**은 클럽 설정값 `clubs.board_policy`로 운영진이 정합니다.
  - 기본값 `STAFF`: 운영진만 글을 쓰고, 멤버는 읽고 댓글만 답니다.
  - 운영진이 `MEMBERS`로 열면 멤버도 자유게시글을 쓸 수 있습니다. **공지는 언제나 운영진만** 씁니다.
  - 서버 `createPost()`에서 클럽 행을 잠그고 정책을 다시 확인합니다. 화면에서 버튼을 숨기는 건 편의일 뿐입니다.
  - 권한을 바꾸면 감사 로그(`BOARD_POLICY`)가 남습니다.
- **가입 전에도 멤버 수와 남녀 비율**을 볼 수 있습니다. 클럽 소개 화면에 "멤버 구성" 패널이 있습니다.
  - 성별은 회원가입·프로필에서 **선택 입력**(`app_users.gender`: 미입력/남성/여성)입니다.
  - 서버는 **합계만**(`members, male, female, unknown`) 내려 주고, 누가 어떤 성별인지는 응답에 넣지 않습니다.
  - 비공개 클럽도 인원 합계는 보이지만 명단은 가입 후에만 보입니다.

## 7. DB 설계 (MySQL)

테이블은 MySQL Workbench에서 `database/schema.sql`을 실행해 만듭니다. 서버는 이 테이블에 데이터를 읽고 쓰기만 합니다.

```
app_users ─< memberships >─ clubs ─< events ─< registrations >─ app_users
                               │          └─< assignments (코트 배정)
                               ├─< posts ─< comments, reports ─ report_reviews
                               └─< recurrence_rules (정기 일정)
equipment_products (장비 추천), notifications, audit_logs
gym_operators (사업자 신청) ─< gyms (체육관·대여료) ─< gym_rentals (대관 신청) >─ app_users
V9: clubs.board_policy (게시판 글쓰기 권한), app_users.gender (선택 입력)
```

예: `registrations`(참석 신청) 테이블

```sql
status         VARCHAR(20)  -- CONFIRMED / WAITLIST / CANCELLED
payment_status VARCHAR(20)  -- UNPAID → REQUESTED → CONFIRMED → (REFUND_DUE → REFUNDED)
attendance     VARCHAR(20)  -- UNCHECKED / PRESENT / ABSENT / NOSHOW
amount         DECIMAL(12,0)        -- 금액은 실수(double) 대신 DECIMAL
UNIQUE(event_id, user_id)           -- 한 사람은 한 운동에 한 번만 신청
CHECK(status IN ('CONFIRMED','WAITLIST','CANCELLED'))   -- 잘못된 상태값은 DB가 거부
```

- 신청 상태, 입금 상태, 출석 상태를 **서로 다른 컬럼으로 분리**했습니다. 예를 들어 "참석 확정이지만 입금 전"인 상태를 표현할 수 있습니다.
- 금액은 반올림 오차가 없도록 `DECIMAL`을 씁니다.
- 팀원은 Workbench에서 `schema.sql`을 한 번 실행하면 같은 구조를 얻습니다. 구조를 바꾸면 `database/export-schema.sh`로 이 파일을 다시 뽑아 공유합니다.

## 8. 테스트

```bash
./mvnw test
```

- `src/test/java/kr/clubmate/`에 테스트 클래스 20개(테스트 185개)가 있습니다.
  - `EventConcurrencyTests`, `CoreConcurrencyTests`: 여러 스레드가 동시에 마지막 자리를 신청해도 정원을 넘지 않는지 확인합니다.
  - `EventServiceTests`: 대기자 순서(FIFO), 입금·환불 상태 변화를 확인합니다.
  - `MatchServiceTests`, `MatchPlannerTests`: 코트 정원, 다음 투입, 출석자만 배정, 농구만 라운드 사용을 확인합니다.
  - `GeminiFeatureTests`: AI가 가짜 가격이나 엉뚱한 상품 id를 돌려줄 때 걸러지는지 확인합니다. 실제 API는 부르지 않고 가짜 응답을 씁니다.
  - `GeminiFeatureTests`의 `reportRulesAreAdminOnlyAndNeverModerateContentAutomatically`: 신고 검토는 전체 관리자만 쓸 수 있고, 글을 자동으로 지우지 않는지 확인합니다.
  - `GymRentalTests`: 승인 전에는 체육관을 못 올리는지, 가짜 사업자등록번호 거절, 서버 금액 계산, 코트가 모자라면 승인 불가를 확인합니다.
  - `CoreFlowTests`: 게시판 권한(멤버 차단 → 운영진이 열면 허용, 공지는 운영진만), 비로그인 사용자도 멤버 구성은 보되 개인 성별은 안 보이는지 확인합니다.
  - `SecurityConfigTests`: 소셜 로그인 키가 없으면 카카오·네이버 로그인이 꺼진 상태로 시작하는지 확인합니다.
- 테스트는 빠르게 돌리기 위해 H2(MySQL 호환 모드)를 쓰고, 서비스 실행은 MySQL을 씁니다.

## 9. 시연 순서 (7분)

계정 비밀번호는 모두 `Clubmate123!`입니다.

1. `owner@clubmate.local`로 로그인합니다. 대시보드에 다가오는 운동이 보입니다.
2. **화요일 저녁, 셔틀 타임** → 참석자 표를 보여 줍니다. 입금 확인, 대기자, 레슨 신청 상태를 짚습니다.
3. **입금 확인** 버튼을 누른 뒤 **모두 출석**을 누르면, 입금된 사람만 출석으로 바뀌는 것을 보여 줍니다.
4. 출석 처리 아래의 **운동 시작 → 코트 배정** 버튼을 누르면 코트 화면으로 넘어갑니다. (출석자가 0명이면 버튼이 꺼져 있습니다.) **코트 화면**에서 자동 배정을 누르고, 한 명을 **다음 투입**으로 옮긴 뒤 코트 인원과 자리를 바꿉니다.
5. **장비 추천** 메뉴에서 예산 `20`(만원)과 "중고도 괜찮으니 신발이랑 라켓 추천해줘"를 입력합니다. Gemini가 품목별로 고른 결과와 예상 합계가 짧게 나온다고 설명합니다.
6. **체육관 대관**: `gym2@clubmate.local`(승인 대기)로 로그인해 체육관 등록 버튼이 없는 것을 보여 줍니다. `admin@clubmate.local`로 바꿔 관리자 화면의 **체육관 운영자 승인**에서 승인합니다. 다시 `gym2`로 들어가면 체육관과 대여료를 등록할 수 있습니다. 회원 계정으로 대관을 신청하고, `gym@clubmate.local`에서 승인합니다.
7. 로그아웃 상태로 **셔틀온 배드민턴**을 열면 "멤버 구성"(24명, 남녀 비율)이 보입니다. `member@clubmate.local`로 게시판에 들어가면 글쓰기 버튼이 없고, `owner`로 들어가 **모든 멤버에게 열기**를 누르면 생깁니다.
8. `absent@clubmate.local`로 로그인하면 불참 · 노쇼 알림 2개가 보이고, 알림함을 열면 숫자가 사라집니다.
9. `admin@clubmate.local`로 로그인 → 관리자 화면의 신고 검토에서 AI 분류가 **참고용**이고 삭제 버튼은 관리자가 직접 누른다는 점을 보여 줍니다.
10. (선택) MySQL Workbench에서 `database/sample_queries.sql`을 실행해, 화면에서 만든 데이터가 실제 MySQL 테이블에 들어가 있는 것을 보여 줍니다.

> AI 기능은 `gemini.properties`에 API 키를 넣고 서버를 다시 켜야 AI 설명이 나옵니다. 키가 없으면 장비 추천은 "AI 연결 전" 안내를, 신고 검토는 규칙 기반 분류를 보여 줍니다. 그것도 의도한 동작입니다.

## 10. 예상 질문과 답

**Q. 왜 JPA를 안 쓰고 SQL을 직접 썼나요?**
A. 정원 마감 같은 동시성 문제를 `SELECT … FOR UPDATE` 행 잠금으로 직접 제어해야 했습니다. 잠금 순서(클럽 → 운동)를 코드에서 명확하게 보이게 하려고 JdbcTemplate을 택했습니다. 대신 DB 제약조건(UNIQUE, CHECK, FK)으로 데이터 무결성을 보완했습니다.

**Q. 두 사람이 동시에 마지막 자리를 신청하면요?**
A. 운동 행을 `FOR UPDATE`로 잠그기 때문에 두 번째 요청은 기다렸다가 다시 인원을 셉니다. 그래서 대기자가 됩니다. `EventConcurrencyTests`로 검증했습니다.

**Q. 트랜잭션 격리 수준은 왜 READ_COMMITTED인가요?**
A. MySQL 기본값인 REPEATABLE_READ는 갭 락(gap lock) 때문에 불필요한 대기와 교착이 더 생깁니다. 필요한 행은 명시적으로 잠그기 때문에 READ_COMMITTED로 충분합니다.

**Q. AI가 틀리면요?**
A. AI 결과는 저장만 되고 아무 조치도 자동으로 일어나지 않습니다. 신고 처리는 관리자가 직접 하고, 장비 가격은 "AI 추정 시세"라고 표시하고 링크는 서버가 만듭니다. 형식에 맞지 않는 답은 버리고 기본 안내로 대체합니다.

**Q. 비밀번호나 API 키는 어떻게 관리하나요?**
A. 비밀번호는 BCrypt 해시만 DB에 저장합니다. DB 암호와 API 키는 소스코드가 아니라 환경 변수(`DB_PASSWORD`, `GEMINI_API_KEY`)로 받습니다.

**Q. XSS는요?**
A. 화면에 사용자 입력을 넣을 때 항상 `e()` 함수(`app.js:14`)로 `< > & " '`를 이스케이프합니다.

**Q. 대기자는 어떻게 올라가나요?**
A. 누군가 취소하면 `promote()`(`service/EventService.java:209`)가 신청 시각 순서(FIFO)로 빈자리만큼 대기자를 참석 확정으로 바꾸고 알림을 보냅니다. 자동 확정 마감 시각이 지나면 더 이상 올리지 않습니다.

**Q. 정기 일정이나 미입금 알림은 누가 만드나요?**
A. `ScheduleJobs`의 `@Scheduled` 작업입니다. 매시 10분에 정기 일정을 채우고, 10분마다 입금 기한이 임박한 회원에게 알림을 보냅니다.
