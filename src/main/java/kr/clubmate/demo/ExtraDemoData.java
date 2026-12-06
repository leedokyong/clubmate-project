package kr.clubmate.demo;

import kr.clubmate.service.*;
import kr.clubmate.repository.*;
import kr.clubmate.common.*;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
import java.time.*;

/**
 * 시연 데이터 추가분. 이미 만들어진 시연 DB에도 한 번만 들어갑니다. (계정 이메일로 중복 확인)
 *  - absent@clubmate.local : 불참 · 노쇼 알림을 받은 회원
 *  - gym@clubmate.local    : 승인된 체육관 운영자 (체육관 2곳, 대관 신청 2건)
 *  - gym2@clubmate.local   : 전체 관리자 승인을 기다리는 체육관 운영자 신청자
 */
@Component
@Profile("demo")
@Order(3)
public class ExtraDemoData implements CommandLineRunner {
    private final Db db; private final PasswordEncoder passwords; private final Clock clock; private final Activity activity;
    public ExtraDemoData(Db db,PasswordEncoder passwords,Clock clock,Activity activity){this.db=db;this.passwords=passwords;this.clock=clock;this.activity=activity;}

    @Override @Transactional(isolation=Isolation.READ_COMMITTED)
    public void run(String... args){
        db.one("SELECT lock_key FROM operation_locks WHERE lock_key='DEMO_SEED' FOR UPDATE");
        Names.lock(db);
        var badminton=db.maybe("SELECT id FROM clubs WHERE name='셔틀온 배드민턴'");
        var futsal=db.maybe("SELECT id FROM clubs WHERE name='위클리 풋살'");
        var owner=db.maybe("SELECT id FROM app_users WHERE email='owner@clubmate.local'");
        var member=db.maybe("SELECT id FROM app_users WHERE email='member@clubmate.local'");
        if(badminton==null||futsal==null||owner==null||member==null)return;
        LocalDateTime now=LocalDateTime.now(clock);String hash=passwords.encode("Clubmate123!");
        if(db.maybe("SELECT id FROM app_users WHERE email='absent@clubmate.local'")==null)
            attendance(Db.id(badminton,"id"),Db.id(futsal,"id"),Db.id(owner,"id"),hash,now);
        if(db.maybe("SELECT id FROM app_users WHERE email='gym@clubmate.local'")==null)
            gyms(Db.id(owner,"id"),Db.id(member,"id"),hash,now);
        genders();
    }

    /** 시연 계정에 성별을 채워 클럽 남녀 비율을 볼 수 있게 합니다. 이미 입력된 값은 건드리지 않습니다. */
    private void genders(){
        String[] female={"owner","absent"},male={"member","gym","gym2"};
        for(String k:female)db.update("UPDATE app_users SET gender='FEMALE' WHERE email=? AND gender=''",k+"@clubmate.local");
        for(String k:male)db.update("UPDATE app_users SET gender='MALE' WHERE email=? AND gender=''",k+"@clubmate.local");
        // friend1~24: 이름 순서대로 번갈아 지정하되 몇 명은 '미입력'으로 남겨 둡니다.
        for(int i=1;i<=24;i++){if(i%7==0)continue;db.update("UPDATE app_users SET gender=? WHERE email=? AND gender=''",i%2==1?"FEMALE":"MALE","friend"+i+"@clubmate.local");}
    }

