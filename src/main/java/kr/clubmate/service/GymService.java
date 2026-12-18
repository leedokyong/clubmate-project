package kr.clubmate.service;

import kr.clubmate.domain.*;
import kr.clubmate.repository.*;
import kr.clubmate.common.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import static kr.clubmate.service.Access.*;

/**
 * 체육관 대관.
 * 1) 체육관 운영자는 사업자 정보로 신청하고, 전체 관리자가 승인해야 체육관을 올릴 수 있습니다.
 * 2) 대여료(코트 1면 · 1시간)는 승인된 체육관 운영자만 등록·수정합니다.
 * 3) 회원은 대관을 신청하고, 체육관 운영자가 승인하거나 거절합니다. 금액은 항상 서버가 계산합니다.
 * 잠금 순서: 운영자 신청서 → 체육관 → 대관 신청 (승인할 때 겹치는 시간의 코트 수를 다시 확인).
 */
@Service
public class GymService {
    static final Set<String> SPORTS=Set.of("BADMINTON","FUTSAL","TENNIS","BASKETBALL","VOLLEYBALL","OTHER");
    static final int MAX_DAYS_AHEAD=90, MAX_HOURS=12;
    private final Db db; private final Access access; private final Activity activity; private final Clock clock;
    public GymService(Db db,Access access,Activity activity,Clock clock){this.db=db;this.access=access;this.activity=activity;this.clock=clock;}
    private LocalDateTime now(){return LocalDateTime.now(clock);}

    // ───────── 사업자등록번호 ─────────
    /** 국세청 사업자등록번호 체크섬(10자리). 형식만 확인하며, 실제 사업자 여부는 전체 관리자가 확인합니다. */
    public static boolean validBusinessNumber(String digits){
        if(digits==null||!digits.matches("\\d{10}"))return false;
        int[] w={1,3,7,1,3,7,1,3,5};int sum=0;
        for(int i=0;i<9;i++)sum+=(digits.charAt(i)-'0')*w[i];
        sum+=((digits.charAt(8)-'0')*5)/10;
        return (10-sum%10)%10==digits.charAt(9)-'0';
    }
    static String businessDigits(Object value){return Objects.toString(value,"").replaceAll("[\\s-]","");}
    static String maskBusinessNumber(String digits){return digits.length()==10?digits.substring(0,3)+"-"+digits.substring(3,5)+"-*****":"";}

