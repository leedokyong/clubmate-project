package kr.clubmate;

import org.flywaydb.core.Flyway;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MatchProfileMigrationTests {
    @Test
    void upgradesLegacyProfilesAndPreventsUnsupportedAttributesAtStorageLevel() {
        try (HikariDataSource source = new HikariDataSource()) {
        source.setJdbcUrl("jdbc:h2:mem:sport_policy_" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        source.setUsername("sa");
        source.setPassword("");
        Flyway.configure().dataSource(source).target("1").load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(source);
        jdbc.update("insert into app_users(id,name,email,password_hash) values(1,'이전 회원','legacy@test.local','test')");
        jdbc.update("insert into clubs(id,name,sport,region) values(1,'풋살 클럽','FUTSAL','서울'),(2,'배드민턴 클럽','BADMINTON','서울')");
        jdbc.update("insert into memberships(club_id,user_id,status,skill_grade) values(1,1,'ACTIVE','A'),(2,1,'ACTIVE','B')");
        jdbc.update("""
                insert into sport_profiles(user_id,sport,grade,primary_position,secondary_position)
                values(1,'FUTSAL','A','GK','GK'),(1,'RUNNING','D','MF','DF'),
                      (1,'TENNIS','B','FW',''),(1,'BADMINTON','Z','','')
                """);

        Flyway.configure().dataSource(source).load().migrate();

        assertNull(jdbc.queryForObject("select grade from sport_profiles where sport='FUTSAL'", String.class));
        assertEquals("GK", jdbc.queryForObject("select primary_position from sport_profiles where sport='FUTSAL'", String.class));
        assertEquals("", jdbc.queryForObject("select secondary_position from sport_profiles where sport='FUTSAL'", String.class));
        assertNull(jdbc.queryForObject("select grade from sport_profiles where sport='RUNNING'", String.class));
        assertEquals("", jdbc.queryForObject("select primary_position from sport_profiles where sport='RUNNING'", String.class));
        assertEquals("", jdbc.queryForObject("select secondary_position from sport_profiles where sport='RUNNING'", String.class));
        assertEquals("B", jdbc.queryForObject("select grade from sport_profiles where sport='TENNIS'", String.class));
        assertEquals("", jdbc.queryForObject("select primary_position from sport_profiles where sport='TENNIS'", String.class));
        assertNull(jdbc.queryForObject("select grade from sport_profiles where sport='BADMINTON'", String.class));
        assertNull(jdbc.queryForObject("select skill_grade from memberships where club_id=1", String.class));
        assertEquals("B", jdbc.queryForObject("select skill_grade from memberships where club_id=2", String.class));

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("update sport_profiles set grade='A' where sport='FUTSAL'"));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("update sport_profiles set primary_position='GK' where sport='RUNNING'"));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("update sport_profiles set secondary_position='GK' where sport='FUTSAL'"));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("update memberships set skill_grade='Z' where club_id=2"));
        }
    }
}
