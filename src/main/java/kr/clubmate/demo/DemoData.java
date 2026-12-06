package kr.clubmate.demo;

import kr.clubmate.service.*;
import kr.clubmate.domain.*;
import kr.clubmate.repository.*;
import kr.clubmate.common.*;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;

@Component
@Profile("demo")
@org.springframework.core.annotation.Order(1)
public class DemoData implements CommandLineRunner {
    private final Db db;private final PasswordEncoder passwords;private final Clock clock;private final Activity activity;
    public DemoData(Db db,PasswordEncoder passwords,Clock clock,Activity activity) { this.db=db;this.passwords=passwords;this.clock=clock;this.activity=activity; }
    @Override @Transactional(isolation=org.springframework.transaction.annotation.Isolation.READ_COMMITTED) public void run(String...args) {
        db.one("SELECT lock_key FROM operation_locks WHERE lock_key='DEMO_SEED' FOR UPDATE");
        Names.lock(db);
        if(Db.id(db.one("SELECT COUNT(*) AS n FROM app_users"),"n")>0) return;
        String hash=passwords.encode("Clubmate123!");LocalDateTime now=LocalDateTime.now(clock);
        long owner=user("김지윤","owner@clubmate.local",hash,false,now),member=user("이민준","member@clubmate.local",hash,false,now),admin=user("서비스 관리자","admin@clubmate.local",hash,true,now);
        List<Long> people=new ArrayList<>(List.of(owner,member));
        String[] names={"박서연","최도현","정하린","강준서","윤수빈","장지호","임예린","한시우","오유진","서지안","신우진","권채원","황건우","안소율","송현우","홍다은","문태오","백나은","조수호","유아린","배서준","남지우"};
        for(int i=0;i<names.length;i++) people.add(user(names[i],"friend"+(i+1)+"@clubmate.local",hash,false,now));
        long badminton=club("셔틀온 배드민턴","BADMINTON","서울 마포구","퇴근 후 가볍게 시작해도 좋아요. 함께 실력을 키우는 배드민턴 클럽입니다. 매주 정기 운동과 초급 레슨을 진행해요.","마포 생활체육관",37.5561,126.9122,"APPROVAL",now);
        long futsal=club("위클리 풋살","FUTSAL","서울 영등포구","포지션을 살려 함께 뛰는 풋살. 승부보다 매너, 혼자보다 팀을 먼저 생각합니다.","선유 풋살파크",37.5349,126.8960,"OPEN",now.plusSeconds(1));
        long running=club("리버사이드 러닝","RUNNING","서울 서초구","반포 한강에서 나만의 페이스를 찾아요. 5km부터 10km까지 편하게 달려요.","반포 한강공원",37.5104,126.9955,"OPEN",now.plusSeconds(2));
        for(int i=0;i<people.size();i++) {
            long u=people.get(i);String grade=new String[]{"B","C","A","D","C","B"}[i%6];
            membership(badminton,u,i==0?"OWNER":i==2?"STAFF":"MEMBER",i==23?"PENDING":"ACTIVE",grade,now.minusMonths(3).plusDays(i));
            db.insert("INSERT INTO sport_profiles(user_id,sport,grade,primary_position,secondary_position) VALUES(?,'BADMINTON',?,'','')",u,grade);
            if(i<18) {
                membership(futsal,u,i==0?"OWNER":"MEMBER","ACTIVE",null,now.minusMonths(2).plusDays(i));
                String position=new String[]{"GK","FW","MF","DF","FW","GK"}[i%6];
                db.insert("INSERT INTO sport_profiles(user_id,sport,grade,primary_position,secondary_position) VALUES(?,'FUTSAL',NULL,?,?)",u,position,"GK".equals(position)?"DF":"GK");
            }
            if(i<7) membership(running,u,i==0?"OWNER":"MEMBER","ACTIVE",null,now.minusDays(20));
        }
        LocalDateTime tomorrow=now.toLocalDate().plusDays(1).atTime(20,0);
        long first=event(badminton,"화요일 저녁, 셔틀 타임","BADMINTON","마포 생활체육관",tomorrow,18,8000,12000,3,4,now);
        long second=event(futsal,"함께 뛰는 금요일 풋살","FUTSAL","선유 풋살파크",now.toLocalDate().plusDays(4).atTime(20,0),20,12000,0,1,10,now);
        event(badminton,"주말 모닝 배드민턴","BADMINTON","마포 생활체육관",now.toLocalDate().plusDays(6).atTime(10,0),24,8000,12000,4,4,now);
        event(running,"한강 선셋 러닝 5km","RUNNING","반포 한강공원",now.toLocalDate().plusDays(3).atTime(18,30),30,0,0,1,30,now);
        for(int i=0;i<22;i++) {
            boolean lesson=i>=14&&i<18;String state=i<18?"CONFIRMED":"WAITLIST";
            String payment=i<10?"CONFIRMED":i<12?"REQUESTED":"UNPAID";if(i>=18) payment="UNPAID";
            long registration=db.insert("INSERT INTO registrations(event_id,user_id,status,payment_status,amount,due_at,payer_name,reported_amount,paid_at,checked_by,lesson,created_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",first,people.get(i),state,payment,8000+(lesson?12000:0),i<18?tomorrow.minusHours(3):null,i<12?db.one("SELECT name FROM app_users WHERE id=?",people.get(i)).get("name"):null,i<12?8000:null,i<10?now.minusHours(2):null,i<10?owner:null,lesson,now.minusHours(20).plusMinutes(i));
            if(i==10||i==11) activity.staff(badminton,"PAYMENT_REQUEST","입금 확인 요청",db.one("SELECT name FROM app_users WHERE id=?",people.get(i)).get("name")+" 님이 이체 완료를 알렸습니다.","#/events/"+first);
        }
        for(int i=0;i<16;i++) db.insert("INSERT INTO registrations(event_id,user_id,status,payment_status,amount,due_at,created_at) VALUES(?,?,'CONFIRMED','UNPAID',12000,?,?)",second,people.get(i),now.toLocalDate().plusDays(3).atTime(18,0),now.plusMinutes(i));
        long past=event(badminton,"지난주 정기 운동","BADMINTON","마포 생활체육관",now.toLocalDate().minusDays(7).atTime(20,0),20,8000,0,3,4,now.minusDays(10));
        db.update("UPDATE events SET status='COMPLETED' WHERE id=?",past);
        for(int i=0;i<14;i++) db.insert("INSERT INTO registrations(event_id,user_id,status,payment_status,amount,paid_at,checked_by,attendance,created_at) VALUES(?,?,'CONFIRMED','CONFIRMED',8000,?,?,'PRESENT',?)",past,people.get(i),now.minusDays(8),owner,now.minusDays(9));
        db.insert("INSERT INTO posts(club_id,user_id,type,title,body,created_at) VALUES(?,?,'NOTICE',?,?,?)",badminton,owner,"처음 오시는 분들도 환영해요 👋","실내 전용 운동화와 개인 라켓을 준비해 주세요. 참석 확정 후 참가비를 이체하고 ‘이체했어요’를 눌러 주세요.\n이 계좌는 시연용입니다. 실제 입금하지 마세요.",now.minusDays(2));
        db.insert("INSERT INTO posts(club_id,user_id,type,title,body,created_at) VALUES(?,?,'GENERAL',?,?,?)",badminton,member,"이번 주 같이 복식 연습하실 분?","기본기부터 차근차근 맞춰보고 싶어요. 초보자도 함께해요!",now.minusHours(8));
        db.insert("INSERT INTO posts(club_id,user_id,type,title,body,created_at) VALUES(?,?,'NOTICE',?,?,?)",futsal,owner,"풋살 전 포지션을 등록해 주세요","마이페이지에서 주 포지션과 보조 포지션을 등록하면 운영진이 팀을 배정할 때 참고할 수 있어요.",now.minusDays(1));
        activity.notify(member,"ATTENDANCE","화요일 운동 참석이 확정됐어요","운동 시간과 코트 배치를 확인해 주세요.","#/events/"+first);
        activity.notify(member,"PAYMENT_CONFIRMED","입금 확인이 완료됐어요","운영진이 참가비 입금을 확인했습니다.","#/events/"+first);
        activity.audit(badminton,new Actor(owner,"김지윤",false),"DEMO_CREATED","club:"+badminton,"시연 데이터 생성");
    }
    private long user(String name,String email,String hash,boolean admin,LocalDateTime now) { return db.insert("INSERT INTO app_users(name,email,password_hash,region,platform_admin,created_at) VALUES(?,?,?,'서울',?,?)",name,email,hash,admin,now); }
    private long club(String name,String sport,String region,String desc,String venue,double lat,double lng,String policy,LocalDateTime now) { return db.insert("INSERT INTO clubs(name,sport,region,description,venue,latitude,longitude,join_policy,bank_name,bank_account,bank_holder,created_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",name,sport,region,desc,venue,lat,lng,policy,"예시은행","000-0000-0000 (시연용)","시연용 계좌",now); }
    private void membership(long club,long user,String role,String status,String grade,LocalDateTime date) {
        db.insert("INSERT INTO memberships(club_id,user_id,role,status,skill_grade,joined_at) VALUES(?,?,?,?,?,?)",club,user,role,status,grade,date);
        if("ACTIVE".equals(status)) db.insert("INSERT INTO membership_periods(club_id,user_id,role,joined_at) VALUES(?,?,?,?)",club,user,role,date);
    }
    private long event(long club,String title,String sport,String location,LocalDateTime start,int capacity,int fee,int lesson,int courts,int courtCapacity,LocalDateTime created) { return db.insert("INSERT INTO events(club_id,title,sport,location,starts_at,ends_at,capacity,fee,lesson_fee,courts,court_capacity,cancel_until,promotion_until,payment_due,payment_hours,bank_name,bank_account,bank_holder,created_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",club,title,sport,location,start,start.plusHours(2),capacity,fee,lesson,courts,courtCapacity,start.minusHours(12),start.minusHours(3),start.minusHours(3),24,"예시은행","000-0000-0000 (시연용)","시연용 계좌",created); }
}
