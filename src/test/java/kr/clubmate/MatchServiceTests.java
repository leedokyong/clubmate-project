package kr.clubmate;

import kr.clubmate.service.*;
import kr.clubmate.domain.*;
import kr.clubmate.repository.*;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:matching;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa", "spring.datasource.password=", "clubmate.demo=false"
})
class MatchServiceTests {
    @Autowired Db db;
    @Autowired MatchService service;
    @Autowired EventSpacesService spaces;
    long owner;
    long club;
    String ownerEmail;

    @BeforeEach
    void setup() {
        ownerEmail = "matching-owner-" + UUID.randomUUID() + "@test.local";
        owner = user("운영자", ownerEmail);
        club = db.insert("insert into clubs(name,sport,region) values(?,'BADMINTON','서울')", "매칭 테스트 클럽-" + UUID.randomUUID().toString().substring(0, 8));
        db.insert("insert into memberships(club_id,user_id,role,status) values(?,?,'OWNER','ACTIVE')", club, owner);
        login(ownerEmail);
    }

    @AfterEach
    void clearActor() { SecurityContextHolder.clearContext(); }

    @Test
    void savesSportProfileWithoutNullPositionsAndPreservesOfficialGrade() {
        service.updateSport(Map.of("sport", "BADMINTON", "grade", "B", "primary_position", "", "secondary_position", ""));
        assertEquals("B", db.one("select grade from sport_profiles where user_id=?", owner).get("grade"));
        service.updateOfficialGrade(club, owner, Map.of("grade", "D"));
        service.updateSport(Map.of("sport", "BADMINTON", "grade", "A"));
        assertEquals("D", db.one("select skill_grade from memberships where club_id=? and user_id=?", club, owner).get("skill_grade"));
        assertEquals("A", db.one("select grade from sport_profiles where user_id=?", owner).get("grade"));
        assertEquals(1, db.all("select id from audit_logs where club_id=? and action='MEMBER_SKILL_CHANGED'", club).size());
        assertThrows(ResponseStatusException.class,
                () -> service.updateSport(Map.of("sport", "FUTSAL", "grade", "C", "primary_position", "GK", "secondary_position", "GK")));
    }

