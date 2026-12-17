# CLUBMATE

배드민턴·풋살 등 생활체육 클럽의 가입, 운동 참석, 계좌이체 확인, 코트·팀 배정과 개인 기록을 관리하는 한국어 웹 애플리케이션입니다. IntelliJ에서 실행할 수 있는 **Java 21 + Spring Boot 4.1.2 + MySQL** 프로젝트입니다. 프런트엔드는 같은 서버가 제공하는 HTML/CSS/JavaScript로 구성되어 별도의 Node.js 설치가 필요 없습니다.

## 먼저 실행해 보기

시연(`demo` 프로필)도 **MySQL**을 사용합니다. 먼저 로컬 MySQL에 DB와 사용자를 한 번 만듭니다. (Mac Homebrew 예시)

```bash
brew services start mysql
```

```bash
mysql -uroot -e "CREATE DATABASE clubmate CHARACTER SET utf8mb4; CREATE USER 'clubmate'@'localhost' IDENTIFIED BY '여기에_비밀번호'; GRANT ALL PRIVILEGES ON clubmate.* TO 'clubmate'@'localhost';"
```

1. MySQL Workbench에서 `database/schema.sql`을 실행해 테이블을 만듭니다. ([database/README.md](database/README.md))
2. `local.properties.example`을 `local.properties`로 복사하고 `DB_PASSWORD=` 뒤에 위에서 정한 비밀번호를 적습니다. 이 파일은 `.gitignore`에 들어 있어 GitHub에 올라가지 않습니다.
   ```bash
   cp local.properties.example local.properties
   ```