    private void attendance(long badminton,long futsal,long owner,String hash,LocalDateTime now){
        long user=user("윤하준","absent@clubmate.local",hash,now.minusMonths(1));
        membership(badminton,user,"C",now.minusMonths(1));membership(futsal,user,null,now.minusMonths(1));
        db.insert("INSERT INTO sport_profiles(user_id,sport,grade,primary_position,secondary_position) VALUES(?,'BADMINTON','C','','')",user);
        db.insert("INSERT INTO sport_profiles(user_id,sport,grade,primary_position,secondary_position) VALUES(?,'FUTSAL',NULL,'MF','DF')",user);
        // 2주 전: 미리 연락하고 불참
        LocalDateTime twoWeeks=now.toLocalDate().minusDays(14).atTime(20,0);
        long older=db.insert("INSERT INTO events(club_id,title,sport,location,starts_at,ends_at,capacity,fee,lesson_fee,courts,court_capacity,cancel_until,promotion_until,payment_due,payment_hours,bank_name,bank_account,bank_holder,status,created_at) VALUES(?,?,'BADMINTON','마포 생활체육관',?,?,20,8000,0,3,4,?,?,?,24,'예시은행','000-0000-0000 (시연용)','시연용 계좌','COMPLETED',?)",
            badminton,"2주 전 정기 운동",twoWeeks,twoWeeks.plusHours(2),twoWeeks.minusHours(12),twoWeeks.minusHours(3),twoWeeks.minusHours(3),twoWeeks.minusDays(5));
        record(older,user,owner,"ABSENT","개인 사정으로 하루 전 연락",twoWeeks.minusDays(3),twoWeeks.plusHours(3));
        // 지난주: 연락 없이 노쇼
        var last=db.maybe("SELECT id,starts_at FROM events WHERE club_id=? AND title='지난주 정기 운동'",badminton);
        if(last!=null)record(Db.id(last,"id"),user,owner,"NOSHOW","연락 없이 나오지 않음",Db.time(last,"starts_at").minusDays(2),Db.time(last,"starts_at").plusHours(3));
        // 앞으로 있을 풋살: 운영진이 직접 '불참'을 눌러 알림을 확인해 볼 수 있도록 참석 확정 상태로 둡니다.
        var upcoming=db.maybe("SELECT id,starts_at FROM events WHERE club_id=? AND title='함께 뛰는 금요일 풋살'",futsal);
        if(upcoming!=null&&db.maybe("SELECT id FROM registrations WHERE event_id=? AND user_id=?",Db.id(upcoming,"id"),user)==null)
            db.insert("INSERT INTO registrations(event_id,user_id,status,payment_status,amount,due_at,created_at) VALUES(?,?,'CONFIRMED','UNPAID',12000,?,?)",Db.id(upcoming,"id"),user,Db.time(upcoming,"starts_at").minusHours(2),now);
    }
    private void record(long event,long user,long owner,String attendance,String note,LocalDateTime registered,LocalDateTime notifiedAt){
        db.insert("INSERT INTO registrations(event_id,user_id,status,payment_status,amount,paid_at,checked_by,attendance,attendance_note,created_at) VALUES(?,?,'CONFIRMED','CONFIRMED',8000,?,?,?,?,?)",event,user,registered.plusHours(1),owner,attendance,note,registered);
        String title=Db.str(db.one("SELECT title FROM events WHERE id=?",event),"title");String[] n=EventService.attendanceNotice(attendance,title,note);
        // 실제 기록 시각에 맞춰 알림 시간을 넣습니다. 문구는 EventService 가 보내는 것과 같습니다.
        db.insert("INSERT INTO notifications(user_id,type,title,body,link,created_at) VALUES(?,?,?,?,?,?)",user,"ATTENDANCE_"+attendance,n[0],n[1],"#/events/"+event,notifiedAt);
    }

