package kr.clubmate.service;

import kr.clubmate.domain.*;
import kr.clubmate.repository.*;

import org.springframework.stereotype.Component;
import java.time.*;

@Component
public class Activity {
    private final Db db; private final Clock clock;
    public Activity(Db db,Clock clock) { this.db=db; this.clock=clock; }
    public void notify(long userId,String type,String title,String body,String link) {
        db.insert("INSERT INTO notifications(user_id,type,title,body,link,created_at) VALUES(?,?,?,?,?,?)",userId,type,title,body,link,LocalDateTime.now(clock));
    }
    public void staff(long clubId,String type,String title,String body,String link) {
        for(var m:db.all("SELECT user_id FROM memberships WHERE club_id=? AND status='ACTIVE' AND role IN ('OWNER','STAFF')",clubId))
            notify(Db.id(m,"user_id"),type,title,body,link);
    }
    public void audit(long clubId,Actor actor,String action,String target,String details) {
        db.insert("INSERT INTO audit_logs(club_id,actor_id,action,target,details,created_at) VALUES(?,?,?,?,?,?)",clubId==0?null:clubId,actor.id(),action,target,details,LocalDateTime.now(clock));
    }
}
