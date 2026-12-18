# 이클립스(Eclipse)에서 실행하기

이 프로젝트는 Maven 프로젝트라서 이클립스에서 그대로 열 수 있습니다.
이클립스용 설정 파일(`.project`, `.classpath`, `.settings/`)과 실행 구성(`Clubmate (demo).launch`)이 들어 있습니다.

## 필요한 것
- **Eclipse 2023-12 이상** (Java 21 지원) — "Eclipse IDE for Enterprise Java and Web Developers" 또는 Spring Tools 권장
- **JDK 21**
- **MySQL 8** (2_DB 폴더의 SQL 실행)

## 1. DB 준비 (MySQL Workbench)
`2_DB` 폴더의 파일을 순서대로 실행합니다.
1. `00_create_database_and_user.sql` (root 로, `여기에_비밀번호` 를 원하는 비밀번호로 바꿔서)
2. `schema.sql` (테이블 25개)
3. `data_demo.sql` (시연 데이터)

## 2. 프로젝트 가져오기
1. 이클립스 메뉴 **File → Import… → Maven → Existing Maven Projects** → Next
2. Root Directory 에 `clubmate` 폴더(pom.xml 이 있는 폴더) 선택 → Finish
   - 또는 **General → Existing Projects into Workspace** 로 가져와도 됩니다 (`.project` 포함).
3. 처음에는 Maven 라이브러리를 내려받느라 1~3분 걸립니다 (오른쪽 아래 진행 표시).
4. 빨간 오류 표시가 남아 있으면: 프로젝트 우클릭 → **Maven → Update Project…** (Alt+F5) → OK

JDK 21 이 이클립스에 등록되어 있지 않으면:
**Window → Preferences → Java → Installed JREs → Add…** 로 JDK 21 을 추가하고 체크합니다.

## 3. DB 비밀번호 파일 만들기
`clubmate` 폴더의 `local.properties.example` 을 복사해서 `local.properties` 로 이름을 바꾸고,
`DB_PASSWORD=` 뒤에 1번에서 정한 비밀번호를 적습니다.

## 4. 실행
- **Run → Run Configurations… → Java Application → `Clubmate (demo)`** → Run
  - 또는 `src/main/java/kr/clubmate/ClubmateApplication.java` 우클릭 → Run As → Java Application
    (이 경우 Arguments 탭 VM arguments 에 `-Dspring.profiles.active=demo` 추가)
- 콘솔에 `Started ClubmateApplication` 이 보이면 브라우저에서 **http://localhost:8080** 접속
- 로그인 창의 시연 계정 버튼 사용 (비밀번호 모두 `Clubmate123!`)

## 자주 나는 문제
| 증상 | 해결 |
|---|---|
| 한글이 깨짐 | 프로젝트 우클릭 → Properties → Resource → Text file encoding 이 UTF-8 인지 확인 (기본으로 설정해 둠) |
| `MySQL에 CLUBMATE 테이블이 없거나 예전 구조입니다` | 1번 DB 준비의 `schema.sql` 실행 |
| `Access denied for user 'clubmate'` | `local.properties` 의 `DB_PASSWORD` 확인 |
| `release version 21 not supported` | JDK 21 등록 (2번 참고) |
| 8080 포트 사용 중 | 실행 중인 다른 서버 종료, 또는 VM arguments 에 `-Dserver.port=8081` 추가 |
