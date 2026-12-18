package kr.clubmate;

import kr.clubmate.service.*;
import kr.clubmate.repository.*;

import org.junit.jupiter.api.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** 체육관 대관: 운영자 승인 전에는 등록 불가, 대여료는 운영자만, 금액은 서버 계산, 겹치는 대관은 코트 수로 제한. */
class GymRentalTests {
    TestDatabases database; Db db; GymService gyms;
    long admin,operatorUser,renter,other; Clock clock=Clock.system(ZoneId.of("Asia/Seoul"));
    @BeforeEach void setup(){
        database=TestDatabases.open();db=database.db();
        admin=db.insert("INSERT INTO app_users(name,email,password_hash,platform_admin) VALUES('대관 관리자','gym-admin@test.local','x',TRUE)");
        operatorUser=db.insert("INSERT INTO app_users(name,email,password_hash) VALUES('체육관 사장','gym-owner@test.local','x')");
        renter=db.insert("INSERT INTO app_users(name,email,password_hash) VALUES('대관 회원','gym-renter@test.local','x')");
        other=db.insert("INSERT INTO app_users(name,email,password_hash) VALUES('다른 회원','gym-other@test.local','x')");
        gyms=new GymService(db,new Access(db),new Activity(db,clock),clock);
    }
    @AfterEach void close(){SecurityContextHolder.clearContext();database.close();}
    void login(long user){String email=Db.str(db.one("SELECT email FROM app_users WHERE id=?",user),"email");SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(email,"",List.of()));}
    int status(Runnable r){try{r.run();fail("예외가 나야 합니다");return 0;}catch(ResponseStatusException e){return e.getStatusCode().value();}}
    Map<String,Object> application(){return Map.of("business_name","테스트 스포츠센터","business_number","105-81-70004","representative","김대표","phone","02-123-4567");}
    Map<String,Object> gym(long fee){return new HashMap<>(Map.of("name","테스트 체육관","region","서울 마포구","address","서울 마포구 테스트로 1","phone","02-123-4567","sports",List.of("BADMINTON"),"courts",4,"hourly_fee",fee,"open_hour",6,"close_hour",23));}
    long approvedGym(long fee){
        login(operatorUser);gyms.apply(application());
        login(admin);long op=Db.id(db.one("SELECT id FROM gym_operators WHERE user_id=?",operatorUser),"id");license(op);gyms.review(op,Map.of("decision","APPROVE","reason",""));
        login(operatorUser);return ((Number)gyms.saveGym(null,gym(fee)).get("id")).longValue();
    }
    /** 사업자등록증이 올라온 상태를 DB에 바로 만듭니다(파일 업로드 자체는 GymLicenseTests 에서 확인). */
    void license(long op){db.insert("INSERT INTO gym_operator_documents(operator_id,original_name,stored_name,content_type,size_bytes,uploaded_by) VALUES(?,?,?,?,?,?)",op,"license.png","test-"+op+".png","image/png",10,operatorUser);}
    Map<String,Object> rental(int courts){return Map.of("date",LocalDate.now(clock).plusDays(3).toString(),"start_hour",19,"hours",2,"courts",courts);}
    long notifications(long user,String type){return Db.id(db.one("SELECT COUNT(*) n FROM notifications WHERE user_id=? AND type=?",user,type),"n");}

    @Test void businessNumberChecksum(){
        assertTrue(GymService.validBusinessNumber("1058170004"));
        assertFalse(GymService.validBusinessNumber("1234567890"));
        assertFalse(GymService.validBusinessNumber("105817000"));
        login(operatorUser);assertEquals(400,status(()->gyms.apply(Map.of("business_name","가짜","business_number","123-45-67890","representative","김대표","phone","02-123-4567"))));
    }
    @Test void onlyAdminApprovedOperatorsCanListGymsAndSetFees(){
        login(operatorUser);gyms.apply(application());
        assertEquals(403,status(()->gyms.saveGym(null,gym(20000))));            // 승인 전 등록 불가
        assertEquals(1,notifications(admin,"GYM_OPERATOR_APPLIED"));
        assertEquals(403,status(()->gyms.applications()));                    // 일반 회원은 승인 목록 접근 불가
        login(admin);long op=Db.id(db.one("SELECT id FROM gym_operators WHERE user_id=?",operatorUser),"id");
        assertEquals(400,status(()->gyms.review(op,Map.of("decision","APPROVE","reason",""))));   // 사업자등록증 없이 승인 불가
        license(op);gyms.review(op,Map.of("decision","APPROVE","reason",""));
        assertEquals(1,notifications(operatorUser,"GYM_OPERATOR_APPROVED"));
        login(operatorUser);long id=((Number)gyms.saveGym(null,gym(20000)).get("id")).longValue();
        assertEquals(1,gyms.list(null,"BADMINTON").size());
        login(other);assertEquals(403,status(()->gyms.saveGym(id,gym(1000))));    // 남의 체육관 대여료 수정 불가
        login(admin);gyms.review(op,Map.of("decision","SUSPEND","reason","확인 필요"));
        assertTrue(gyms.list(null,null).isEmpty());                            // 정지되면 목록에서 숨김
    }
    @Test void serverComputesFeeAndApprovalRespectsCourtCapacity(){
        long gymId=approvedGym(20000);
        login(renter);var first=gyms.requestRental(gymId,rental(3));
        assertEquals(20000L*2*3,((Number)first.get("total_fee")).longValue());
        assertEquals(1,notifications(operatorUser,"GYM_RENTAL_REQUESTED"));
        login(other);var second=gyms.requestRental(gymId,rental(2));
        login(operatorUser);gyms.saveGym(gymId,gym(99000));                     // 대여료를 바꿔도 접수된 금액은 그대로
        assertEquals(120000L,((Number)db.one("SELECT total_fee FROM gym_rentals WHERE id=?",first.get("id")).get("total_fee")).longValue());
        gyms.decide(((Number)first.get("id")).longValue(),Map.of("decision","APPROVE","note",""));
        assertEquals(1,notifications(renter,"GYM_RENTAL_APPROVED"));
        // 코트 4면 중 3면이 승인됨 → 2면 신청은 승인할 수 없음
        assertEquals(400,status(()->gyms.decide(((Number)second.get("id")).longValue(),Map.of("decision","APPROVE","note",""))));
        assertEquals(400,status(()->gyms.decide(((Number)second.get("id")).longValue(),Map.of("decision","REJECT","note",""))));  // 거절은 사유 필수
        gyms.decide(((Number)second.get("id")).longValue(),Map.of("decision","REJECT","note","그 시간은 코트가 부족합니다"));
        assertEquals(1,notifications(other,"GYM_RENTAL_REJECTED"));
        login(other);assertEquals(400,status(()->gyms.requestRental(gymId,rental(2))));   // 승인된 대관과 겹쳐 남은 코트 부족
        login(other);assertEquals(403,status(()->gyms.cancel(((Number)first.get("id")).longValue())));  // 남의 신청 취소 불가
        login(renter);gyms.cancel(((Number)first.get("id")).longValue());
        login(other);assertDoesNotThrow(()->gyms.requestRental(gymId,rental(2)));          // 취소되면 다시 신청 가능
    }
    @Test void rentalMustFitOpeningHours(){
        long gymId=approvedGym(10000);login(renter);
        assertEquals(400,status(()->gyms.requestRental(gymId,Map.of("date",LocalDate.now(clock).plusDays(1).toString(),"start_hour",22,"hours",2,"courts",1))));
        assertEquals(400,status(()->gyms.requestRental(gymId,Map.of("date",LocalDate.now(clock).minusDays(1).toString(),"start_hour",19,"hours",1,"courts",1))));
    }
}