3. IntelliJ에서 이 폴더 또는 `pom.xml`을 엽니다. Maven 프로젝트로 불러오고 Project SDK와 Maven 실행 JDK를 **21**로 지정합니다.
4. 오른쪽 위 실행 구성에서 **Clubmate (demo)** 를 선택합니다. 이 구성은 저장소의 `.run/` 폴더에 들어 있어 자동으로 보입니다. (`demo` 프로필만 켜고, 비밀번호는 `local.properties`에서 읽습니다.)
5. 실행하고 [http://localhost:8080](http://localhost:8080)에 접속합니다.

터미널에서는 프로젝트 폴더에서 실행합니다. (`local.properties`가 있으면 비밀번호를 따로 적지 않아도 됩니다.)

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=demo
```

Windows에서는 `./mvnw` 대신 `mvnw.cmd`를 사용합니다. 첫 실행에는 Maven과 의존성을 내려받을 수 있는 인터넷 연결이 필요합니다.

| 시연 계정 | 이메일 | 비밀번호 |
|---|---|---|
| 클럽 관리자 | `owner@clubmate.local` | `Clubmate123!` |
| 일반회원 | `member@clubmate.local` | `Clubmate123!` |
| 전체 관리자 | `admin@clubmate.local` | `Clubmate123!` |
| 불참·노쇼 알림 확인용 회원 (윤하준) | `absent@clubmate.local` | `Clubmate123!` |
| 체육관 운영자 · 승인됨 (최관장) | `gym@clubmate.local` | `Clubmate123!` |
| 체육관 운영자 · 승인 대기 (이대표) | `gym2@clubmate.local` | `Clubmate123!` |

### Gemini AI 켜기 (장비 추천·신고 검토)

1. [Google AI Studio](https://aistudio.google.com/apikey)에서 API 키를 발급받습니다.
2. 프로젝트 폴더의 `gemini.properties` 파일을 열고 `GEMINI_API_KEY=` 뒤에 키를 붙여 넣습니다.
3. 서버를 다시 실행합니다.

이 파일은 `.gitignore`에 들어 있어 커밋되지 않습니다. 키가 없으면 장비 추천 창은 "Gemini API 키가 연결되지 않아 추천할 수 없어요"라고 안내하고(장비 목록의 종목·예산 조건 검색은 그대로 동작), 신고 검토는 규칙 기반 분류로 동작합니다. 키가 틀리면 콘솔에 `Gemini 호출 실패: HTTP 400` 같은 경고가 찍히니, 그 숫자를 보고 원인을 확인하세요. 모델은 `GEMINI_MODEL`(기본 `gemini-3.8-flash`)로 바꿀 수 있습니다.

`demo` 프로필은 기본 설정과 같은 MySQL `clubmate` DB를 사용합니다. 테이블은 MySQL Workbench에서 `database/schema.sql`로 먼저 만들어 두고, 테이블이 비어 있으면 클럽 3개, 상대 날짜의 운동 일정, 회원, 입금·대기·게시판·알림 예시가 자동으로 생성됩니다. 기존 데이터가 있으면 다시 채우지 않습니다. 초기 상태로 돌리려면 서버를 종료한 뒤 `mysql -uroot -e "DROP DATABASE clubmate; CREATE DATABASE clubmate CHARACTER SET utf8mb4;"` 로 DB를 다시 만든 뒤 `database/schema.sql`을 다시 실행하고 서버를 켜세요. 시연 계좌는 입금 대상이 아닙니다. 기본 MySQL 실행에는 시연 계정이나 시연 데이터가 생성되지 않습니다.

## IntelliJ + MySQL 실행

MySQL **8.4**와 Java **21**을 준비합니다. 기본 프로필은 MySQL입니다. **서버는 테이블을 만들지 않습니다.** MySQL Workbench에서 `database/00_create_database_and_user.sql` → `database/schema.sql` 순서로 실행해 DB · 계정 · 테이블을 먼저 만드세요. 자세한 순서는 [database/README.md](database/README.md)에 있습니다.

### 제공된 MySQL 컨테이너 사용

1. `.env.example`을 `.env`로 복사합니다.
2. `MYSQL_PASSWORD`, `MYSQL_ROOT_PASSWORD`에 서로 다른 암호를 입력합니다. `DB_PASSWORD`에는 `MYSQL_PASSWORD`와 같은 값을 입력합니다.
3. 아래 명령으로 MySQL만 실행합니다.

```bash
docker compose up -d mysql
docker compose ps
```

컨테이너 상태가 `healthy`가 된 뒤 IntelliJ에서 서버를 실행하세요. DB는 `127.0.0.1:3306`에만 노출되며 `mysql-data` 볼륨에 저장됩니다. 이미 3306 포트를 사용하는 MySQL이 있다면 제공된 컨테이너 대신 기존 DB를 사용하거나 호스트 포트와 `DB_URL`을 함께 변경하세요. **DB 볼륨이 생성된 후 `.env`의 암호만 바꿔도 기존 MySQL 사용자 암호는 바뀌지 않습니다.**

### 애플리케이션 실행 구성

IntelliJ의 `ClubmateApplication` 실행 구성에서 Active profiles를 비우고 Environment variables를 설정합니다. DB 계정과 비밀번호는 환경 변수 대신 프로젝트 폴더의 `local.properties`에 적어도 됩니다 (`local.properties.example` 참고).

| 환경변수 | 설정 |
|---|---|
| `DB_URL` | `jdbc:mysql://localhost:3306/clubmate?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Seoul` |
| `DB_USERNAME` | `clubmate` 또는 준비한 DB 사용자 |
| `DB_PASSWORD` | 해당 DB 사용자의 암호 |
| `BOOTSTRAP_ADMIN_EMAIL` | 최초 전체 관리자 이메일 |
| `BOOTSTRAP_ADMIN_PASSWORD` | 최초 관리자 암호: 12자 이상, UTF-8 72바이트 이하 |

**Docker Compose는 `.env`를 읽지만 Spring Boot와 IntelliJ는 이 파일을 자동으로 읽지 않습니다.** 위 값을 실행 구성에 별도로 입력하거나 사용 중인 환경변수 관리 방식으로 전달해야 합니다. DB 계정에는 스키마 마이그레이션에 필요한 DDL 권한도 있어야 합니다.

최초 관리자 이메일이 DB에 없으면 계정을 생성합니다. 이미 일반회원으로 가입한 이메일은 승격하지 않고 시작을 거부합니다. 이미 전체 관리자 계정이면 기존 비밀번호를 유지합니다. 생성 확인 후 최초 관리자 환경변수 두 개는 모두 제거해도 됩니다. 기본 MySQL 실행에는 공개된 기본 관리자 암호가 없습니다.

실행 주소의 기본값은 [http://localhost:8080](http://localhost:8080)입니다. 변경하려면 `PORT`를 지정합니다. 소스 코드를 수정하면 IntelliJ에서 서버를 재실행하세요.

## 구현된 흐름

- 공개·비공개 클럽, 즉시 가입·승인 가입, 가입 승인·거절, 탈퇴와 재가입 이력
- 클럽 생성자 관리자 지정, 부운영진 임명·해제, 요청·수락 방식의 관리자 양도
- 일반회원 방출·재가입 제한·해제, 권한 변경·입금 확인·방출 등의 감사 로그
- 운동 등록·변경·취소·완료, 정원 초과 대기, 취소 시 순서대로 자동 승급
- 취소 마감·대기자 자동 확정 마감, 승급자의 새 입금 기한, 출석·불참·운동 종료 후 노쇼 기록
- 주간 정기 일정 생성, 회원별 참가비·레슨비 스냅샷과 입금 기한
- 회원의 `이체했어요` → 운영진의 실제 통장 확인 → `입금 확인` → 회원 알림
- 전액 환불 대기·완료 기록, 입금 확인월·환불 완료월 또는 운동 개최월로 조회하는 월별 현황, 실제 `.xlsx` 내보내기
- 클럽 공지·게시글·댓글, **게시글 첨부파일 업로드·다운로드**(이미지·PDF·문서·zip, 5MB, 글 하나에 3개, 클럽 멤버만 내려받기), 신고와 전체 관리자의 게시글·댓글 삭제 및 클럽·회원 제재
- 배드민턴·테니스 개인/클럽 급수 A~E, 풋살 주·보조 포지션 GK/FW/MF/DF, 그 외 종목은 종목만 등록, 클럽 소속 이력·출석 기록
- 급수 균형/유사 급수 방식의 라운드 배정, 배드민턴 코트·레슨·휴식 및 풋살 양 팀·골키퍼 선호 반영, 수동 배정 수정
- 지역·종목·키워드 클럽 검색, 키 설정 시 카카오 지도·장소 검색 결과의 주소·좌표 자동 입력, 카카오·네이버 OAuth 로그인과 계정 연결·해제

### REST API 규칙

조회는 `GET`, 새로 만들기는 `POST`, 고치기는 `PUT`, 지우기·탈퇴·취소는 `DELETE`를 씁니다.

| 동작 | 주소 |
|---|---|
| 클럽 정보 수정 / 클럽 삭제 | `PUT /api/clubs/{id}` / `DELETE /api/clubs/{id}` |
| 클럽 탈퇴 | `DELETE /api/clubs/{id}/membership` |
| 회원 승인·권한 변경 | `PUT /api/clubs/{id}/members/{userId}` |
| 운동 수정 / 내 참석 취소 | `PUT /api/events/{id}` / `DELETE /api/events/{id}/join` |
| 게시글·댓글 삭제 | `DELETE /api/posts/{id}`, `DELETE /api/comments/{id}` |
| 첨부파일 올리기 / 받기 | `POST /api/posts/{id}/attachments` (multipart) / `GET /api/attachments/{id}` |
| 대관 신청 취소 | `DELETE /api/gym-rentals/{id}` |
| 프로필 수정 / 소셜 연결 해제 | `PUT /api/profile` / `DELETE /api/profile/links/{provider}` |

### 입력 검사 · 로그

- 회원가입·클럽 만들기·게시글·댓글·신고는 요청을 DTO(`dto/` 폴더의 record)로 받고 `@Valid`로 검사합니다. 정해진 값만 받는 검사는 직접 만든 `@OneOf` 어노테이션(`common/OneOf`, `OneOfValidator`)을 씁니다. 검사에 걸리면 어노테이션에 적은 한국어 문장이 400 응답으로 갑니다.
- 모든 `/api` 요청은 `config/RequestLogInterceptor`가 `PUT /api/clubs/3 → 200 (12ms) user=…` 형식으로 기록합니다. 로그는 콘솔과 `logs/clubmate.log`에 남고(10MB마다 새 파일, 7일 보관), 요청 본문(비밀번호 등)은 기록하지 않습니다.

전체 관리자 권한은 클럽 운영진 권한과 분리되어 있습니다. 전체 관리자라도 해당 클럽 운영진이 아니면 클럽별 입금 내역과 엑셀을 열 수 없습니다. 일반회원에게 다른 회원의 입금자명·납부 내역은 전달하지 않습니다.

### 입금·환불 운영 범위

PG·카드결제·은행 조회 API는 사용하지 않습니다. 사이트는 돈을 받거나 보내지 않습니다. 회원이 버튼을 눌러도 `확인 요청`일 뿐이고, 운영진이 통장에서 확인한 뒤 입금 완료로 처리합니다. 환불도 실제 계좌이체를 별도로 끝낸 후 완료로 기록합니다.

참가비와 레슨비는 **원화 정수·전액 납부·전액 환불** 기준입니다. 부분입금·분할납부·부분환불·영수증·세금계산서 발행은 지원하지 않습니다. 이체 신고 금액이 청구액과 다르면 입금 확인을 막고 재확인을 요청합니다. 취소된 이체 신고는 삭제하지 않고 운영진 확인 대상으로 유지합니다. 입금·환불 처리가 남은 취소 건의 자동 재신청은 제한됩니다. 무료 운동은 이체 신고와 미입금 리마인드 대상에서 제외됩니다.

입금 기준 월별 조회에서 `입금 확인액`은 해당월 실제 확인 수입이며, 나중에 환불되어도 원래 입금월의 수입은 유지됩니다. `환불 완료액`은 실제 환불 완료월에 잡힙니다. 청구 예정액·미확인액은 운동 개최월 기준이고, 조회 결과와 엑셀에 기준 설명을 함께 제공합니다.

### 알림·자동 처리 범위

알림은 DB에 저장되는 **사이트 안의 알림함**입니다. 문자·카카오 알림톡·이메일·브라우저 푸시는 발송하지 않습니다. 서버가 실행 중일 때만 자동 작업이 수행됩니다.

| 작업 | 실행 시점·규칙 |
|---|---|
| 정기 일정 | 규칙 등록·재개 즉시, 이후 한국시간 매시간 10분. 설정한 1~12주 앞의 일정을 중복 없이 생성 |
| 미입금 리마인드 | 한국시간 10분 간격. 입금 기한 24시간 이내 또는 기한 초과 건, 회원별 최대 24시간에 한 번 |
| 리마인드 제외 | 이체 확인 요청 중인 회원, 입금 확인·환불 상태, 무료 운동, 정지 클럽, 취소·완료 운동 |
| 대기 승급 | 참석 취소·정원 변경·관련 회원 처리 시 정원과 마감을 확인해 FIFO 승급. 시작 직전 마감 이후에는 자동 승급하지 않음 |

입금 기한 초과만으로 참석을 자동 취소하지 않습니다. 정기 규칙을 중지해도 이미 만들어진 운동은 유지됩니다. `SCHEDULING_ENABLED=false`로 정기 스케줄러를 끌 수 있으며, 규칙 등록 시의 즉시 생성이나 참석 취소 시의 승급은 계속 수행됩니다.

### 배정 알고리즘 범위

배드민턴·테니스에서 클럽 공식 급수를 우선하고, 없으면 본인이 등록한 개인 급수를 사용합니다. 풋살은 포지션과 휴식 배정을 사용하며, 나머지 종목은 급수와 포지션을 저장하지 않습니다. 동일한 입력에는 동일한 결과를 내는 서버 내부 알고리즘이며 외부 AI 호출은 없습니다. 경기·휴식 횟수와 반복 파트너·상대, 풋살 골키퍼 선호를 고려하지만 모든 조합의 최적해나 참가자의 실제 경기력을 보장하지 않습니다. 운영진이 결과를 확인하고 수정할 수 있습니다. 배드민턴 복식은 코트당 4명, 풋살은 구장당 10명을 기준으로 하며 다른 종목은 설정한 공간 정원을 사용합니다. 공식 대회 토너먼트·승패 통계·협회 급수 인증 기능은 없습니다.

## 카카오 지도·소셜 로그인 설정

키가 없으면 지도 영역은 장소·주소 안내로 동작하고 소셜 로그인 버튼은 비활성화됩니다. 지도 키를 설정하면 클럽 생성·수정에서 체육관·풋살장 이름이나 지역으로 장소를 검색할 수 있습니다. 검색 결과를 선택하면 장소명·주소와 위도·경도가 함께 입력됩니다. 키가 없으면 장소와 좌표를 직접 입력할 수 있습니다.

| 환경변수 | 용도 |
|---|---|
| `KAKAO_MAP_KEY` | 카카오 지도 JavaScript 키. 브라우저에서 사용하므로 공개되는 키이며 허용 도메인 제한 필요 |
| `KAKAO_CLIENT_ID` | 카카오 로그인 REST API 키 |
| `KAKAO_CLIENT_SECRET` | 카카오 개발자 앱에서 Client Secret을 사용하는 경우 설정 |
| `NAVER_CLIENT_ID` / `NAVER_CLIENT_SECRET` | 네이버 로그인 개발자 앱 자격 증명 |
| `GOOGLE_CLIENT_ID` / `GOOGLE_CLIENT_SECRET` | Google Cloud 콘솔의 OAuth 클라이언트 ID(웹 애플리케이션) |
| `BASE_URL` | OAuth 콜백 주소를 생성하는 외부 기준 URL. 로컬은 `http://localhost:8080`, 운영은 실제 HTTPS 서비스 주소로 설정 |

개발자 콘솔에 사용할 웹 도메인과 아래 리다이렉트 주소를 등록합니다. 배포 시에는 `http://localhost:8080` 부분을 실제 HTTPS 주소로 바꿉니다.

- 카카오: `http://localhost:8080/login/oauth2/code/kakao`
- 네이버: `http://localhost:8080/login/oauth2/code/naver`
- 구글: `http://localhost:8080/login/oauth2/code/google` (승인된 JavaScript 원본: `http://localhost:8080`)

키는 환경 변수 대신 프로젝트 폴더의 `gemini.properties`에 적어도 됩니다. 양식은 `gemini.properties.example`을 참고하세요. 구글은 `profile`, `email` 범위만 요청하고, 구글 회원 고유값(`sub`)으로 회원을 구분합니다. 앱을 게시하기 전에는 Google Cloud 콘솔 '대상'의 테스트 사용자만 로그인할 수 있습니다.

로그인 시작 경로는 `/oauth2/authorization/kakao`, `/oauth2/authorization/naver`, `/oauth2/authorization/google`입니다. 외부 공급자의 회원 ID와 공급자 이름으로 회원을 식별합니다. `BASE_URL`에 `/login/oauth2/code/kakao` 또는 `/login/oauth2/code/naver`를 붙인 주소가 콜백이므로 개발자 콘솔의 등록 주소와 스킴·호스트·포트까지 일치해야 합니다. 프록시 뒤에 배포해도 `BASE_URL`은 사용자가 접속하는 외부 HTTPS 주소로 설정합니다.

기존 계정으로 로그인한 뒤 **마이페이지 → 소셜 계정 연결**에서 카카오·네이버를 연결할 수 있습니다. 연결 시작 후 외부 로그인으로 본인 소유를 확인하며, 연결·해제 내역은 감사 로그에 남깁니다. 이미 다른 회원에게 연결된 소셜 계정은 가져올 수 없습니다. 소셜 로그인만 사용하는 회원은 마지막 로그인 수단을 해제할 수 없습니다. 같은 이메일이라는 이유만으로 별도 계정을 자동 병합하지는 않습니다.

실제 API 키를 사용한 카카오 지도·카카오 로그인·네이버 로그인 왕복 동작은 검증하지 않았습니다. 서비스 등록·심사·허용 도메인·동의 항목은 해당 개발자 콘솔에서 설정해야 합니다.

## 테스트·빌드

```bash
./mvnw test
./mvnw clean package
java -jar target/clubmate-0.0.1-SNAPSHOT.jar
```

테스트는 H2 MySQL 호환 모드로 동작하며 별도 MySQL이나 외부 API 키가 필요 없습니다. 권한, 관리자 양도·방출·신고, 동시 정원 신청과 FIFO 승급, 이체·환불 상태, 다른 월의 입금과 환불, 반복 일정 중복 방지, 노쇼, 배정·회전 공정성, XLSX 구조를 검증합니다. H2 통과가 실제 MySQL 검증을 대체하지는 않습니다. MySQL 8.4.11의 별도 임시 서버에서 동시성 68회(이벤트 35·회원/권한 30·소셜 중복가입 3)를 통과했습니다. 기존 DB에 접근하지 않고 매 테스트마다 별도 스키마를 생성·제거했습니다. 제공된 Docker 구성 자체의 실행은 검증하지 않았습니다. 재현·수정 내용은 [동시성 검증 보고서](docs/CONCURRENCY.md)를 참고하세요.

선택적으로 Java 21 기반 컨테이너 이미지를 만들 수 있습니다.

```bash
docker build -t clubmate:local .
```

`Dockerfile`은 Maven 빌드 단계를 포함합니다. 위 이미지 빌드는 테스트 실행을 생략하므로 별도로 테스트를 수행하세요. `compose.yaml`은 MySQL만 실행합니다. 앱 컨테이너를 별도 배포할 때는 DB에 접근 가능한 네트워크와 `DB_URL`을 지정해야 하며, 앱 컨테이너의 `localhost`는 MySQL 컨테이너를 의미하지 않습니다.

## 실서비스 전 준비 사항

현재 코드는 핵심 운영 흐름을 검토하고 확장할 수 있는 초기 제품입니다. 플랫폼 유료 이용권, 광고 운영, 자동 정기결제와 무료/유료 등급별 사용량 제한은 구현하지 않았으며 현재 기능은 등급별 과금 없이 동작합니다.

실서비스 배포 전에는 아래 작업이 필요합니다.

- HTTPS 적용, `COOKIE_SECURE=true`, 프록시 전달 헤더·OAuth 리다이렉트·세션 만료 확인
- 외부 비밀 저장소로 DB·OAuth 자격 증명 관리, 배포 환경별 DB 권한과 네트워크 제한
- 로그인·가입·신고·게시글 작성의 요청 빈도 제한과 봇 대응
- 이메일 소유 확인, 비밀번호 찾기·재설정, 계정 탈퇴·개인정보 파기와 보존 정책
- DB 자동 백업과 복구 연습, 오류·스케줄러 실패 관측, 대용량 조회의 페이지 처리
- 실제 MySQL 부하·동시성 검사, 실제 소셜 앱과 지도 키를 사용한 연동 검사
- 약관·개인정보 처리방침·운영 규정·참가 취소와 환불 규정 마련

세션은 기본 서버 메모리에 저장됩니다. 여러 앱 서버를 운영하려면 세션 공유 또는 고정 세션 구성이 필요합니다. 스케줄러는 실행 중인 서버에 의존하므로 서버 중단 중에는 알림이 발송되지 않으며, 여러 인스턴스 운영 시 작업 실행 전략과 DB 잠금·모니터링을 점검해야 합니다.

## 파일 안내

```text
src/main/java/kr/clubmate/
  controller/              URL · JSON 입출력만 (ClubController, BoardController, AdminController, EventController …)
  service/                 업무 규칙 · SQL · 트랜잭션 · 잠금 (ClubService, BoardService, AdminService, AccountService, EventService …)
  dto/                     요청 DTO + @Valid 검사 (RegisterRequest, ClubRequest, PostRequest, CommentRequest, ReportRequest)
  domain/                  DB 없는 규칙과 값 (Actor, Attachment, MatchPlanner, EventSpaces)
  repository/              MySQL 접근 (Db, JdbcTemplate)
  config/                  보안 · 로그 인터셉터 · 시작 점검 (SecurityConfig, RequestLogInterceptor, WebConfig, MySqlSchemaCheck)
  common/                  입력 검증 · 이름 규칙 · 오류 응답 (Input, OneOf, Names, ApiErrors)
  ai/                      Gemini 호출 (GeminiGateway, AiRequestBudget)
  demo/                    demo 프로필 시연 데이터
src/main/resources/static/  한국어 반응형 웹 화면
database/                  MySQL 테이블의 원본 (schema.sql, 계정 만들기, 조회 예시) — Workbench에서 실행
src/test/resources/db/      테스트용 H2 DB를 만드는 V1~V10 스크립트 (서비스 실행에는 안 씀)
src/test/                  H2 기반 핵심 동작 테스트
docs/ARCHITECTURE.md        권한·상태·주요 API·ER 구조
.run/                      IntelliJ 실행 구성 Clubmate (demo) — 비밀번호 없음
local.properties.example   DB 비밀번호 양식 (복사해서 local.properties 로, 깃에 안 올라감)
.env.example               환경변수 예시
compose.yaml               로컬 MySQL 8.4
Dockerfile                 선택적 앱 이미지 빌드
```

구조와 상태 전이는 [ARCHITECTURE.md](docs/ARCHITECTURE.md)에 정리했습니다.

## 동시성 및 종목 입력 회귀 검증

모든 클럽 변경은 `READ_COMMITTED` 트랜잭션에서 클럽 → 운동 → 관련 행 순서로 잠급니다. `src/test/java/kr/clubmate/TestDatabases.java`는 기본 H2, 명시적으로 `MYSQL_CONCURRENCY_TEST=true`인 경우에만 별도 MySQL 테스트 서버를 사용합니다. UUID가 붙은 `clubmate_race_` 테스트 스키마만 생성·제거하며 실제 서비스 DB URL을 받지 않습니다.

```bash
node --test src/test/frontend/sport-ui.test.cjs
MYSQL_CONCURRENCY_TEST=true MYSQL_TEST_PORT=13306 MYSQL_TEST_USERNAME=root ./mvnw -Dtest=EventConcurrencyTests,CoreConcurrencyTests,SocialConcurrencyTests test
```

MySQL 테스트는 새 테스트 스키마 생성·삭제 권한이 있는 전용 테스트 서버에서만 실행하세요. `MYSQL_TEST_PASSWORD`로 해당 서버 암호를 전달할 수 있습니다. 브라우저 회귀 테스트는 추가 Node.js 환경이 있을 때 실행하며, 서비스 실행에는 Node.js가 필요 없습니다. V2 마이그레이션은 기존 불필요 급수·포지션만 정리하고 회원·운동·입금 기록은 보존합니다.

## 클럽 운동 주소 입력

클럽 생성·수정 화면의 소개 아래에서 운동 장소 주소를 입력합니다. 장소명은 선택 사항이며 위도·경도는 직접 입력하지 않습니다. 주소는 클럽 소개에 표시되고 새 운동·정기 일정의 기본 장소에 반영됩니다. V4 마이그레이션은 기존 장소 정보를 주소로 이어받으며, 주소를 직접 바꾸면 이전 지도 위치는 초기화합니다.

## 이메일·닉네임·클럽명 중복 방지

회원가입의 이메일·닉네임, 프로필의 닉네임, 클럽 생성·수정의 클럽명에 `중복 확인` 버튼이 있습니다. 입력을 바꾸면 이전 결과가 초기화되며 저장 시 서버에서 다시 검사합니다. 닉네임과 클럽명은 사이트 전체에서 고유합니다. 본인 닉네임과 본인이 관리하는 클럽의 현재 이름은 그대로 저장할 수 있습니다.

이름은 유니코드 NFKC·공백 정리 후 저장하고, 이메일은 앞뒤 공백을 제거하고 소문자로 저장합니다. 대소문자 차이는 중복으로 처리하며 MySQL에서는 원본 열과 같은 정렬 규칙을 사용합니다. DB 유일 인덱스와 이름 변경 잠금으로 동시 요청도 차단합니다. 기존 클럽 변경은 클럽 잠금 → `GLOBAL_NAMES` 순서이고 기존 클럽을 이 역순으로 잠그지 않습니다.

V5 마이그레이션은 기존 닉네임·클럽명 중복에서 먼저 등록된 이름을 유지하고 나중 이름에 ` (2)` 등의 번호를 붙입니다. 기존 회원·클럽 ID와 연결 기록은 유지합니다. 기존 이메일이 정규화 기준으로 중복된 경우에는 이메일을 자동 변경하지 않고 마이그레이션을 중단합니다. 상단 로그인 이름 옆에 로그아웃을 표시하며 알림에는 종 모양 SVG 아이콘을 사용합니다. 자세한 검증 결과는 [FINAL_CHECK.md](docs/FINAL_CHECK.md)를 참고하세요.

```bash
./mvnw -Dtest=NameUniquenessTests,NameMigrationTests,NameSecurityTests test
MYSQL_CONCURRENCY_TEST=true MYSQL_TEST_PORT=13306 MYSQL_TEST_USERNAME=root ./mvnw -Dtest=NameUniquenessTests,NameMigrationTests,NameSecurityTests test
```

## 운동 시작 전후 화면 순서

운동 상세 화면은 시작 전에는 `이번 운동 안내`를 먼저 표시합니다. 시작 시각이 되면 `코트 · 팀 · 로테이션`이 본문 맨 위로 이동해 운영진이 바로 자동 배정·라운드 운영을 할 수 있습니다. 안내와 참석·입금·출석 관리는 아래에 계속 표시합니다. 종료 처리 전에는 코트 우선 화면을 유지하고, 종료 완료·운동 취소 후에는 안내가 먼저 표시됩니다.

화면을 열어 둔 상태에서도 시작 시각에 맞춰 순서를 바꾸며, 페이지 전체를 다시 불러오지 않아 열린 입력창과 선택한 라운드를 유지합니다. 화면에서 다른 운동이나 메뉴로 이동하면 이전 운동의 전환 예약을 정리합니다.

## 휴식 명단과 간단한 배치 이동

코트 영역에는 경기·레슨 코트만 표시하고, 휴식 인원은 오른쪽 `운동 전 확인해 주세요` 아래의 작은 명단으로 표시합니다. 선택한 라운드에 맞춰 명단과 인원수가 함께 바뀌며, 운영진은 휴식 명단에서도 `이동`을 누를 수 있습니다.

배치 이동 창에서는 이동할 코트·구장 또는 휴식 구역을 고릅니다. 배치 구분·팀·그룹 이름은 서버가 자동으로 정합니다. 풋살에서는 포지션을 선택하거나 자동 선택할 수 있습니다. 자동 이동 요청은 `auto_place: true`를 사용하며, 클럽·운동 잠금 안에서 목적지 종류와 팀별 남은 정원을 다시 확인합니다. 정원·레슨 신청·골키퍼 중복 등 조건이 맞지 않으면 기존 배치를 보존하고 이동 사유를 안내합니다. 기존 category·side를 명시하는 배치 API도 유지합니다.

## 다음 투입 · 일괄 출석 · 탈퇴 시 클럽 삭제 · 흑백 화면

- **다음 투입**: 운동 상세 오른쪽에 `다음 투입` 명단이 있습니다. 운영진이 휴식 인원의 `이동`에서 `다음 투입`을 고르면 옮긴 순서대로 번호가 붙고, 명단의 `투입`으로 코트·구장에 넣을 수 있습니다. 서버에는 휴식(`REST`) 배정의 `resource_label='다음 투입'`으로 저장하므로 DB 구조 변경은 없습니다. `휴식 구역`·`다음 투입`은 공간 이름으로 쓸 수 없습니다. 코트·구장 인원 설정은 그 아래 접힌 패널로 옮겼습니다.
- **라운드**: 라운드 탭과 여러 라운드 생성은 농구에서만 표시됩니다. 다른 종목은 단일 배정(코트·인원 배정)이고, 풋살은 기본 구장 1개에 정원을 0명부터 원하는 인원까지 정할 수 있습니다.
- **일괄 출석**: 체크박스 선택 출석에 더해 `대상 N명 모두 출석` 버튼으로, 입금 확인이 끝났거나 무료인 참석 확정·출석 미확인 회원을 한 번에 출석 처리합니다. 실행 전 확인 창이 뜹니다.
- **탈퇴 시 클럽 삭제**: 클럽에 관리자 혼자 남으면 클럽 설정의 버튼이 `클럽 탈퇴 (클럽 삭제)`로 바뀌고, 탈퇴하면 클럽이 함께 삭제(폐쇄)됩니다. 미확인 입금·환불이 있으면 먼저 정리해야 하고, 지난 운동·입금 기록은 남습니다.
- **흑백 화면**: 화면 색상은 흰색·검은색과 회색 단계만 사용합니다. 카카오·네이버 로그인 버튼은 각 서비스의 디자인 가이드에 따라 원래 색을 유지합니다.
- **신고 검토 보조·장비 추천**: `GEMINI_API_KEY`를 설정하면 Gemini가 신고를 광고·욕설·사기 의심·기타로 분류하고 한 줄 요약을 남깁니다. 자동 삭제는 없고, 조치는 전체 관리자가 직접 결정합니다. 장비 추천은 Gemini가 예산·수준에 맞는 품목과 대략적인 가격대를 제안하고, 등록 상품·제휴 링크는 섞지 않습니다. 키가 없으면 신고 검토는 규칙 기반 분류로 동작하고, 장비 추천은 "추천할 수 없어요" 안내를 보여 줍니다(장비 목록의 조건 검색은 키 없이 동작).

## 코트 화면 (`#/events/{id}/court`)

운동 시작 시각이 지나면 운동 페이지의 코트 영역 맨 위에 `코트 화면 열기` 배너가 크게 표시됩니다. 시작 전에는 운영진이 작은 `코트 화면 (미리 배정)` 링크로 들어가 미리 배정할 수 있습니다. 운동 페이지에서 자동으로 이동하지는 않으므로, 입금·출석 처리 중이던 입력은 유지됩니다.

- 코트 카드(정원 / 현재 인원, A·B팀), `출석 · 미배정`, `다음 투입`(순서 번호), `휴식`, `아직 출석 전` 명단을 한 화면에 보여 줍니다.
- 운영진은 회원을 누른 뒤 옮길 코트나 영역을 누르면 이동하고, 회원을 누른 뒤 다른 자리의 회원을 누르면 두 사람의 자리를 바꿉니다. 이동은 기존 `auto_place` 배치 API를 그대로 사용하므로 정원·팀·레슨·GK 검사가 똑같이 적용됩니다.
- `아직 출석 전` 명단의 `출석` 버튼으로 도착한 회원을 바로 출석 처리합니다.
- `출석자 자동 배정`은 `/assign`에 `present_only: true`를 보내 **출석(PRESENT) 처리된 회원만** 배정합니다. 기존 자동 배정(운동 페이지)은 이전처럼 출석 미확인 회원도 포함합니다.
- 일반 회원은 같은 화면을 읽기 전용으로 보고, 본인 이름에 `(나)`가 표시됩니다.
- 자리 바꾸기는 여러 번의 이동 요청으로 처리됩니다. 중간에 정원 등의 이유로 실패하면 그때까지의 이동만 반영되고 화면이 다시 표시됩니다.

## 체육관 대관 (`#/gyms`)

- **체육관 운영자 신청**: `#/gyms/manage`에서 상호, 사업자등록번호, 대표자, 연락처로 신청합니다. 사업자등록번호는 국세청 체크섬으로 형식만 확인하고, 실제 사업자 여부는 전체 관리자가 확인합니다.
- **전체 관리자 승인**: 관리자 화면의 '체육관 운영자 승인'에서 승인 · 반려(사유 필수) · 정지합니다. 정지하면 그 운영자의 체육관이 목록에서 숨겨집니다.
- **체육관 · 대여료 등록**: 승인된 운영자만 체육관을 올리고 코트 1면 · 1시간 대여료, 코트 수, 운영 시간을 정합니다. 대여료를 바꿔도 이미 접수된 신청 금액은 그대로입니다.
- **대관 신청**: 로그인한 회원이 날짜 · 시작 시간 · 이용 시간 · 코트 수를 고르면 서버가 금액을 계산합니다. 운영자가 승인 · 거절하고, 결과는 알림으로 갑니다. 승인할 때 겹치는 시간의 코트 수를 다시 확인해 초과 예약을 막습니다.
- 결제는 앱에서 하지 않고 체육관과 직접 진행합니다.

## 알림 읽음과 불참·노쇼 알림

- 알림함을 열면 새 알림이 읽음으로 바뀌고 메뉴의 숫자가 사라집니다.
- 운영진이 출석을 불참 또는 노쇼로 바꾸면 해당 회원에게 알림이 갑니다. 같은 상태로 다시 저장하면 보내지 않습니다.