    @Test
    void automaticAllocationUsesOfficialClubGradesInsteadOfSelfReportedGrades() {
        long event = event(2);
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            long id = participant(event, "ACTIVE", "CONFIRMED", "UNCHECKED");
            ids.add(id);
            db.insert("insert into sport_profiles(user_id,sport,grade) values(?,'BADMINTON','A')", id);
            db.update("update memberships set skill_grade=? where club_id=? and user_id=?", i < 4 ? "A" : "E", club, id);
        }
        service.generate(event, Map.of("rounds", 1, "mode", "SIMILAR"));
        Set<Long> high = new HashSet<>(ids.subList(0, 4));
        for (String resource : List.of("1번 코트", "2번 코트")) {
            List<Map<String, Object>> court = db.all("select user_id from assignments where event_id=? and resource_label=?", event, resource);
            assertEquals(4, court.size());
            long strong = court.stream().filter(row -> high.contains(Db.id(row, "user_id"))).count();
            assertTrue(strong == 0 || strong == 4, "official E players must remain distinct despite self-reported A");
        }
    }

    @Test
    void excludesWaitlistedCancelledExpelledAbsentAndNoShowRegistrations() {
        long event = event(1);
        participant(event, "ACTIVE", "CONFIRMED", "NOSHOW");
        participant(event, "ACTIVE", "CONFIRMED", "ABSENT");
        participant(event, "ACTIVE", "WAITLIST", "UNCHECKED");
        participant(event, "ACTIVE", "CANCELLED", "UNCHECKED");
        participant(event, "EXPELLED", "CONFIRMED", "UNCHECKED");
        long eligible = participant(event, "ACTIVE", "CONFIRMED", "PRESENT");
        service.generate(event, Map.of("rounds", 1, "mode", "BALANCED"));
        List<Map<String, Object>> rows = db.all("select * from assignments where event_id=?", event);
        assertEquals(1, rows.size());
        assertTrue(rows.stream().allMatch(row -> Db.id(row, "user_id") == eligible && "GAME".equals(row.get("category"))));
    }

    @Test
    void rejectsOverCapacityManualMoveAndRollsBackThePreviousSlot() {
        long event = event(1);
        for (int i = 0; i < 5; i++) participant(event, "ACTIVE", "CONFIRMED", "UNCHECKED");
        service.generate(event, Map.of("rounds", 1, "mode", "BALANCED"));
        long resting = Db.id(db.one("select user_id from assignments where event_id=? and category='REST'", event), "user_id");
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.adjust(event, Map.of("round_no", 1, "user_id", resting, "resource_label", "1번 코트",
                        "group_label", "경기", "category", "GAME", "side", "A", "position", "")));
        assertEquals(400, error.getStatusCode().value());
        assertEquals("REST", db.one("select category from assignments where event_id=? and user_id=?", event, resting).get("category"));
        long previousId=Db.id(db.one("select id from assignments where event_id=? and user_id=?",event,resting),"id");
        assertThrows(ResponseStatusException.class,()->service.adjust(event,auto(resting,"1번 코트")));
        assertEquals(previousId,Db.id(db.one("select id from assignments where event_id=? and user_id=?",event,resting),"id"));
        assertEquals(5, db.all("select id from assignments where event_id=?", event).size());
    }

    @Test
    void ordinaryMembersCannotGenerateOrSetOfficialGradesAndClosedEventsCannotChange() {
        long event = event(1);
        long member = participant(event, "ACTIVE", "CONFIRMED", "UNCHECKED");
        String memberEmail = Db.str(db.one("select email from app_users where id=?", member), "email");
        login(memberEmail);
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> service.generate(event, Map.of("rounds", 1, "mode", "BALANCED"))).getStatusCode().value());
        assertEquals(403, assertThrows(ResponseStatusException.class,
                () -> service.updateOfficialGrade(club, member, Map.of("grade", "A"))).getStatusCode().value());
        login(ownerEmail);
        db.update("update events set status='COMPLETED' where id=?", event);
        assertThrows(ResponseStatusException.class, () -> service.generate(event, Map.of("rounds", 1, "mode", "BALANCED")));
    }

    @Test
    void personalHistoryIncludesFormerMembershipsAndAttendanceWithoutExposingOtherProfiles() {
        long event = event(1);
        long member = participant(event, "LEFT", "CONFIRMED", "PRESENT");
        login(Db.str(db.one("select email from app_users where id=?", member), "email"));
        Map<String, Object> result = service.profile();
        @SuppressWarnings("unchecked") List<Map<String, Object>> history = (List<Map<String, Object>>) result.get("memberships");
        assertEquals("LEFT", history.getFirst().get("status"));
        assertFalse(((Map<?, ?>) result.get("user")).containsKey("password_hash"));
        assertEquals(1L, ((Map<?, ?>) result.get("stats")).get("attended"));
        assertEquals(0L, ((Map<?, ?>) result.get("stats")).get("clubs"));
    }

    @Test
    void personalHistoryPreservesSeparateRejoinPeriodsAndUsesCurrentRoleForActivePeriod() {
        db.insert("""
                insert into membership_periods(club_id,user_id,role,joined_at,left_at,end_reason)
                values(?,?,'STAFF','2026-01-01 12:00:00','2026-02-01 12:00:00','LEFT')
                """, club, owner);
        db.insert("""
                insert into membership_periods(club_id,user_id,role,joined_at)
                values(?,?,'MEMBER','2026-03-01 12:00:00')
                """, club, owner);
        Map<String, Object> result = service.profile();
        @SuppressWarnings("unchecked") List<Map<String, Object>> history = (List<Map<String, Object>>) result.get("history");
        assertEquals(2, history.size());
        assertEquals("ACTIVE", history.getFirst().get("status"));
        assertEquals("OWNER", history.getFirst().get("role"), "active period reflects current membership role");
        assertNull(history.getFirst().get("left_at"));
        assertEquals("LEFT", history.getLast().get("status"));
        assertEquals("STAFF", history.getLast().get("role"), "ended period preserves the role at departure");
        assertEquals(club, Db.id(history.getLast(), "club_id"));
    }

    @Test
    void rejectsGradePayloadForSportsWithoutGradesAndAcceptsTheirOwnProfileFields() {
        for (String sport : List.of("FUTSAL", "RUNNING", "BASKETBALL", "VOLLEYBALL", "OTHER")) {
            ResponseStatusException error = assertThrows(ResponseStatusException.class,
                    () -> service.updateSport(Map.of("sport", sport, "grade", "A")), sport + " must reject grade inputs");
            assertEquals(400, error.getStatusCode().value());
        }
        service.updateSport(Map.of("sport", "FUTSAL", "primary_position", "GK", "secondary_position", "MF"));
        Map<String, Object> futsal = db.one("select * from sport_profiles where user_id=? and sport='FUTSAL'", owner);
        assertNull(futsal.get("grade"));
        assertEquals("GK", futsal.get("primary_position"));
        assertEquals("MF", futsal.get("secondary_position"));
        service.updateSport(Map.of("sport", "RUNNING"));
        Map<String, Object> running = db.one("select * from sport_profiles where user_id=? and sport='RUNNING'", owner);
        assertNull(running.get("grade"));
        assertEquals("", running.get("primary_position"));
        assertEquals("", running.get("secondary_position"));
        assertThrows(ResponseStatusException.class,
                () -> service.updateSport(Map.of("sport", "RUNNING", "primary_position", "GK")));
    }

    @Test
    void supportsTennisGradesButRejectsOfficialGradesInFutsalAndOtherClubs() {
        service.updateSport(Map.of("sport", "TENNIS", "grade", "B"));
        assertEquals("B", db.one("select grade from sport_profiles where user_id=? and sport='TENNIS'", owner).get("grade"));
        db.update("update clubs set sport='TENNIS' where id=?", club);
        service.updateOfficialGrade(club, owner, Map.of("grade", "C"));
        assertEquals("C", db.one("select skill_grade from memberships where club_id=? and user_id=?", club, owner).get("skill_grade"));
        for (String sport : List.of("FUTSAL", "RUNNING", "BASKETBALL", "VOLLEYBALL", "OTHER")) {
            db.update("update clubs set sport=? where id=?", sport, club);
            assertEquals(400, assertThrows(ResponseStatusException.class,
                    () -> service.updateOfficialGrade(club, owner, Map.of("grade", "A"))).getStatusCode().value());
        }
    }

    @Test
    void automaticRestMoveClearsOldTeamAndPositionAndIgnoresClientDerivedFields() {
        long event=event(1);db.update("update events set sport='FUTSAL',court_capacity=10 where id=?",event);
        long member=participant(event,"ACTIVE","CONFIRMED","PRESENT");slot(event,member,"1번 구장","GAME","A","GK");
        service.adjust(event,Map.of("round_no",1,"user_id",member,"resource_label","휴식 구역","auto_place",true,
                "category","GAME","side","B","group_label","사용자 입력","position","FW"));
        var result=placement(event,member);assertEquals("REST",result.get("category"));assertEquals("휴식",result.get("group_label"));
        assertEquals("휴식 구역",result.get("resource_label"));assertEquals("",result.get("side"));assertEquals("",result.get("position"));
    }

    @Test
    void presentOnlyAutoAssignmentPlacesOnlyCheckedInMembers() {
        long event=event(1);
        long here=participant(event,"ACTIVE","CONFIRMED","PRESENT"),late=participant(event,"ACTIVE","CONFIRMED","UNCHECKED");
        service.generate(event,Map.of("present_only",true));
        assertNotNull(placement(event,here));assertNull(db.maybe("select * from assignments where event_id=? and user_id=?",event,late));
        service.generate(event,Map.of());assertNotNull(placement(event,late));
        db.update("update registrations set attendance='UNCHECKED' where event_id=?",event);
        assertThrows(ResponseStatusException.class,()->service.generate(event,Map.of("present_only",true)));
        assertThrows(ResponseStatusException.class,()->service.generate(event,Map.of("present_only","true")));
    }

    @Test
    void nextUpQueueIsARestAreaThatKeepsMoveOrderAndCannotBeASpaceName() {
        long event=event(1);db.update("update events set sport='FUTSAL',court_capacity=10 where id=?",event);
        long first=participant(event,"ACTIVE","CONFIRMED","PRESENT"),second=participant(event,"ACTIVE","CONFIRMED","PRESENT");
        slot(event,first,"1번 구장","GAME","A","GK");slot(event,second,"휴식 구역","REST","","");
        service.adjust(event,auto(second,"다음 투입"));service.adjust(event,auto(first,"다음 투입"));
        var a=placement(event,second);assertEquals("REST",a.get("category"));assertEquals("다음 투입",a.get("resource_label"));assertEquals("다음 투입",a.get("group_label"));
        var b=placement(event,first);assertEquals("",b.get("side"));assertEquals("",b.get("position"));
        assertEquals(List.of(second,first),db.all("select user_id from assignments where event_id=? and resource_label='다음 투입' order by id",event).stream().map(r->Db.id(r,"user_id")).toList());
        service.adjust(event,Map.of("round_no",1,"user_id",first,"resource_label","다음 투입","category","REST","group_label","휴식","side","","position",""));
        assertEquals("다음 투입",placement(event,first).get("resource_label"));
        assertThrows(ResponseStatusException.class,()->EventSpaces.validate(List.of(new EventSpaces.Space(1,"다음 투입",10))));
    }

    @Test
    void automaticGameMoveChoosesTheTeamWithSpaceAndKeepsSameCourtTeam() {
        long event=event(1);List<Long> members=new ArrayList<>();
        for(int i=0;i<4;i++)members.add(participant(event,"ACTIVE","CONFIRMED","UNCHECKED"));
        slot(event,members.get(0),"1번 코트","GAME","A","");slot(event,members.get(1),"1번 코트","GAME","A","");
        slot(event,members.get(2),"1번 코트","GAME","B","");slot(event,members.get(3),"휴식 구역","REST","","");
        service.adjust(event,auto(members.get(3),"1번 코트"));assertEquals("B",placement(event,members.get(3)).get("side"));
        service.adjust(event,auto(members.get(2),"휴식 구역"));service.adjust(event,auto(members.get(3),"휴식 구역"));
        service.adjust(event,auto(members.get(0),"1번 코트"));assertEquals("A",placement(event,members.get(0)).get("side"),"same-court team stays despite the other team having fewer people");
    }

    @Test
    void automaticLessonDestinationAcceptsLessonMembersAndKeepsRejectedPlayersOriginalSlot() {
        long event=event(2);long teacher=participant(event,"ACTIVE","CONFIRMED","UNCHECKED"),learner=participant(event,"ACTIVE","CONFIRMED","PRESENT"),ordinary=participant(event,"ACTIVE","CONFIRMED","UNCHECKED");
        db.update("update registrations set lesson=true where event_id=? and user_id in (?,?)",event,teacher,learner);
        slot(event,teacher,"1번 코트","LESSON","","");slot(event,learner,"휴식 구역","REST","","");slot(event,ordinary,"휴식 구역","REST","","");
        service.adjust(event,auto(learner,"1번 코트"));assertEquals("LESSON",placement(event,learner).get("category"));assertEquals("레슨",placement(event,learner).get("group_label"));assertEquals("",placement(event,learner).get("side"));
        long original=Db.id(placement(event,ordinary),"id");assertThrows(ResponseStatusException.class,()->service.adjust(event,auto(ordinary,"1번 코트")));
        assertEquals(original,Db.id(placement(event,ordinary),"id"));assertEquals("REST",placement(event,ordinary).get("category"));
        service.adjust(event,auto(learner,"2번 코트"));assertEquals("LESSON",placement(event,learner).get("category"),"moving into empty court preserves lesson category");
    }

    @Test
    void automaticEmptyCourtUsesRegistrationButSameCourtGameSaveDoesNotBecomeLesson() {
        long event=event(2);long learner=participant(event,"ACTIVE","CONFIRMED","UNCHECKED"),game=participant(event,"ACTIVE","CONFIRMED","PRESENT");
        db.update("update registrations set lesson=true where event_id=?",event);
        slot(event,learner,"휴식 구역","REST","","");slot(event,game,"1번 코트","GAME","B","");
        service.adjust(event,auto(learner,"2번 코트"));assertEquals("LESSON",placement(event,learner).get("category"));
        service.adjust(event,auto(game,"1번 코트"));assertEquals("GAME",placement(event,game).get("category"));assertEquals("B",placement(event,game).get("side"));
    }

    @Test
    void automaticFutsalMoveUsesPreferredGoalkeeperPositionAndRejectsTwoOccupiedKeeperTeams() {
        long event=event(1);db.update("update events set sport='FUTSAL',court_capacity=10 where id=?",event);
        long existing=participant(event,"ACTIVE","CONFIRMED","UNCHECKED"),preferred=participant(event,"ACTIVE","CONFIRMED","PRESENT"),extra=participant(event,"ACTIVE","CONFIRMED","UNCHECKED"),field=participant(event,"ACTIVE","CONFIRMED","PRESENT");
        slot(event,existing,"1번 구장","GAME","A","GK");slot(event,preferred,"휴식 구역","REST","","");slot(event,extra,"휴식 구역","REST","","");slot(event,field,"휴식 구역","REST","","");
        db.insert("insert into sport_profiles(user_id,sport,primary_position,secondary_position) values(?,'FUTSAL','GK','MF')",preferred);
        service.adjust(event,auto(preferred,"1번 구장"));assertEquals("B",placement(event,preferred).get("side"));assertEquals("GK",placement(event,preferred).get("position"));
        long original=Db.id(placement(event,extra),"id");var request=new HashMap<String,Object>(auto(extra,"1번 구장"));request.put("position","GK");assertThrows(ResponseStatusException.class,()->service.adjust(event,request));
        assertEquals(original,Db.id(placement(event,extra),"id"));assertEquals("REST",placement(event,extra).get("category"));
        service.adjust(event,auto(field,"1번 구장"));assertEquals("A",placement(event,field).get("side"));assertEquals("MF",placement(event,field).get("position"));
        db.update("update assignments set position='FW' where event_id=? and user_id=?",event,field);
        service.adjust(event,auto(field,"1번 구장"));assertEquals("FW",placement(event,field).get("position"),"existing game position is kept when request is blank");
    }

    @Test
    void nonBasketballGenerationReplacesOnlyTheActiveSingleAssignmentAndPreservesOldRoundRows() {
        long event = event(1); long member = participant(event, "ACTIVE", "CONFIRMED", "PRESENT");
        long legacy = db.insert("insert into assignments(event_id,round_no,user_id,resource_label,group_label,category,side) values(?,2,?,'1번 코트','이전 기록','GAME','A')", event, member);
        assertThrows(ResponseStatusException.class, () -> service.generate(event, Map.of("rounds", 2, "mode", "BALANCED")));
        Map<String, Object> generated = service.generate(event, Map.of());
        @SuppressWarnings("unchecked") List<Map<String, Object>> current = (List<Map<String, Object>>) generated.get("assignments");
        assertEquals(1, current.size()); assertEquals(1L, Db.id(current.getFirst(), "round_no"));
        assertEquals("GAME", current.getFirst().get("category"));
        assertEquals(legacy, Db.id(db.one("select id from assignments where event_id=? and round_no=2", event), "id"));
        assertThrows(ResponseStatusException.class, () -> service.adjust(event, Map.of("user_id", member, "round_no", 2, "resource_label", "휴식 구역", "auto_place", true)));
        db.update("update events set sport='BASKETBALL' where id=?", event);
        service.generate(event, Map.of("rounds", 3, "mode", "BALANCED"));
        assertEquals(3, db.all("select distinct round_no from assignments where event_id=?", event).size());
    }

    @Test
    void customFutsalSpacesUseTheirIndividualCapacitiesAndDisabledSpacesRejectMoves() {
        long event = event(3); db.update("update events set sport='FUTSAL' where id=?", event);
        spaces.update(event, Map.of("spaces", List.of(Map.of("space_no", 1, "label", "메인 구장", "capacity", 7),
                Map.of("space_no", 2, "label", "닫힌 구장", "capacity", 0), Map.of("space_no", 3, "label", "보조 구장", "capacity", 3))));
        for (int i = 0; i < 11; i++) participant(event, "ACTIVE", "CONFIRMED", "UNCHECKED");
        service.generate(event, Map.of());
        assertEquals(7, db.all("select id from assignments where event_id=? and resource_label='메인 구장'", event).size());
        assertEquals(3, db.all("select id from assignments where event_id=? and resource_label='보조 구장'", event).size());
        assertEquals(0, db.all("select id from assignments where event_id=? and resource_label='닫힌 구장'", event).size());
        long resting = Db.id(db.one("select user_id from assignments where event_id=? and category='REST'", event), "user_id");
        assertThrows(ResponseStatusException.class, () -> service.adjust(event, auto(resting, "닫힌 구장")));
        assertThrows(ResponseStatusException.class, () -> service.adjust(event, auto(resting, "보조 구장")));
        long previous = Db.id(db.one("select user_id from assignments where event_id=? and resource_label='보조 구장' and side='B'", event), "user_id");
        service.adjust(event, auto(previous, "휴식 구역")); service.adjust(event, auto(resting, "보조 구장"));
        assertEquals("보조 구장", placement(event, resting).get("resource_label"));
        assertEquals("REST", placement(event, previous).get("category"));
    }

    private Map<String,Object> auto(long user,String resource){return Map.of("round_no",1,"user_id",user,"resource_label",resource,"auto_place",true);}
    private Map<String,Object> placement(long event,long user){return db.one("select * from assignments where event_id=? and round_no=1 and user_id=?",event,user);}
    private void slot(long event,long user,String resource,String category,String side,String position){db.insert("insert into assignments(event_id,round_no,user_id,resource_label,group_label,category,side,position) values(?,1,?,?,?,?,?,?)",event,user,resource,category.equals("REST")?"휴식":category.equals("LESSON")?"레슨":"경기",category,side,position);}

    private long participant(long event, String membership, String registration, String attendance) {
        long id = user("회원", "matching-member-" + UUID.randomUUID() + "@test.local");
        db.insert("insert into memberships(club_id,user_id,role,status) values(?,?,'MEMBER',?)", club, id, membership);
        db.insert("insert into registrations(event_id,user_id,status,attendance) values(?,?,?,?)", event, id, registration, attendance);
        return id;
    }

    private long event(int courts) {
        return db.insert("""
                insert into events(club_id,title,sport,starts_at,ends_at,capacity,courts,court_capacity,
                                   cancel_until,promotion_until,payment_due)
                values(?,'테스트 운동','BADMINTON','2035-01-01 20:00:00','2035-01-01 22:00:00',30,?,4,
                       '2034-12-31 20:00:00','2035-01-01 18:00:00','2034-12-31 20:00:00')
                """, club, courts);
    }

    private long user(String name, String email) {
        return db.insert("insert into app_users(name,email,password_hash) values(?,?,'unused-test-hash')", name + "-" + UUID.randomUUID().toString().substring(0, 8), email);
    }
    private void login(String email) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(email, "", List.of()));
    }
}
