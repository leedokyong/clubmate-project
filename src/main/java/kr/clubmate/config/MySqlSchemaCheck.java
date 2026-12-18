package kr.clubmate.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 서버가 켜질 때 MySQL에 CLUBMATE 테이블이 준비돼 있는지 확인합니다.
 * 테이블은 서버가 만들지 않고 MySQL(database/schema.sql)에서 관리하므로,
 * 없으면 알아보기 쉬운 한국어 안내와 함께 바로 멈춥니다.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)   // 시연 데이터 등 다른 시작 작업보다 먼저 확인합니다.
public class MySqlSchemaCheck implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    public MySqlSchemaCheck(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override public void run(ApplicationArguments args) {
        // 가장 최근에 추가된 컬럼(게시판 권한, 성별, 첨부파일, 사업자등록증)까지 있는지 보면 예전 구조인지도 알 수 있습니다.
        Integer found = jdbc.execute((ConnectionCallback<Integer>) connection -> {
            var meta = connection.getMetaData();
            int n = 0;
            for (String[] column : new String[][]{{"clubs", "board_policy"}, {"app_users", "gender"}, {"post_attachments", "stored_name"}, {"gym_operator_documents", "stored_name"}})
                try (var rs = meta.getColumns(connection.getCatalog(), connection.getSchema(), column[0], column[1])) {
                    if (rs.next()) n++;
                }
            return n;
        });
        if (found == null || found < 4)
            throw new IllegalStateException("""

                    MySQL에 CLUBMATE 테이블이 없거나 예전 구조입니다.
                    MySQL Workbench에서 database/schema.sql 을 실행한 뒤 서버를 다시 켜 주세요.
                    (처음이라면 database/00_create_database_and_user.sql 부터 실행합니다. 자세한 순서: database/README.md)
                    """);
    }
}
