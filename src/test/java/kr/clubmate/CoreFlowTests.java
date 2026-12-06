package kr.clubmate;

import kr.clubmate.repository.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;

@SpringBootTest @ActiveProfiles("test") @Transactional
class CoreFlowTests {
    @Autowired Db db;@Autowired WebApplicationContext context;@Autowired PasswordEncoder passwords;
    MockMvc mvc;long owner,member,staff,waiting,club;
    @BeforeEach void setup() {
        mvc=MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        owner=seedUser("owner@test.local");member=seedUser("member@test.local");staff=seedUser("staff@test.local");waiting=seedUser("wait@test.local");
        club=db.insert("INSERT INTO clubs(name,sport,region,join_policy,bank_name,bank_account,bank_holder) VALUES('테스트클럽','BADMINTON','서울','OPEN','은행','secret-account','관리자')");
        membership(owner,"OWNER");membership(member,"MEMBER");membership(staff,"STAFF");membership(waiting,"MEMBER");
    }
    long seedUser(String email) { return db.insert("INSERT INTO app_users(name,email,password_hash) VALUES(?,?,'unused')",email.substring(0,email.indexOf('@')),email); }
    void membership(long user,String role) {
        db.insert("INSERT INTO memberships(club_id,user_id,role,status,message) VALUES(?,?,?,'ACTIVE','private application message')",club,user,role);
        db.insert("INSERT INTO membership_periods(club_id,user_id,role,joined_at) VALUES(?,?,?,?)",club,user,role,LocalDateTime.now());
    }
    @Test void csrfAndClubRoleBoundariesAreEnforced() throws Exception {
        mvc.perform(post("/api/clubs/"+club+"/join").with(user("member@test.local")).contentType("application/json").content("{}")) .andExpect(status().isForbidden());
        mvc.perform(post("/api/clubs/"+club+"/members/"+member).with(user("staff@test.local")).with(csrf()).contentType("application/json").content("{\"action\":\"PROMOTE\"}")) .andExpect(status().isForbidden());
        mvc.perform(post("/api/clubs/"+club+"/members/"+owner).with(user("staff@test.local")).with(csrf()).contentType("application/json").content("{\"action\":\"EXPEL\",\"reason\":\"cannot expel owner\"}")) .andExpect(status().isBadRequest());
    }
    @Test void publicAndMemberReadsDoNotLeakBankOrApplications() throws Exception {
        String anonymous=mvc.perform(get("/api/clubs/"+club)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertFalse(anonymous.contains("secret-account"));assertFalse(anonymous.contains("private application message"));
        String ordinary=mvc.perform(get("/api/clubs/"+club).with(user("member@test.local"))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        // Own application may be included in membership; peer member rows must omit message.
        mvc.perform(get("/api/clubs/"+club).with(user("member@test.local"))).andExpect(jsonPath("$.members[0].message").doesNotExist());
        db.update("UPDATE clubs SET visibility='PRIVATE',description='private-description',venue='private-address' WHERE id=?",club);
        String hidden=mvc.perform(get("/api/clubs/"+club)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertFalse(hidden.contains("private-address"));assertFalse(hidden.contains("private-description"));
    }
    @Test void transferRequiresRecipientAcceptanceAndKeepsExactlyOneOwner() throws Exception {
        mvc.perform(post("/api/clubs/"+club+"/transfer").with(user("owner@test.local")).with(csrf()).contentType("application/json").content("{\"userId\":"+member+"}")) .andExpect(status().isOk());
        long request=Db.id(db.one("SELECT id FROM transfer_requests WHERE club_id=?",club),"id");
        assertEquals("OWNER",db.one("SELECT role FROM memberships WHERE club_id=? AND user_id=?",club,owner).get("role"));
        mvc.perform(post("/api/clubs/"+club+"/transfer/"+request).with(user("staff@test.local")).with(csrf()).contentType("application/json").content("{\"accept\":true}")) .andExpect(status().isForbidden());
        mvc.perform(post("/api/clubs/"+club+"/transfer/"+request).with(user("member@test.local")).with(csrf()).contentType("application/json").content("{\"accept\":true}")) .andExpect(status().isOk());
        assertEquals(1,Db.id(db.one("SELECT COUNT(*) AS n FROM memberships WHERE club_id=? AND role='OWNER'",club),"n"));
        assertEquals("OWNER",db.one("SELECT role FROM memberships WHERE club_id=? AND user_id=?",club,member).get("role"));
        assertEquals("MEMBER",db.one("SELECT role FROM memberships WHERE club_id=? AND user_id=?",club,owner).get("role"));
    }
    @Test void expulsionCancelsFutureAttendancePromotesWaiterAndPreservesPaymentClaim() throws Exception {
        LocalDateTime start=LocalDateTime.now().plusDays(3);
        long event=db.insert("INSERT INTO events(club_id,title,sport,location,starts_at,ends_at,capacity,fee,cancel_until,promotion_until,payment_due) VALUES(?,'운동','BADMINTON','체육관',?,?,1,8000,?,?,?)",club,start,start.plusHours(2),start.minusHours(12),start.minusHours(3),start.minusHours(3));
        db.insert("INSERT INTO registrations(event_id,user_id,status,payment_status,amount) VALUES(?,?,'CONFIRMED','REQUESTED',8000)",event,member);
        db.insert("INSERT INTO registrations(event_id,user_id,status,payment_status,amount) VALUES(?,?,'WAITLIST','UNPAID',8000)",event,waiting);
        mvc.perform(post("/api/clubs/"+club+"/members/"+member).with(user("owner@test.local")).with(csrf()).contentType("application/json").content("{\"action\":\"EXPEL\",\"reason\":\"운영 규칙 위반 기록\"}")) .andExpect(status().isOk());
        assertEquals("REQUESTED",db.one("SELECT payment_status FROM registrations WHERE event_id=? AND user_id=?",event,member).get("payment_status"));
        assertEquals("CONFIRMED",db.one("SELECT status FROM registrations WHERE event_id=? AND user_id=?",event,waiting).get("status"));
        assertEquals("EXPELLED",db.one("SELECT end_reason FROM membership_periods WHERE club_id=? AND user_id=?",club,member).get("end_reason"));
    }
    @Test void registrationPreservesPasswordWhitespaceAndCannotChooseAdmin() throws Exception {
        String raw="  StrongPassword123!  ";
        mvc.perform(post("/api/auth/register").with(csrf()).contentType("application/json").content("{\"name\":\"새회원\",\"email\":\"new@test.local\",\"password\":\""+raw+"\",\"platform_admin\":true}")) .andExpect(status().isOk());
        var u=db.one("SELECT * FROM app_users WHERE email='new@test.local'");assertTrue(passwords.matches(raw,Db.str(u,"password_hash")));assertFalse(Db.flag(u,"platform_admin"));
    }
    @Test void reportsNeedAdminAndResolutionNotifiesReporter() throws Exception {
        mvc.perform(post("/api/reports").with(user("member@test.local")).with(csrf()).contentType("application/json").content("{\"target_type\":\"CLUB\",\"target_id\":"+club+",\"reason\":\"운영 규칙 위반 신고입니다\"}")) .andExpect(status().isOk());
        mvc.perform(get("/api/admin").with(user("owner@test.local"))) .andExpect(status().isForbidden());
        db.update("UPDATE app_users SET platform_admin=TRUE WHERE id=?",staff);
        long report=Db.id(db.one("SELECT id FROM reports WHERE reporter_id=?",member),"id");
        mvc.perform(post("/api/admin/action").with(user("staff@test.local")).with(csrf()).contentType("application/json").content("{\"type\":\"REPORT\",\"id\":"+report+",\"action\":\"RESOLVE\",\"reason\":\"신고 검토 후 처리했습니다\"}")) .andExpect(status().isOk());
        assertEquals("RESOLVED",db.one("SELECT status FROM reports WHERE id=?",report).get("status"));
        assertEquals(1,Db.id(db.one("SELECT COUNT(*) AS n FROM notifications WHERE user_id=? AND type='REPORT_RESULT'",member),"n"));
    }
    @Test void socialUnlinkProtectsLastLoginMethodAndOnlyTouchesCurrentUser() throws Exception {
        db.update("UPDATE app_users SET email='member@social.clubmate.local' WHERE id=?",member);
        db.insert("INSERT INTO social_accounts(user_id,provider,subject) VALUES(?,'kakao','test-subject')",member);
        mvc.perform(post("/api/profile/unlink/kakao").with(user("member@social.clubmate.local")).with(csrf()).contentType("application/json").content("{}")) .andExpect(status().isBadRequest());
        assertEquals(1,Db.id(db.one("SELECT COUNT(*) AS n FROM social_accounts WHERE user_id=?",member),"n"));
        db.insert("INSERT INTO social_accounts(user_id,provider,subject) VALUES(?,'naver','second-subject')",member);
        mvc.perform(post("/api/profile/unlink/kakao").with(user("member@social.clubmate.local")).with(csrf()).contentType("application/json").content("{}")) .andExpect(status().isOk());
        assertEquals("naver",db.one("SELECT provider FROM social_accounts WHERE user_id=?",member).get("provider"));
    }
    @Test void profileEditsAcceptTheSameLengthsAsRegistrationAndTheDatabase() throws Exception {
        String name="가".repeat(60),region="서".repeat(100),bio="소".repeat(1000);
        mvc.perform(post("/api/profile").with(user("member@test.local")).with(csrf()).contentType("application/json")
            .content("{\"name\":\""+name+"\",\"region\":\""+region+"\",\"bio\":\""+bio+"\"}")) .andExpect(status().isOk());
        var saved=db.one("SELECT name,region,bio FROM app_users WHERE id=?",member);
        assertEquals(name,saved.get("name"));assertEquals(region,saved.get("region"));assertEquals(bio,saved.get("bio"));
    }
    @Test void clubAddressPersistsSeparatelyAndManualChangesClearOldMapLocation() throws Exception {
        String body="{\"name\":\"주소 입력 클럽\",\"sport\":\"TENNIS\",\"region\":\"서울\",\"venue\":\"\",\"address\":\"서울시 테스트로 10, 2층\",\"description\":\"테니스 모임\",\"latitude\":37.5,\"longitude\":127.0}";
        mvc.perform(post("/api/clubs").with(user("owner@test.local")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isOk());
        long id=Db.id(db.one("SELECT id FROM clubs WHERE name='주소 입력 클럽'"),"id");
        mvc.perform(get("/api/clubs/"+id)).andExpect(jsonPath("$.club.address").value("서울시 테스트로 10, 2층"));
        String changed="{\"name\":\"주소 입력 클럽\",\"venue\":\"새 테니스장\",\"address\":\"서울시 다른길 20\",\"description\":\"테니스 모임\"}";
        mvc.perform(post("/api/clubs/"+id+"/settings").with(user("owner@test.local")).with(csrf()).contentType("application/json").content(changed)).andExpect(status().isOk());
        var saved=db.one("SELECT address,venue,latitude,longitude FROM clubs WHERE id=?",id);
        assertEquals("서울시 다른길 20",saved.get("address"));assertEquals("새 테니스장",saved.get("venue"));
        assertNull(saved.get("latitude"));assertNull(saved.get("longitude"));
    }
    @Test void bulkAttendanceApiRequiresStaffAndDoesNotAssumeRequestedPaymentsAreConfirmed() throws Exception {
        long event=fixtureEvent(LocalDateTime.now(ZoneId.of("Asia/Seoul")).plusDays(2),"OPEN");
        fixtureRegistration(event,owner,"CONFIRMED","CONFIRMED",8000);
        fixtureRegistration(event,member,"CONFIRMED","UNPAID",8000);
        fixtureRegistration(event,staff,"CONFIRMED","REQUESTED",8000);
        fixtureRegistration(event,waiting,"CONFIRMED","UNPAID",0);
        String body="{\"user_ids\":["+owner+","+member+","+staff+","+waiting+"],\"attendance\":\"PRESENT\"}";
        mvc.perform(post("/api/events/"+event+"/attendance/bulk").with(user("member@test.local")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isForbidden());
        mvc.perform(post("/api/events/"+event+"/attendance/bulk").with(user("owner@test.local")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.updated").value(2)).andExpect(jsonPath("$.skipped").value(2));
        mvc.perform(post("/api/events/"+event+"/attendance/bulk").with(user("owner@test.local")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.updated").value(0));
        assertEquals("UNCHECKED",db.one("SELECT attendance FROM registrations WHERE event_id=? AND user_id=?",event,staff).get("attendance"));
        assertEquals(1,Db.id(db.one("SELECT COUNT(*) n FROM audit_logs WHERE club_id=? AND action='ATTENDANCE_BULK'",club),"n"));
    }
    @Test void ownerMustTransferWhenOtherActiveMembersRemainAndCannotUseLeaveToBypassClosure() throws Exception {
        String body="{\"confirm_name\":\"테스트클럽\"}";
        mvc.perform(post("/api/clubs/"+club+"/delete").with(user("member@test.local")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isForbidden());
        mvc.perform(post("/api/clubs/"+club+"/delete").with(user("owner@test.local")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isBadRequest());
        mvc.perform(post("/api/clubs/"+club+"/leave").with(user("owner@test.local")).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isBadRequest());
        assertEquals("ACTIVE",db.one("SELECT status FROM clubs WHERE id=?",club).get("status"));assertEquals("OWNER",db.one("SELECT role FROM memberships WHERE club_id=? AND user_id=?",club,owner).get("role"));
    }
    @Test void soleOwnerClosureCancelsFutureSchedulesAndRetainsHistoricalRecords() throws Exception {
        makeSoleOwner();
        db.update("UPDATE memberships SET status='PENDING' WHERE club_id=? AND user_id=?",club,waiting);
        LocalDateTime now=LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        long upcoming=fixtureEvent(now.plusDays(2),"OPEN"),past=fixtureEvent(now.minusDays(3),"COMPLETED");
        fixtureRegistration(upcoming,owner,"CONFIRMED","UNPAID",8000);
        fixtureRegistration(upcoming,member,"WAITLIST","UNPAID",8000);
        fixtureRegistration(past,owner,"CONFIRMED","CONFIRMED",8000);
        db.update("UPDATE registrations SET attendance='PRESENT',paid_at=? WHERE event_id=?",now.minusDays(3),past);
        db.insert("INSERT INTO assignments(event_id,round_no,user_id,category,resource_label) VALUES(?,1,?,'GAME','1번 코트')",upcoming,owner);
        long rule=db.insert("INSERT INTO recurrence_rules(club_id,title,sport,location,day_of_week,start_time,duration_minutes,capacity) VALUES(?,'정기 운동','BADMINTON','체육관',2,'20:00:00',120,20)",club);
        long postId=db.insert("INSERT INTO posts(club_id,user_id,title,body) VALUES(?,?,'보존 게시글','과거 기록')",club,owner);
        mvc.perform(get("/api/clubs/"+club).with(user("owner@test.local"))).andExpect(jsonPath("$.can_delete").value(true));
        mvc.perform(post("/api/clubs/"+club+"/delete").with(user("owner@test.local")).with(csrf()).contentType("application/json").content("{\"confirm_name\":\"다른 이름\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/clubs/"+club+"/delete").with(user("owner@test.local")).with(csrf()).contentType("application/json").content("{\"confirm_name\":\"테스트클럽\",\"reason\":\"단독 운영 종료\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.cancelled_events").value(1)).andExpect(jsonPath("$.pending_rejected").value(1));
        assertEquals("CLOSED",db.one("SELECT status FROM clubs WHERE id=?",club).get("status"));
        assertEquals("LEFT",db.one("SELECT status FROM memberships WHERE club_id=? AND user_id=?",club,owner).get("status"));
        assertEquals("REJECTED",db.one("SELECT status FROM memberships WHERE club_id=? AND user_id=?",club,waiting).get("status"));
        assertEquals("CANCELLED",db.one("SELECT status FROM events WHERE id=?",upcoming).get("status"));
        assertEquals(0,Db.id(db.one("SELECT COUNT(*) n FROM assignments WHERE event_id=?",upcoming),"n"));
        assertFalse(Db.flag(db.one("SELECT active FROM recurrence_rules WHERE id=?",rule),"active"));
        assertEquals("CONFIRMED",db.one("SELECT payment_status FROM registrations WHERE event_id=?",past).get("payment_status"));
        assertEquals("PRESENT",db.one("SELECT attendance FROM registrations WHERE event_id=?",past).get("attendance"));
        assertNotNull(db.one("SELECT * FROM posts WHERE id=?",postId));
        assertEquals("CLOSED",db.one("SELECT end_reason FROM membership_periods WHERE club_id=? AND user_id=?",club,owner).get("end_reason"));
        mvc.perform(get("/api/clubs").param("search","테스트클럽")).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(post("/api/clubs/"+club+"/join").with(user("member@test.local")).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/clubs/"+club+"/delete").with(user("owner@test.local")).with(csrf()).contentType("application/json").content("{\"confirm_name\":\"테스트클럽\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.already_closed").value(true));
        assertEquals(1,Db.id(db.one("SELECT COUNT(*) n FROM audit_logs WHERE club_id=? AND action='CLUB_CLOSED'",club),"n"));
        db.update("UPDATE app_users SET platform_admin=TRUE WHERE id=?",staff);
        mvc.perform(post("/api/admin/action").with(user("staff@test.local")).with(csrf()).contentType("application/json").content("{\"type\":\"CLUB\",\"id\":"+club+",\"action\":\"RESTORE\",\"reason\":\"폐쇄 클럽 복원 검사\"}")).andExpect(status().isBadRequest());
        assertEquals("CLOSED",db.one("SELECT status FROM clubs WHERE id=?",club).get("status"));
    }
    @Test void closureRequiresAllTransferClaimsAndRefundsToBeSettledFirst() throws Exception {
        makeSoleOwner();LocalDateTime now=LocalDateTime.now(ZoneId.of("Asia/Seoul"));long event=fixtureEvent(now.plusDays(2),"OPEN");
        fixtureRegistration(event,owner,"CONFIRMED","REQUESTED",8000);
        String body="{\"confirm_name\":\"테스트클럽\"}";
        for(String payment:List.of("REQUESTED","RECHECK","REFUND_DUE","CONFIRMED")){
            db.update("UPDATE registrations SET payment_status=? WHERE event_id=?",payment,event);
            mvc.perform(post("/api/clubs/"+club+"/delete").with(user("owner@test.local")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("미확인 입금·환불 내역을 먼저 정리한 뒤 클럽을 삭제해 주세요."));
            assertEquals("ACTIVE",db.one("SELECT status FROM clubs WHERE id=?",club).get("status"));assertEquals("OPEN",db.one("SELECT status FROM events WHERE id=?",event).get("status"));
        }
        db.update("UPDATE registrations SET payment_status='REFUNDED',status='CANCELLED' WHERE event_id=?",event);
        mvc.perform(post("/api/clubs/"+club+"/delete").with(user("owner@test.local")).with(csrf()).contentType("application/json").content(body)).andExpect(status().isOk());
        assertEquals("REFUNDED",db.one("SELECT payment_status FROM registrations WHERE event_id=?",event).get("payment_status"));
    }
    private void makeSoleOwner(){
        db.update("UPDATE memberships SET status='LEFT',left_at=? WHERE club_id=? AND user_id<>?",LocalDateTime.now(),club,owner);
        db.update("UPDATE membership_periods SET left_at=?,end_reason='LEFT' WHERE club_id=? AND user_id<>?",LocalDateTime.now(),club,owner);
    }
    private long fixtureEvent(LocalDateTime start,String status){
        return db.insert("INSERT INTO events(club_id,title,sport,location,starts_at,ends_at,capacity,fee,cancel_until,promotion_until,payment_due,status) VALUES(?,'운영 테스트','BADMINTON','체육관',?,?,20,8000,?,?,?,?)",club,start,start.plusHours(2),start.minusHours(2),start.minusHours(2),start.minusHours(1),status);
    }
    private void fixtureRegistration(long event,long userId,String status,String payment,int amount){
        db.insert("INSERT INTO registrations(event_id,user_id,status,payment_status,amount,attendance) VALUES(?,?,?,?,?,'UNCHECKED')",event,userId,status,payment,amount);
    }

    @Test void boardIsManagedByStaffAndOnlyTheyCanOpenItToMembers() throws Exception {
        String general="{\"type\":\"GENERAL\",\"title\":\"후기\",\"body\":\"내용\"}";
        // 기본값: 운영진만 글쓰기
        mvc.perform(post("/api/clubs/"+club+"/posts").with(user("member@test.local")).with(csrf()).contentType("application/json").content(general)).andExpect(status().isForbidden());
        mvc.perform(post("/api/clubs/"+club+"/posts").with(user("staff@test.local")).with(csrf()).contentType("application/json").content(general)).andExpect(status().isOk());
        // 일반 회원은 권한을 바꿀 수 없음
        mvc.perform(post("/api/clubs/"+club+"/board-policy").with(user("member@test.local")).with(csrf()).contentType("application/json").content("{\"board_policy\":\"MEMBERS\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/clubs/"+club+"/board-policy").with(user("staff@test.local")).with(csrf()).contentType("application/json").content("{\"board_policy\":\"ANYONE\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/clubs/"+club+"/board-policy").with(user("staff@test.local")).with(csrf()).contentType("application/json").content("{\"board_policy\":\"MEMBERS\"}")).andExpect(status().isOk());
        mvc.perform(post("/api/clubs/"+club+"/posts").with(user("member@test.local")).with(csrf()).contentType("application/json").content(general)).andExpect(status().isOk());
        // 열어 둬도 공지는 운영진만
        mvc.perform(post("/api/clubs/"+club+"/posts").with(user("member@test.local")).with(csrf()).contentType("application/json").content("{\"type\":\"NOTICE\",\"title\":\"공지\",\"body\":\"내용\"}")).andExpect(status().isForbidden());
        assertEquals(1,Db.id(db.one("SELECT COUNT(*) AS n FROM audit_logs WHERE club_id=? AND action='BOARD_POLICY'",club),"n"));
    }
    @Test void anyoneCanSeeMemberCountAndGenderRatioButNotIndividualGenders() throws Exception {
        db.update("UPDATE app_users SET gender='MALE' WHERE id IN (?,?)",owner,member);db.update("UPDATE app_users SET gender='FEMALE' WHERE id=?",staff);
        long pending=seedUser("pending@test.local");db.update("UPDATE app_users SET gender='FEMALE' WHERE id=?",pending);
        db.insert("INSERT INTO memberships(club_id,user_id,role,status) VALUES(?,?,'MEMBER','PENDING')",club,pending);
        db.update("UPDATE clubs SET visibility='PRIVATE' WHERE id=?",club);
        String anonymous=mvc.perform(get("/api/clubs/"+club)).andExpect(status().isOk())
            .andExpect(jsonPath("$.composition.members").value(4)).andExpect(jsonPath("$.composition.male").value(2))
            .andExpect(jsonPath("$.composition.female").value(1)).andExpect(jsonPath("$.composition.unknown").value(1))
            .andExpect(jsonPath("$.members").isEmpty()).andReturn().getResponse().getContentAsString();
        assertFalse(anonymous.contains("MALE"));
    }
    @Test void registerAndProfileAcceptOnlyKnownGenders() throws Exception {
        mvc.perform(post("/api/auth/register").with(csrf()).contentType("application/json").content("{\"name\":\"성별테스트\",\"email\":\"gender@test.local\",\"password\":\"password-1234\",\"gender\":\"FEMALE\"}")).andExpect(status().isOk());
        assertEquals("FEMALE",db.one("SELECT gender FROM app_users WHERE email='gender@test.local'").get("gender"));
        mvc.perform(post("/api/auth/register").with(csrf()).contentType("application/json").content("{\"name\":\"성별오류\",\"email\":\"bad-gender@test.local\",\"password\":\"password-1234\",\"gender\":\"X\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/profile").with(user("member@test.local")).with(csrf()).contentType("application/json").content("{\"name\":\"member\",\"region\":\"\",\"bio\":\"\",\"gender\":\"MALE\"}")).andExpect(status().isOk());
        assertEquals("MALE",db.one("SELECT gender FROM app_users WHERE id=?",member).get("gender"));
        mvc.perform(post("/api/profile").with(user("member@test.local")).with(csrf()).contentType("application/json").content("{\"name\":\"member\",\"region\":\"\",\"bio\":\"\"}")).andExpect(status().isOk());
        assertEquals("MALE",db.one("SELECT gender FROM app_users WHERE id=?",member).get("gender"));
    }
}
