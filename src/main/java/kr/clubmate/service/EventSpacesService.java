package kr.clubmate.service;

import kr.clubmate.domain.*;
import kr.clubmate.repository.*;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;


// 코트이름 정원 설정
@Service
public class EventSpacesService {
    private final Db db; private final Access access; private final Activity activity;
    public EventSpacesService(Db db, Access access, Activity activity) { this.db = db; this.access = access; this.activity = activity; }

    public Map<String, Object> get(long eventId) {
        Actor actor = access.current(); Map<String, Object> event = db.one("select * from events where id=?", eventId);
        access.member(Db.id(event, "club_id"), actor); return Map.of("spaces", EventSpaces.rows(db, event));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> update(long eventId, Map<String, Object> body) {
        Actor actor = access.current(); long clubId = Db.id(db.one("select club_id from events where id=?", eventId), "club_id");
        access.lockClub(clubId); Map<String, Object> event = db.one("select * from events where id=? for update", eventId);
        access.staff(clubId, actor); Access.require("OPEN".equals(event.get("status")), "진행 중인 운동에서만 공간 정원을 변경할 수 있습니다.");
        EventSpaces.replace(db, event, EventSpaces.parse(body.get("spaces")));
        activity.audit(clubId, actor, "EVENT_SPACES_UPDATED", "EVENT:" + eventId, "공간별 정원 변경 (0명 공간은 미사용)");
        return Map.of("spaces", EventSpaces.rows(db, event));
    }
}
