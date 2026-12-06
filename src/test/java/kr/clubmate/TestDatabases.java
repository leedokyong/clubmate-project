package kr.clubmate;

import kr.clubmate.repository.*;

import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.*;
import java.util.*;

/** Opt-in integration fixture: never accepts an existing application database. */
final class TestDatabases implements AutoCloseable {
    private final HikariDataSource source;
    private final boolean mysql;
    private final String database;
    private final String adminUrl;
    private final Properties credentials;
    private boolean closed;

    static TestDatabases open() { return new TestDatabases(null); }
    static TestDatabases openAt(String targetVersion) { return new TestDatabases(targetVersion); }
    private TestDatabases(String targetVersion) {
        mysql="true".equalsIgnoreCase(System.getenv("MYSQL_CONCURRENCY_TEST"));
        database="clubmate_race_"+UUID.randomUUID().toString().replace("-","");
        credentials=new Properties();
        source=new HikariDataSource();source.setMaximumPoolSize(8);source.setMinimumIdle(2);source.setTransactionIsolation("TRANSACTION_REPEATABLE_READ");
        if(mysql) {
            String host=environment("MYSQL_TEST_HOST","127.0.0.1");
            int port=Integer.parseInt(environment("MYSQL_TEST_PORT","13306"));
            if(!host.matches("[a-zA-Z0-9.:-]+")||port<1||port>65535)throw new IllegalArgumentException("잘못된 테스트 MySQL 호스트·포트입니다.");
            adminUrl="jdbc:mysql://"+host+":"+port+"/?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Seoul&allowPublicKeyRetrieval=true&useSSL=false";
            credentials.setProperty("user",environment("MYSQL_TEST_USERNAME","root"));credentials.setProperty("password",environment("MYSQL_TEST_PASSWORD",""));
            try(Connection admin=DriverManager.getConnection(adminUrl,credentials);Statement sql=admin.createStatement()) {sql.execute("CREATE DATABASE `"+database+"` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");}
            catch(SQLException e){source.close();throw new IllegalStateException("일회용 MySQL 동시성 테스트 DB를 만들 수 없습니다.",e);}
            source.setJdbcUrl(adminUrl.replace("/?","/"+database+"?"));source.setUsername(credentials.getProperty("user"));source.setPassword(credentials.getProperty("password"));
        }else {
            adminUrl=null;source.setJdbcUrl("jdbc:h2:mem:"+database+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000");source.setUsername("sa");source.setPassword("");
        }
        try {
            var migrations=Flyway.configure().dataSource(source).locations("classpath:db/migration");
            if(targetVersion!=null)migrations.target(targetVersion);
            migrations.load().migrate();
        }
        catch(RuntimeException failed){close();throw failed;}
    }
    HikariDataSource dataSource(){return source;}
    Db db(){return new Db(new JdbcTemplate(source));}
    String engine(){return mysql?"MySQL":"H2";}
    private static String environment(String name,String fallback){return Objects.requireNonNullElse(System.getenv(name),fallback);}
    @Override public void close(){
        if(closed)return;closed=true;source.close();
        if(mysql){
            // database is generated locally and is never sourced from an application URL.
            if(!database.matches("clubmate_race_[a-f0-9]{32}"))throw new IllegalStateException("Unsafe test database identifier");
            try(Connection admin=DriverManager.getConnection(adminUrl,credentials);Statement sql=admin.createStatement()){sql.execute("DROP DATABASE `"+database+"`");}
            catch(SQLException e){throw new IllegalStateException("일회용 테스트 DB 정리에 실패했습니다: "+database,e);}
        }
    }
}
