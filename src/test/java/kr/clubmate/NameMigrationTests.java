package kr.clubmate;

import kr.clubmate.repository.*;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.junit.jupiter.api.Assertions.*;

class NameMigrationTests {
    @Test
    void v5KeepsLegacyAccountsClubRelationsAndRecordsWhileResolvingExistingDuplicateNames() {
        try (TestDatabases database = TestDatabases.openAt("4")) {
            Db db = database.db();
            db.update("""
                    insert into app_users(id,name,email,password_hash) values
                    (1,'Runner','owner1@test.local','keep-hash-1'),
                    (2,' runner ','owner2@test.local','keep-hash-2'),
                    (3,'Ｒｕｎｎｅｒ','owner3@test.local','keep-hash-3'),
                    (4,'Runner (2)','owner4@test.local','keep-hash-4'),
                    (5,'Unique Email A','dupe@test.local','keep-hash-5'),
                    (6,'Unique Email B','another@test.local','keep-hash-6')
                    """);
            db.update("""
                    insert into clubs(id,name,sport,region) values
                    (1,'Court Club','BADMINTON','서울'),(2,' court club ','FUTSAL','서울'),
                    (3,'Ｃｏｕｒｔ　Ｃｌｕｂ','TENNIS','서울'),(4,'Court Club (2)','RUNNING','서울')
                    """);
            for (long id = 1; id <= 4; id++) {
                db.insert("insert into memberships(club_id,user_id,role,status) values(?,?,'OWNER','ACTIVE')", id, id);
                db.insert("insert into membership_periods(club_id,user_id,role,joined_at) values(?,?,'OWNER','2026-01-01 12:00:00')", id, id);
            }
            db.insert("insert into posts(club_id,user_id,type,title,body) values(2,2,'NOTICE','보존할 공지','기존 게시글 내용')");
            long event = db.insert("""
                    insert into events(club_id,title,sport,starts_at,ends_at,capacity,cancel_until,promotion_until,payment_due)
                    values(3,'기존 운동','TENNIS','2035-01-01 20:00:00','2035-01-01 22:00:00',4,
                           '2035-01-01 18:00:00','2035-01-01 18:00:00','2035-01-01 18:00:00')
                    """);
            db.insert("insert into registrations(event_id,user_id,status,payment_status,amount) values(?,3,'CONFIRMED','CONFIRMED',5000)", event);

            Flyway.configure().dataSource(database.dataSource()).locations("classpath:db/migration").load().migrate();

            assertEquals(6, count(db, "select count(*) n from app_users"));
            assertEquals(6, count(db, "select count(distinct nickname_key) n from app_users"));
            assertEquals(6, count(db, "select count(distinct email_key) n from app_users"));
            assertEquals(4, count(db, "select count(*) n from clubs"));
            assertEquals(4, count(db, "select count(distinct club_name_key) n from clubs"));
            assertEquals("Runner", db.one("select name from app_users where id=1").get("name"));
            assertEquals("Court Club", db.one("select name from clubs where id=1").get("name"));
            assertEquals("dupe@test.local", db.one("select email from app_users where id=5").get("email"));
            assertNotEquals("runner", db.one("select nickname_key from app_users where id=2").get("nickname_key"));
            assertNotEquals("runner", db.one("select nickname_key from app_users where id=3").get("nickname_key"));
            assertEquals("keep-hash-2", db.one("select password_hash from app_users where id=2").get("password_hash"));
            assertEquals(4, count(db, "select count(*) n from memberships where club_id=user_id and role='OWNER'"));
            assertEquals(4, count(db, "select count(*) n from membership_periods where club_id=user_id and left_at is null"));
            assertEquals("기존 게시글 내용", db.one("select body from posts where club_id=2 and user_id=2").get("body"));
            assertEquals(5000L, Db.id(db.one("select amount from registrations where event_id=? and user_id=3", event), "amount"));
            assertEquals("CONFIRMED", db.one("select payment_status from registrations where event_id=? and user_id=3", event).get("payment_status"));

            assertThrows(DataIntegrityViolationException.class,
                    () -> db.insert("insert into app_users(name,email,password_hash) values(' rUnNeR ','fresh-name@test.local','test')"));
            assertThrows(DataIntegrityViolationException.class,
                    () -> db.insert("insert into app_users(name,email,password_hash) values('Fresh Nickname',' DUPE@test.local ','test')"));
            assertThrows(DataIntegrityViolationException.class,
                    () -> db.insert("insert into clubs(name,sport,region) values(' COURT CLUB ','BADMINTON','서울')"));
        }
    }

    @Test
    void preexistingNormalizedDuplicateEmailsStopMigrationBeforeAnyIdentityIsChanged() {
        try (TestDatabases database = TestDatabases.openAt("4")) {
            Db db = database.db();
            db.insert("insert into app_users(name,email,password_hash) values(' First Name ','same@test.local','keep-first-hash')");
            db.insert("insert into app_users(name,email,password_hash) values(' Second Name ',' SAME@test.local ','keep-second-hash')");
            assertThrows(org.flywaydb.core.api.FlywayException.class,
                    () -> Flyway.configure().dataSource(database.dataSource()).locations("classpath:db/migration").load().migrate());
            assertEquals(2, count(db, "select count(*) n from app_users"));
            assertEquals(" First Name ", db.one("select name from app_users where email='same@test.local'").get("name"));
            assertEquals(" SAME@test.local ", db.one("select email from app_users where password_hash='keep-second-hash'").get("email"));
            assertEquals(" Second Name ", db.one("select name from app_users where password_hash='keep-second-hash'").get("name"));
        }
    }
    private int count(Db db, String sql) { return ((Number) db.one(sql).get("n")).intValue(); }
}