    private void gyms(long owner,long member,String hash,LocalDateTime now){
        long gymUser=user("최관장","gym@clubmate.local",hash,now.minusDays(20));
        long operator=db.insert("INSERT INTO gym_operators(user_id,business_name,business_number,representative,phone,note,status,reviewed_by,reviewed_at,created_at,updated_at) VALUES(?,?,?,?,?,?,'APPROVED',(SELECT id FROM app_users WHERE email='admin@clubmate.local'),?,?,?)",
            gymUser,"마포스포츠센터 (시연)","1058170004","최관장","02-000-0000","시연용 사업자 정보입니다.",now.minusDays(19),now.minusDays(20),now.minusDays(19));
        long hall=db.insert("INSERT INTO gyms(operator_id,name,region,address,sports,courts,hourly_fee,open_hour,close_hour,phone,description,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)",
            operator,"마포 스포츠센터 실내체육관","서울 마포구","서울 마포구 시연로 12 (시연용 주소)","BADMINTON,VOLLEYBALL,BASKETBALL",6,20000,6,23,"02-000-0000","배드민턴 코트 6면. 샤워실·주차 가능. 실내화 필수. 시연용 체육관입니다.",now.minusDays(18),now.minusDays(18));
        db.insert("INSERT INTO gyms(operator_id,name,region,address,sports,courts,hourly_fee,open_hour,close_hour,phone,description,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)",
            operator,"망원 실내 풋살장","서울 마포구","서울 마포구 시연로 34 (시연용 주소)","FUTSAL",2,60000,8,24,"02-000-0001","인조잔디 실내 풋살장 2면. 조끼·공 무료 대여. 시연용 체육관입니다.",now.minusDays(10),now.minusDays(10));
        LocalDateTime nextWeek=now.toLocalDate().plusDays(7).atTime(19,0);
        db.insert("INSERT INTO gym_rentals(gym_id,user_id,starts_at,ends_at,courts,hourly_fee,total_fee,status,message,operator_note,created_at,decided_at) VALUES(?,?,?,?,3,20000,120000,'APPROVED',?,?,?,?)",
            hall,member,nextWeek,nextWeek.plusHours(2),"친구들과 복식 연습합니다.","당일 실내화 꼭 챙겨 주세요.",now.minusDays(2),now.minusDays(1));
        db.insert("INSERT INTO gym_rentals(gym_id,user_id,starts_at,ends_at,courts,hourly_fee,total_fee,status,message,created_at) VALUES(?,?,?,?,4,20000,160000,'REQUESTED',?,?)",
            hall,owner,nextWeek.plusDays(2).withHour(10),nextWeek.plusDays(2).withHour(12),"셔틀온 배드민턴 주말 정기 운동용으로 4면 부탁드립니다.",now.minusHours(5));
        activity.notify(member,"GYM_RENTAL_APPROVED","대관이 승인되었습니다","마포 스포츠센터 실내체육관 "+nextWeek.toString().replace('T',' ')+" · 코트 3면 · 120000원 · 당일 실내화 꼭 챙겨 주세요.","#/gyms/"+hall);
        activity.notify(gymUser,"GYM_RENTAL_REQUESTED","새 대관 신청","김지윤 님 · 마포 스포츠센터 실내체육관 "+nextWeek.plusDays(2).toLocalDate()+" 10시부터 2시간 · 코트 4면","#/gyms/manage");
        // 승인 대기 중인 신청자 (전체 관리자 화면에서 승인/반려를 시연)
        long applicant=user("이대표","gym2@clubmate.local",hash,now.minusDays(1));
        db.insert("INSERT INTO gym_operators(user_id,business_name,business_number,representative,phone,note,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?)",
            applicant,"영등포 테니스·배드민턴장 (시연)","2148630000","이대표","010-0000-0000","실내 배드민턴 4면 운영 예정입니다. 시연용 신청입니다.",now.minusHours(3),now.minusHours(3));
        for(var admin:db.all("SELECT id FROM app_users WHERE platform_admin=TRUE"))
            activity.notify(Db.id(admin,"id"),"GYM_OPERATOR_APPLIED","체육관 운영자 승인 요청","영등포 테니스·배드민턴장 (시연) (이대표) 님이 체육관 운영자 승인을 요청했습니다.","#/admin");
        
    }

    private long user(String name,String email,String hash,LocalDateTime at){return db.insert("INSERT INTO app_users(name,email,password_hash,region,platform_admin,created_at) VALUES(?,?,?,'서울',FALSE,?)",name,email,hash,at);}
    private void membership(long club,long user,String grade,LocalDateTime at){
        db.insert("INSERT INTO memberships(club_id,user_id,role,status,skill_grade,joined_at) VALUES(?,?,'MEMBER','ACTIVE',?,?)",club,user,grade,at);
        db.insert("INSERT INTO membership_periods(club_id,user_id,role,joined_at) VALUES(?,?,'MEMBER',?)",club,user,at);
    }
}
