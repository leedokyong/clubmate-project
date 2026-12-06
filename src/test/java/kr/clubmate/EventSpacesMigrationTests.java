package kr.clubmate;

import kr.clubmate.repository.*;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EventSpacesMigrationTests {
    @Test void backfillsLegacySpaceNumbersLabelsAndCapacitiesWithoutTouchingOldRounds() {
        try (TestDatabases database = TestDatabases.openAt("5")) {
            Db db = database.db();
            long user = db.insert("insert into app_users(name,email,password_hash) values('이전 공간 회원','legacy-space@test.local','unused')");
            long club = db.insert("insert into clubs(name,sport,region) values('이전 공간 클럽','FUTSAL','서울')");
            long event = db.insert("""
                    insert into events(club_id,title,sport,starts_at,ends_at,capacity,courts,court_capacity,cancel_until,promotion_until,payment_due)
                    values(?,'이전 운동','FUTSAL','2099-01-01 20:00:00','2099-01-01 22:00:00',40,2,17,
                           '2099-01-01 18:00:00','2099-01-01 18:00:00','2099-01-01 20:00:00')
                    """, club);
            long assignment = db.insert("insert into assignments(event_id,round_no,user_id,resource_label,category,side) values(?,3,?,'1번 구장','GAME','A')", event, user);
            Flyway.configure().dataSource(database.dataSource()).locations("classpath:db/migration").load().migrate();
            var spaces = db.all("select * from event_spaces where event_id=? order by space_no", event);
            assertEquals(2, spaces.size()); assertEquals("1번 구장", spaces.getFirst().get("label")); assertEquals("2번 구장", spaces.getLast().get("label"));
            assertEquals(17L, Db.id(spaces.getFirst(), "capacity")); assertEquals(17L, Db.id(spaces.getLast(), "capacity"));
            assertEquals(assignment, Db.id(db.one("select id from assignments where event_id=? and round_no=3", event), "id"));
            assertEquals(user, Db.id(db.one("select user_id from assignments where id=?", assignment), "user_id"));
        }
    }
}
