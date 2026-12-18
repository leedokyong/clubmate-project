package kr.clubmate.service;

import kr.clubmate.domain.*;
import kr.clubmate.repository.*;

import org.springframework.stereotype.Component;
import java.time.*;
// 알림 보내기
@Component
public class Activity {
    private final Db db; private final Clock clock;
    public Activity(Db db,Clock clock) { this.db=db; this.clock=clock; }
    // 한명에게 보내기
    public void notify(long userId,String type,String title,String body,String link) {
        db.insert("INSERT INTO notifications(user_id,type,title,body,link,created_at) VALUES(?,?,?,?,?,?)",userId,type,title,body,link,LocalDateTime.now(clock));
    }
    // 운영진 전체에게 보내기
    public void staff(long clubId,String type,String title,String body,String link) {
        for(var m:db.all("SELECT user_id FROM memberships WHERE club_id=? AND status='ACTIVE' AND role IN ('OWNER','STAFF')",clubId))
            notify(Db.id(m,"user_id"),type,title,body,link);
    }
    public java.util.List<java.util.Map<String,Object>> list(long userId) {
        return db.all("SELECT * FROM notifications WHERE user_id=? ORDER BY id DESC LIMIT 200",userId);
    }
    public void markAllRead(long userId) {
        db.update("UPDATE notifications SET is_read=TRUE WHERE user_id=? AND is_read=FALSE",userId);
    }
    // 알림함 기록
    public void audit(long clubId,Actor actor,String action,String target,String details) {
        db.insert("INSERT INTO audit_logs(club_id,actor_id,action,target,details,created_at) VALUES(?,?,?,?,?,?)",clubId==0?null:clubId,actor.id(),action,target,details,LocalDateTime.now(clock));
    }
}