    // ───────── 공개 목록 ─────────
    private static final String VISIBLE="g.active=TRUE AND o.status='APPROVED'";
    public List<Map<String,Object>> list(String region,String sport){
        String sql="SELECT g.id,g.name,g.region,g.address,g.sports,g.courts,g.hourly_fee,g.open_hour,g.close_hour,g.description,o.business_name FROM gyms g JOIN gym_operators o ON o.id=g.operator_id WHERE "+VISIBLE;
        List<Object> args=new ArrayList<>();
        if(region!=null&&!region.isBlank()){sql+=" AND (g.region LIKE ? OR g.address LIKE ?)";String q="%"+region.strip().replace("%","")+"%";args.add(q);args.add(q);}
        if(sport!=null&&!sport.isBlank()){require(SPORTS.contains(sport),"종목을 확인해 주세요.");sql+=" AND CONCAT(',',g.sports,',') LIKE ?";args.add("%,"+sport+",%");}
        return db.all(sql+" ORDER BY g.updated_at DESC,g.id DESC LIMIT 200",args.toArray());
    }
    public Map<String,Object> detail(long id){
        var gym=db.maybe("SELECT g.*,o.business_name,o.representative,o.business_number,o.user_id operator_user_id FROM gyms g JOIN gym_operators o ON o.id=g.operator_id WHERE g.id=?",id);
        if(gym==null)throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"체육관을 찾을 수 없습니다.");
        Actor me=access.optional();boolean mine=me!=null&&Db.id(gym,"operator_user_id")==me.id();
        boolean visible=Db.flag(gym,"active")&&"APPROVED".equals(Db.str(db.one("SELECT status FROM gym_operators WHERE id=?",Db.id(gym,"operator_id")),"status"));
        if(!visible&&!mine&&(me==null||!me.platformAdmin()))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"체육관을 찾을 수 없습니다.");
        gym.put("business_number",maskBusinessNumber(Db.str(gym,"business_number")));gym.remove("operator_user_id");
        // 예약 현황은 시간과 코트 수만 공개합니다. 누가 빌렸는지는 보여주지 않습니다.
        var booked=db.all("SELECT starts_at,ends_at,courts FROM gym_rentals WHERE gym_id=? AND status='APPROVED' AND ends_at>? AND starts_at<? ORDER BY starts_at",id,now(),now().plusDays(MAX_DAYS_AHEAD));
        var result=new LinkedHashMap<String,Object>();result.put("gym",gym);result.put("booked",booked);result.put("mine",mine);
        result.put("myRentals",me==null?List.of():db.all("SELECT * FROM gym_rentals WHERE gym_id=? AND user_id=? ORDER BY starts_at DESC LIMIT 50",id,me.id()));
        return result;
    }

    // ───────── 체육관 운영자 ─────────
    public Map<String,Object> operatorHome(){
        Actor me=access.current();var app=db.maybe("SELECT * FROM gym_operators WHERE user_id=?",me.id());
        var result=new LinkedHashMap<String,Object>();result.put("application",app);
        result.put("license",app==null?null:db.maybe("SELECT id,original_name,content_type,size_bytes,created_at FROM gym_operator_documents WHERE operator_id=?",Db.id(app,"id")));
        if(app!=null&&"APPROVED".equals(Db.str(app,"status"))){
            result.put("gyms",db.all("SELECT * FROM gyms WHERE operator_id=? ORDER BY id",Db.id(app,"id")));
            result.put("rentals",db.all("SELECT r.*,g.name gym_name,u.name user_name,u.email user_email FROM gym_rentals r JOIN gyms g ON g.id=r.gym_id JOIN app_users u ON u.id=r.user_id WHERE g.operator_id=? ORDER BY CASE r.status WHEN 'REQUESTED' THEN 0 ELSE 1 END,r.starts_at DESC LIMIT 300",Db.id(app,"id")));
        } else {result.put("gyms",List.of());result.put("rentals",List.of());}
        return result;
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> apply(Map<String,Object> body){
        Actor me=access.current();
        String name=Input.text(body,"business_name",2,100),rep=Input.text(body,"representative",2,50),phone=Input.text(body,"phone",8,30),note=Input.text(body,"note",0,500);
        String number=businessDigits(body.get("business_number"));
        require(validBusinessNumber(number),"올바른 사업자등록번호가 아니에요. 사업자등록증의 10자리 번호를 다시 확인해 주세요.");
        require(phone.matches("[0-9+()\\- ]{8,30}"),"연락처를 확인해 주세요.");
        var existing=db.maybe("SELECT * FROM gym_operators WHERE user_id=? FOR UPDATE",me.id());
        var other=db.maybe("SELECT id FROM gym_operators WHERE business_number=? AND user_id<>?",number,me.id());
        require(other==null,"이미 다른 계정으로 신청된 사업자등록번호입니다.");
        if(existing==null){
            db.insert("INSERT INTO gym_operators(user_id,business_name,business_number,representative,phone,note,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?)",me.id(),name,number,rep,phone,note,now(),now());
        } else {
            String status=Db.str(existing,"status");
            require(!"APPROVED".equals(status),"이미 승인된 체육관 운영자입니다.");
            require(!"SUSPENDED".equals(status),"이용이 정지된 운영자 계정입니다. 전체 관리자에게 문의해 주세요.");
            db.update("UPDATE gym_operators SET business_name=?,business_number=?,representative=?,phone=?,note=?,status='PENDING',review_reason='',reviewed_by=NULL,reviewed_at=NULL,updated_at=? WHERE id=?",name,number,rep,phone,note,now(),Db.id(existing,"id"));
        }
        for(var admin:db.all("SELECT id FROM app_users WHERE platform_admin=TRUE AND enabled=TRUE"))
            activity.notify(Db.id(admin,"id"),"GYM_OPERATOR_APPLIED","체육관 운영자 승인 요청",name+" ("+rep+") 님이 체육관 운영자 승인을 요청했습니다.","#/admin");
        return Map.of("ok",true);
    }
    private Map<String,Object> approvedOperator(Actor me,boolean lock){
        var op=db.maybe("SELECT * FROM gym_operators WHERE user_id=?"+(lock?" FOR UPDATE":""),me.id());
        forbidden(op!=null&&"APPROVED".equals(Db.str(op,"status")),"전체 관리자의 승인을 받은 체육관 운영자만 이용할 수 있습니다.");
        return op;
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> saveGym(Long id,Map<String,Object> body){
        Actor me=access.current();var op=approvedOperator(me,true);
        String name=Input.text(body,"name",2,100),region=Input.text(body,"region",2,50),address=Input.text(body,"address",5,200),phone=Input.text(body,"phone",8,30),description=Input.text(body,"description",0,2000);
        List<String> sports=new ArrayList<>();
        Object raw=body.get("sports");
        for(String s:(raw instanceof Collection<?> c?c.stream().map(String::valueOf).toList():Arrays.asList(Objects.toString(raw,"").split(","))))
            if(!s.isBlank()){require(SPORTS.contains(s.strip()),"종목을 확인해 주세요.");if(!sports.contains(s.strip()))sports.add(s.strip());}
        require(!sports.isEmpty(),"가능한 종목을 하나 이상 선택해 주세요.");
        long courts=range(body,"courts",1,30,"코트 수"),fee=range(body,"hourly_fee",0,10_000_000,"대여료"),open=range(body,"open_hour",0,23,"운영 시작 시간"),close=range(body,"close_hour",1,24,"운영 종료 시간");
        require(open<close,"운영 종료 시간은 시작 시간보다 늦어야 합니다.");
        boolean active=!"false".equals(Objects.toString(body.getOrDefault("active",true)));
        if(id==null){
            long gymId=db.insert("INSERT INTO gyms(operator_id,name,region,address,sports,courts,hourly_fee,open_hour,close_hour,phone,description,active,created_at,updated_at) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?)",Db.id(op,"id"),name,region,address,String.join(",",sports),courts,fee,open,close,phone,description,active,now(),now());
            activity.audit(0,me,"GYM_CREATED","gym:"+gymId,name+" / 대여료 "+fee+"원");
            return Map.of("id",gymId);
        }
        var gym=db.maybe("SELECT * FROM gyms WHERE id=? FOR UPDATE",id);
        forbidden(gym!=null&&Db.id(gym,"operator_id")==Db.id(op,"id"),"내가 등록한 체육관만 수정할 수 있습니다.");
        db.update("UPDATE gyms SET name=?,region=?,address=?,sports=?,courts=?,hourly_fee=?,open_hour=?,close_hour=?,phone=?,description=?,active=?,updated_at=? WHERE id=?",name,region,address,String.join(",",sports),courts,fee,open,close,phone,description,active,now(),id);
        if(new BigDecimal(Objects.toString(gym.get("hourly_fee"))).longValue()!=fee)
            activity.audit(0,me,"GYM_FEE_CHANGED","gym:"+id,"대여료 "+gym.get("hourly_fee")+"원 → "+fee+"원 (이미 접수된 신청 금액은 바뀌지 않음)");
        return Map.of("id",id);
    }
    private static long range(Map<String,Object> body,String key,long min,long max,String label){
        long v;try{v=Long.parseLong(Objects.toString(body.get(key),"").strip());}catch(NumberFormatException e){throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,label+"을(를) 숫자로 입력해 주세요.");}
        require(v>=min&&v<=max,label+"은(는) "+min+"~"+max+" 사이로 입력해 주세요.");return v;
    }

    // ───────── 대관 신청 ─────────
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> requestRental(long gymId,Map<String,Object> body){
        Actor me=access.current();
        var gym=db.maybe("SELECT g.* FROM gyms g JOIN gym_operators o ON o.id=g.operator_id WHERE g.id=? AND "+VISIBLE,gymId);
        require(gym!=null,"대관 신청을 받을 수 없는 체육관입니다.");
        LocalDate date;try{date=LocalDate.parse(Objects.toString(body.get("date"),""));}catch(DateTimeException e){throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST,"대관 날짜를 확인해 주세요.");}
        long startHour=range(body,"start_hour",0,23,"시작 시간"),hours=range(body,"hours",1,MAX_HOURS,"이용 시간"),courts=range(body,"courts",1,30,"코트 수");
        String message=Input.text(body,"message",0,500);
        require(startHour>=Db.id(gym,"open_hour")&&startHour+hours<=Db.id(gym,"close_hour"),"운영 시간("+gym.get("open_hour")+"시~"+gym.get("close_hour")+"시) 안에서 신청해 주세요.");
        require(courts<=Db.id(gym,"courts"),"이 체육관의 코트는 "+gym.get("courts")+"면입니다.");
        LocalDateTime start=date.atTime((int)startHour,0),end=start.plusHours(hours);
        require(start.isAfter(now()),"지난 시간은 신청할 수 없습니다.");
        require(!start.isAfter(now().plusDays(MAX_DAYS_AHEAD)),"대관은 "+MAX_DAYS_AHEAD+"일 이내만 신청할 수 있습니다.");
        require(freeCourts(gym,start,end)>=courts,"이미 승인된 대관과 겹쳐 남은 코트가 부족합니다. 다른 시간을 골라 주세요.");
        require(db.maybe("SELECT id FROM gym_rentals WHERE gym_id=? AND user_id=? AND status='REQUESTED' AND starts_at<? AND ends_at>?",gymId,me.id(),end,start)==null,"같은 시간에 이미 대기 중인 신청이 있습니다.");
        long fee=new BigDecimal(Objects.toString(gym.get("hourly_fee"))).longValue(),total=fee*hours*courts;
        long rentalId=db.insert("INSERT INTO gym_rentals(gym_id,user_id,starts_at,ends_at,courts,hourly_fee,total_fee,message,created_at) VALUES(?,?,?,?,?,?,?,?,?)",gymId,me.id(),start,end,courts,fee,total,message,now());
        long operatorUser=Db.id(db.one("SELECT user_id FROM gym_operators WHERE id=?",Db.id(gym,"operator_id")),"user_id");
        activity.notify(operatorUser,"GYM_RENTAL_REQUESTED","새 대관 신청",me.name()+" 님 · "+Db.str(gym,"name")+" "+date+" "+startHour+"시부터 "+hours+"시간 · 코트 "+courts+"면","#/gyms/manage");
        return Map.of("id",rentalId,"total_fee",total);
    }
    /** 겹치는 시간대 중 가장 붐비는 1시간을 기준으로 남은 코트 수를 계산합니다. (대관은 정시 단위) */
    long freeCourts(Map<String,Object> gym,LocalDateTime start,LocalDateTime end){
        var rows=db.all("SELECT starts_at,ends_at,courts FROM gym_rentals WHERE gym_id=? AND status='APPROVED' AND starts_at<? AND ends_at>?",Db.id(gym,"id"),end,start);
        long busiest=0;
        for(LocalDateTime t=start;t.isBefore(end);t=t.plusHours(1)){
            LocalDateTime slot=t;long used=rows.stream().filter(r->Db.time(r,"starts_at").isBefore(slot.plusHours(1))&&Db.time(r,"ends_at").isAfter(slot)).mapToLong(r->Db.id(r,"courts")).sum();
            busiest=Math.max(busiest,used);
        }
        return Db.id(gym,"courts")-busiest;
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> decide(long rentalId,Map<String,Object> body){
        Actor me=access.current();var op=approvedOperator(me,false);
        String decision=Input.choice(body,"decision","","APPROVE","REJECT"),note=Input.text(body,"note",0,500);
        var peek=db.maybe("SELECT gym_id FROM gym_rentals WHERE id=?",rentalId);require(peek!=null,"대관 신청을 찾을 수 없습니다.");
        var gym=db.one("SELECT * FROM gyms WHERE id=? FOR UPDATE",Db.id(peek,"gym_id"));
        forbidden(Db.id(gym,"operator_id")==Db.id(op,"id"),"내 체육관의 신청만 처리할 수 있습니다.");
        var rental=db.one("SELECT * FROM gym_rentals WHERE id=? FOR UPDATE",rentalId);
        require("REQUESTED".equals(Db.str(rental,"status")),"이미 처리된 신청입니다.");
        if("APPROVE".equals(decision)){
            require(Db.time(rental,"starts_at").isAfter(now()),"이미 시작 시간이 지난 신청입니다.");
            require(freeCourts(gym,Db.time(rental,"starts_at"),Db.time(rental,"ends_at"))>=Db.id(rental,"courts"),"그 시간에 이미 승인된 대관이 있어 코트가 부족합니다. 거절하거나 신청자와 시간을 조정해 주세요.");
        } else require(!note.isBlank(),"거절 사유를 적어 주세요.");
        String status="APPROVE".equals(decision)?"APPROVED":"REJECTED";
        db.update("UPDATE gym_rentals SET status=?,operator_note=?,decided_at=? WHERE id=?",status,note,now(),rentalId);
        String when=Db.time(rental,"starts_at").toString().replace('T',' ');
        activity.notify(Db.id(rental,"user_id"),"GYM_RENTAL_"+status,"APPROVED".equals(status)?"대관이 승인되었습니다":"대관이 거절되었습니다",Db.str(gym,"name")+" "+when+" · 코트 "+rental.get("courts")+"면 · "+rental.get("total_fee")+"원"+(note.isBlank()?"":" · "+note),"#/gyms/"+gym.get("id"));
        activity.audit(0,me,"GYM_RENTAL_"+status,"gym_rental:"+rentalId,note);
        return Map.of("ok",true,"status",status);
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> cancel(long rentalId){
        Actor me=access.current();var rental=db.maybe("SELECT * FROM gym_rentals WHERE id=? FOR UPDATE",rentalId);
        forbidden(rental!=null&&Db.id(rental,"user_id")==me.id(),"내 대관 신청만 취소할 수 있습니다.");
        require(Set.of("REQUESTED","APPROVED").contains(Db.str(rental,"status")),"이미 끝난 신청입니다.");
        require(Db.time(rental,"starts_at").isAfter(now()),"시작 시간이 지난 대관은 취소할 수 없습니다.");
        db.update("UPDATE gym_rentals SET status='CANCELLED',decided_at=? WHERE id=?",now(),rentalId);
        var gym=db.one("SELECT g.name,o.user_id FROM gyms g JOIN gym_operators o ON o.id=g.operator_id WHERE g.id=?",Db.id(rental,"gym_id"));
        activity.notify(Db.id(gym,"user_id"),"GYM_RENTAL_CANCELLED","대관 신청이 취소되었습니다",me.name()+" 님 · "+Db.str(gym,"name")+" "+Db.time(rental,"starts_at").toString().replace('T',' '),"#/gyms/manage");
        return Map.of("ok",true);
    }
    public List<Map<String,Object>> myRentals(){
        return db.all("SELECT r.*,g.name gym_name,g.address FROM gym_rentals r JOIN gyms g ON g.id=r.gym_id WHERE r.user_id=? ORDER BY r.starts_at DESC LIMIT 100",access.current().id());
    }

    // ───────── 전체 관리자: 운영자 승인 ─────────
    private Actor admin(){Actor a=access.current();forbidden(a.platformAdmin(),"전체 관리자만 이용할 수 있습니다.");return a;}
    public List<Map<String,Object>> applications(){
        admin();
        return db.all("SELECT o.*,u.name user_name,u.email user_email,(SELECT COUNT(*) FROM gyms g WHERE g.operator_id=o.id) gym_count,d.original_name license_name,d.size_bytes license_size FROM gym_operators o JOIN app_users u ON u.id=o.user_id LEFT JOIN gym_operator_documents d ON d.operator_id=o.id ORDER BY CASE o.status WHEN 'PENDING' THEN 0 ELSE 1 END,o.updated_at DESC LIMIT 300");
    }
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Map<String,Object> review(long operatorId,Map<String,Object> body){
        Actor a=admin();String decision=Input.choice(body,"decision","","APPROVE","REJECT","SUSPEND"),reason=Input.text(body,"reason",0,500);
        var op=db.maybe("SELECT * FROM gym_operators WHERE id=? FOR UPDATE",operatorId);require(op!=null,"신청을 찾을 수 없습니다.");
        String status=Db.str(op,"status"),next=switch(decision){case "APPROVE"->"APPROVED";case "REJECT"->"REJECTED";default->"SUSPENDED";};
        if("APPROVE".equals(decision))require(!"APPROVED".equals(status),"이미 승인된 운영자입니다.");
        // 처음 승인할 때는 사업자등록증을 눈으로 확인한 뒤에만 승인할 수 있습니다.
        if("APPROVE".equals(decision)&&"PENDING".equals(status))require(db.maybe("SELECT id FROM gym_operator_documents WHERE operator_id=?",operatorId)!=null,"사업자등록증이 아직 올라오지 않았어요. 서류를 확인한 뒤 승인해 주세요.");
        if("REJECT".equals(decision)){require("PENDING".equals(status),"검토 대기 중인 신청만 거절할 수 있습니다.");require(!reason.isBlank(),"거절 사유를 적어 주세요.");}
        if("SUSPEND".equals(decision)){require("APPROVED".equals(status),"승인된 운영자만 정지할 수 있습니다.");require(!reason.isBlank(),"정지 사유를 적어 주세요.");}
        db.update("UPDATE gym_operators SET status=?,review_reason=?,reviewed_by=?,reviewed_at=?,updated_at=? WHERE id=?",next,reason,a.id(),now(),now(),operatorId);
        String title=switch(next){case "APPROVED"->"체육관 운영자로 승인되었습니다";case "REJECTED"->"체육관 운영자 신청이 반려되었습니다";default->"체육관 운영이 정지되었습니다";};
        String text=switch(next){case "APPROVED"->"이제 체육관과 대여료를 등록할 수 있습니다.";case "REJECTED"->"사유: "+reason+" · 정보를 고쳐 다시 신청할 수 있습니다.";default->"사유: "+reason+" · 등록한 체육관이 목록에서 숨겨집니다.";};
        activity.notify(Db.id(op,"user_id"),"GYM_OPERATOR_"+next,title,text,"#/gyms/manage");
        activity.audit(0,a,"GYM_OPERATOR_"+next,"gym_operator:"+operatorId,Db.str(op,"business_name")+" / "+reason);
        return Map.of("ok",true,"status",next);
    }
}
