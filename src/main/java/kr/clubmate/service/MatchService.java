package kr.clubmate.service;

import kr.clubmate.domain.*;
import kr.clubmate.repository.*;
import kr.clubmate.common.*;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;


// 코트자동 배정 급수
@Service
public class MatchService {
    /** Rest-area labels. "다음 투입" is an ordered queue of who goes in next; both are REST rows. */
    public static final String REST_AREA = "휴식 구역", NEXT_UP = "다음 투입";
    private static final Set<String> SPORTS = Set.of("BADMINTON", "FUTSAL", "TENNIS", "BASKETBALL", "RUNNING", "VOLLEYBALL", "OTHER");
    private static final Set<String> GRADES = Set.of("A", "B", "C", "D", "E");
    private static final Set<String> GRADED_SPORTS = Set.of("BADMINTON", "TENNIS");
    private static final Set<String> POSITIONS = Set.of("GK", "FW", "MF", "DF");
    private final Db db;
    private final Access access;
    private final Activity activity;
    private final MatchPlanner planner = new MatchPlanner();

    public MatchService(Db db, Access access, Activity activity) {
        this.db = db; this.access = access; this.activity = activity;
    }

    public Map<String, Object> profile() {
        Actor actor = access.current();
        Map<String, Object> user = db.one("select id,name,email,region,bio,gender,created_at from app_users where id=?", actor.id());
        List<Map<String, Object>> sports = db.all("""
                select sport,case when sport in ('BADMINTON','TENNIS') then grade else null end as grade,
                       case when sport='FUTSAL' then primary_position else '' end as primary_position,
                       case when sport='FUTSAL' then secondary_position else '' end as secondary_position
                from sport_profiles where user_id=? order by sport
                """, actor.id());
        List<Map<String, Object>> memberships = db.all("""
                select m.id,m.club_id,c.name as club_name,c.sport,c.region,m.role,m.status,
                       case when c.sport in ('BADMINTON','TENNIS') then m.skill_grade else null end as skill_grade,
                       m.joined_at,m.left_at
                from memberships m join clubs c on c.id=m.club_id
                where m.user_id=? order by m.joined_at desc,m.id desc
                """, actor.id());
        List<Map<String, Object>> history = db.all("""
                select p.id,p.club_id,c.name as club_name,c.sport,c.region,
                       case when p.left_at is null then coalesce(m.role,p.role) else p.role end as role,
                       case when p.left_at is null then 'ACTIVE' else coalesce(p.end_reason,'LEFT') end as status,
                       p.joined_at,p.left_at,p.end_reason
                from membership_periods p join clubs c on c.id=p.club_id
                left join memberships m on m.club_id=p.club_id and m.user_id=p.user_id
                where p.user_id=? order by p.joined_at desc,p.id desc
                """, actor.id());
        List<Map<String, Object>> attendance = db.all("""
                select r.id,r.event_id,e.club_id,c.name as club_name,e.title,e.sport,e.starts_at,e.ends_at,
                       e.status as event_status,r.status,r.attendance,r.attendance_note,r.lesson,
                       r.amount,r.payment_status
                from registrations r join events e on e.id=r.event_id join clubs c on c.id=e.club_id
                where r.user_id=? order by e.starts_at desc,r.id desc
                """, actor.id());
        long attended = attendance.stream().filter(row -> "PRESENT".equals(row.get("attendance"))).count();
        long noShows = attendance.stream().filter(row -> "NOSHOW".equals(row.get("attendance"))).count();
        long clubs = memberships.stream().filter(row -> "ACTIVE".equals(row.get("status"))).count();
        return Map.of("user", user, "sports", sports, "memberships", memberships, "history", history, "attendance", attendance,
                "stats", Map.of("attended", attended, "noShows", noShows, "clubs", clubs));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateProfile(Map<String, Object> body) {
        Actor actor = access.current();
        String name = Names.nickname(body.get("name"));
        String region = text(body, "region", 0, 100);
        String bio = text(body, "bio", 0, 1000);
        // 성별은 선택 항목입니다. 보내지 않으면 기존 값을 유지합니다.
        String gender = body.containsKey("gender") ? Input.choice(body, "gender", "", "", "MALE", "FEMALE") : null;
        Names.lock(db);
        var account=db.one("SELECT id,enabled FROM app_users WHERE id=? FOR UPDATE",actor.id());
        Access.forbidden(Db.flag(account,"enabled"),"이용이 제한된 계정입니다.");
        Names.requireAvailable(db,"nickname",name,actor.id());
        db.update("update app_users set name=?,region=?,bio=?,gender=coalesce(?,gender) where id=?", name, region, bio, gender, actor.id());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateSport(Map<String, Object> body) {
        Actor actor = access.current();
        String sport = text(body, "sport", 1, 30);
        check(SPORTS.contains(sport), "지원하는 종목을 선택해 주세요.");
        String grade = nullableText(body, "grade", 1);
        check(grade == null || GRADES.contains(grade), "급수는 A~E 중 선택하거나 비워 주세요.");
        check(grade == null || GRADED_SPORTS.contains(sport), "급수는 배드민턴·테니스에서만 설정할 수 있습니다.");
        String primary = nullableText(body, "primary_position", 10);
        String secondary = nullableText(body, "secondary_position", 10);
        if ("FUTSAL".equals(sport)) {
            check(primary == null || POSITIONS.contains(primary), "주 포지션은 GK/FW/MF/DF 중 선택해 주세요.");
            check(secondary == null || POSITIONS.contains(secondary), "보조 포지션은 GK/FW/MF/DF 중 선택해 주세요.");
            check(primary == null || !primary.equals(secondary), "주 포지션과 보조 포지션은 다르게 선택해 주세요.");
            check(secondary == null || primary != null, "보조 포지션을 선택하려면 주 포지션을 먼저 선택해 주세요.");
        } else {
            check(primary == null && secondary == null, "포지션 설정은 풋살 종목에서 사용할 수 있습니다.");
        }
        primary = primary == null ? "" : primary;
        secondary = secondary == null ? "" : secondary;
        // The user row serializes initial profile creation under the unique user/sport constraint.
        db.one("select id from app_users where id=? for update", actor.id());
        Map<String, Object> current = db.maybe("select id from sport_profiles where user_id=? and sport=?", actor.id(), sport);
        if (current == null) {
            db.insert("insert into sport_profiles(user_id,sport,grade,primary_position,secondary_position) values(?,?,?,?,?)",
                    actor.id(), sport, grade, primary, secondary);
        } else {
            db.update("update sport_profiles set grade=?,primary_position=?,secondary_position=? where id=?",
                    grade, primary, secondary, Db.id(current, "id"));
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void updateOfficialGrade(long clubId, long userId, Map<String, Object> body) {
        Actor actor = access.current();
        Map<String, Object> club = db.one("select id,status,sport from clubs where id=? for update", clubId);
        access.staff(clubId, actor);
        check("ACTIVE".equals(club.get("status")), "운영 중인 클럽에서만 급수를 변경할 수 있습니다.");
        check(GRADED_SPORTS.contains(Db.str(club, "sport")), "클럽 공식 급수는 배드민턴·테니스 클럽에서만 설정할 수 있습니다.");
        Map<String, Object> member = db.one("select * from memberships where club_id=? and user_id=? for update", clubId, userId);
        check("ACTIVE".equals(member.get("status")), "현재 클럽 회원의 급수만 변경할 수 있습니다.");
        check(body.containsKey("grade"), "변경할 급수를 입력해 주세요.");
        String grade = nullableText(body, "grade", 1);
        check(grade == null || GRADES.contains(grade), "급수는 A~E 중 선택하거나 비워 주세요.");
        String previous = Db.str(member, "skill_grade");
        db.update("update memberships set skill_grade=? where id=?", grade, Db.id(member, "id"));
        activity.audit(clubId, actor, "MEMBER_SKILL_CHANGED", "USER:" + userId,
                "클럽 공식 급수: " + (previous == null || previous.isBlank() ? "미설정" : previous) + " → " + (grade == null ? "미설정" : grade));
        activity.notify(userId, "SKILL", "클럽 급수가 변경되었습니다", "운영진이 클럽 공식 급수를 " + (grade == null ? "미설정" : grade) + "으로 변경했습니다.", "#/clubs/" + clubId);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> generate(long eventId, Map<String, Object> body) {
        Actor actor = access.current();
        Map<String, Object> event = editableEvent(eventId, actor);
        int rounds = body.containsKey("rounds") ? integer(body, "rounds", 1, 12) : 1;
        check("BASKETBALL".equals(event.get("sport")) || rounds == 1, "라운드 생성은 농구에서만 사용할 수 있습니다. 이 종목은 단일 배정으로 생성해 주세요.");
        String mode = body.containsKey("mode") ? text(body, "mode", 1, 20) : "BALANCED";
        check(Set.of("BALANCED", "SIMILAR").contains(mode), "배정 방식은 BALANCED 또는 SIMILAR를 선택해 주세요.");
        if (body.containsKey("present_only")) check(body.get("present_only") instanceof Boolean, "출석자만 배정 값은 true 또는 false여야 합니다.");
        boolean presentOnly = Boolean.TRUE.equals(body.get("present_only"));
        List<MatchPlanner.Player> people = players(event);
        if (presentOnly) {
            Set<Long> present = new HashSet<>();
            db.all("select user_id from registrations where event_id=? and status='CONFIRMED' and attendance='PRESENT'", eventId)
                    .forEach(r -> present.add(Db.id(r, "user_id")));
            people = people.stream().filter(p -> present.contains(p.id())).toList();
            check(!people.isEmpty(), "출석 처리된 회원이 없습니다. 코트 화면에서 도착한 회원을 먼저 출석 처리해 주세요.");
        }
        check(!people.isEmpty(), "배정할 참석자가 없습니다. 참석 확정 회원을 먼저 등록해 주세요.");
        List<MatchPlanner.Space> configured = EventSpaces.spaces(db, event).stream()
                .map(p -> new MatchPlanner.Space(p.label(), p.capacity())).toList();
        List<MatchPlanner.Placement> planned = planner.plan(Db.str(event, "sport"), configured, people, rounds, mode);
        db.update("delete from assignments where event_id=?" + ("BASKETBALL".equals(event.get("sport")) ? "" : " and round_no=1"), eventId);
        for (MatchPlanner.Placement p : planned) {
            db.insert("""
                    insert into assignments(event_id,round_no,resource_label,group_label,category,side,user_id,position)
                    values(?,?,?,?,?,?,?,?)
                    """, eventId, p.roundNo(), p.resourceLabel(), p.groupLabel(), p.category(), p.side(), p.userId(), p.position());
        }
        activity.audit(Db.id(event, "club_id"), actor, "MATCH_GENERATED", "EVENT:" + eventId,
                ("BASKETBALL".equals(event.get("sport")) ? rounds + "라운드" : "단일 배정") + " / " + mode + " / " + people.size() + "명" + (presentOnly ? " (출석자만)" : "") + " (현재 배정 교체)");
        return Map.of("assignments", assignments(event));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void adjust(long eventId, Map<String, Object> body) {
        Actor actor = access.current();
        Map<String, Object> event = editableEvent(eventId, actor);
        int round = body.containsKey("round_no") ? integer(body, "round_no", 1, 12) : 1;
        check("BASKETBALL".equals(event.get("sport")) || round == 1, "이 종목은 단일 배정만 변경할 수 있습니다. 농구에서만 라운드를 선택해 주세요.");
        long userId = longInteger(body, "user_id");
        Map<Long, MatchPlanner.Player> eligible = new HashMap<>();
        for (MatchPlanner.Player p : players(event)) eligible.put(p.id(), p);
        check(eligible.containsKey(userId), "참석 확정 상태이며 불참·노쇼가 아닌 클럽 회원만 배정할 수 있습니다.");
        if (body.containsKey("auto_place")) check(body.get("auto_place") instanceof Boolean, "자동 배치 값은 true 또는 false여야 합니다.");
        Map<String, Object> placement = Boolean.TRUE.equals(body.get("auto_place"))
                ? autoPlacement(event, round, userId, eligible.get(userId), body) : body;
        String category = text(placement, "category", 1, 20);
        check(Set.of("GAME", "REST", "LESSON").contains(category), "경기·휴식·레슨 중 배정 유형을 선택해 주세요.");
        String sport = Db.str(event, "sport");
        String resource = text(placement, "resource_label", 1, 80);
        String group = text(placement, "group_label", 1, 80);
        String side = text(placement, "side", 0, 10);
        String position = text(placement, "position", 0, 10);
        int slots = 0;
        if ("REST".equals(category)) {
            resource = NEXT_UP.equals(resource) ? NEXT_UP : REST_AREA;
            group = NEXT_UP.equals(resource) ? NEXT_UP : "휴식";
            check(side.isEmpty() && position.isEmpty(), "휴식 배정에는 팀과 포지션을 비워 주세요.");
        } else {
            slots = space(event, resource).capacity();
            check(slots > 0, "정원이 0명인 미사용 공간에는 배정할 수 없습니다. 공간 정원을 먼저 설정해 주세요.");
            if ("LESSON".equals(category)) {
                check(eligible.get(userId).lesson(), "레슨 신청 회원만 레슨에 배정할 수 있습니다.");
                check(side.isEmpty() && position.isEmpty(), "레슨 배정에는 팀과 포지션을 비워 주세요.");
            } else {
                check(Set.of("A", "B").contains(side), "경기 팀은 A 또는 B로 설정해 주세요.");
                if ("FUTSAL".equals(sport)) {
                    check(POSITIONS.contains(position), "풋살 포지션은 GK/FW/MF/DF 중 선택해 주세요.");
                } else check(position.isEmpty(), "이 종목은 포지션을 비워 주세요.");
            }
        }
        // Remove only this person's old slot. A validation failure rolls this deletion back.
        db.update("delete from assignments where event_id=? and round_no=? and user_id=?", eventId, round, userId);
        if (!"REST".equals(category)) {
            List<Map<String, Object>> occupants = db.all("select * from assignments where event_id=? and round_no=? and resource_label=?", eventId, round, resource);
            check(occupants.stream().allMatch(p -> category.equals(p.get("category"))), "같은 코트에 경기와 레슨을 동시에 배정할 수 없습니다.");
            check(occupants.size() < slots, "이 코트·구장의 정원이 찼습니다.");
            if ("GAME".equals(category)) {
                final String targetSide = side;
                List<Map<String, Object>> teammates = occupants.stream().filter(p -> targetSide.equals(p.get("side"))).toList();
                int sideCapacity = "A".equals(side) ? (slots + 1) / 2 : slots / 2;
                check(teammates.size() < sideCapacity, "이 팀의 정원이 찼습니다. 다른 팀 또는 휴식으로 이동해 주세요.");
                if ("FUTSAL".equals(sport) && "GK".equals(position)) {
                    check(teammates.stream().noneMatch(p -> "GK".equals(p.get("position"))), "한 팀에는 골키퍼를 한 명만 배정할 수 있습니다.");
                }
            }
        }
        db.insert("""
                insert into assignments(event_id,round_no,resource_label,group_label,category,side,user_id,position)
                values(?,?,?,?,?,?,?,?)
                """, eventId, round, resource, group, category, side, userId, position);
        activity.audit(Db.id(event, "club_id"), actor, "MATCH_ADJUSTED", "EVENT:" + eventId + "/USER:" + userId,
                round + "라운드 / " + resource + " / " + category + " / " + side + " / " + position);
    }

    /** Parent club/event locks are held before deriving any destination category or team. */
    private Map<String, Object> autoPlacement(Map<String, Object> event, int round, long userId,
                                               MatchPlanner.Player player, Map<String, Object> body) {
        String resource = text(body, "resource_label", 1, 80);
        if (REST_AREA.equals(resource)) return Map.of("resource_label", resource, "category", "REST",
                "group_label", "휴식", "side", "", "position", "");
        if (NEXT_UP.equals(resource)) return Map.of("resource_label", resource, "category", "REST",
                "group_label", NEXT_UP, "side", "", "position", "");
        String sport = Db.str(event, "sport");
        int slots = space(event, resource).capacity();
        check(slots > 0, "정원이 0명인 미사용 공간에는 배정할 수 없습니다. 공간 정원을 먼저 설정해 주세요.");
        long eventId = Db.id(event, "id");
        Map<String, Object> current = db.maybe("select * from assignments where event_id=? and round_no=? and user_id=?", eventId, round, userId);
        List<Map<String, Object>> occupants = db.all("select * from assignments where event_id=? and round_no=? and resource_label=? and user_id<>? order by id", eventId, round, resource, userId);
        String category = occupants.isEmpty()
                ? (current != null && Set.of("GAME", "LESSON").contains(Db.str(current, "category"))
                    ? Db.str(current, "category") : player.lesson() ? "LESSON" : "GAME")
                : Db.str(occupants.getFirst(), "category");
        check(Set.of("GAME", "LESSON").contains(category)
                        && occupants.stream().allMatch(p -> category.equals(p.get("category"))),
                "같은 코트에 경기와 레슨을 동시에 배정할 수 없습니다.");
        if ("LESSON".equals(category)) return Map.of("resource_label", resource, "category", category,
                "group_label", "레슨", "side", "", "position", "");
        check(occupants.size() < slots, "이 코트·구장의 정원이 찼습니다.");
        String position = "";
        if ("FUTSAL".equals(sport)) {
            position = text(body, "position", 0, 10);
            if (position.isBlank() && current != null && "GAME".equals(current.get("category"))
                    && POSITIONS.contains(Db.str(current, "position"))) position = Db.str(current, "position");
            if (position.isBlank()) position = POSITIONS.contains(player.primaryPosition()) ? player.primaryPosition()
                    : POSITIONS.contains(player.secondaryPosition()) ? player.secondaryPosition() : "MF";
            check(POSITIONS.contains(position), "풋살 포지션은 GK/FW/MF/DF 중 선택해 주세요.");
        }
        boolean keeper = "FUTSAL".equals(sport) && "GK".equals(position);
        Map<String, Integer> counts = new HashMap<>();
        List<String> availableSides = new ArrayList<>();
        for (String side : List.of("A", "B")) {
            List<Map<String, Object>> team = occupants.stream().filter(p -> side.equals(p.get("side"))).toList();
            counts.put(side, team.size());
            int limit = "A".equals(side) ? (slots + 1) / 2 : slots / 2;
            if (team.size() < limit && (!keeper || team.stream().noneMatch(p -> "GK".equals(p.get("position"))))) availableSides.add(side);
        }
        check(!availableSides.isEmpty(), keeper ? "골키퍼를 배정할 수 있는 팀이 없습니다. 다른 포지션이나 구장을 선택해 주세요."
                : "이 코트·구장의 팀 정원이 찼습니다. 다른 코트 또는 휴식으로 이동해 주세요.");
        String side = null;
        if (current != null && "GAME".equals(current.get("category")) && resource.equals(current.get("resource_label"))
                && availableSides.contains(Db.str(current, "side"))) side = Db.str(current, "side");
        if (side == null) side = availableSides.stream().min(Comparator.comparingInt((String team) -> counts.get(team))
                .thenComparing(team -> team)).orElseThrow();
        return Map.of("resource_label", resource, "category", category, "group_label", "경기", "side", side, "position", position);
    }

    private Map<String, Object> editableEvent(long eventId, Actor actor) {
        long clubId = Db.id(db.one("select club_id from events where id=?", eventId), "club_id");
        access.lockClub(clubId);
        Map<String, Object> event = db.one("select * from events where id=? for update", eventId);
        access.staff(clubId, actor);
        Map<String, Object> club = db.one("select status from clubs where id=?", clubId);
        check("ACTIVE".equals(club.get("status")), "운영 중인 클럽에서만 배정할 수 있습니다.");
        check("OPEN".equals(event.get("status")), "취소되거나 종료된 운동은 배정을 변경할 수 없습니다.");
        return event;
    }

    private List<MatchPlanner.Player> players(Map<String, Object> event) {
        String sport = Db.str(event, "sport");
        return db.all("""
                select u.id,u.name,coalesce(m.skill_grade,p.grade,'C') as effective_grade,
                       p.primary_position,p.secondary_position,r.lesson
                from registrations r join app_users u on u.id=r.user_id
                join memberships m on m.user_id=r.user_id and m.club_id=? and m.status='ACTIVE'
                left join sport_profiles p on p.user_id=u.id and p.sport=?
                where r.event_id=? and r.status='CONFIRMED' and r.attendance in ('UNCHECKED','PRESENT')
                      and u.enabled=true order by r.created_at,r.id
                """, Db.id(event, "club_id"), Db.str(event, "sport"), Db.id(event, "id"))
                .stream().map(p -> new MatchPlanner.Player(Db.id(p, "id"), Db.str(p, "name"),
                        GRADED_SPORTS.contains(sport) ? Db.str(p, "effective_grade") : "C",
                        "FUTSAL".equals(sport) ? Db.str(p, "primary_position") : "",
                        "FUTSAL".equals(sport) ? Db.str(p, "secondary_position") : "", bool(p.get("lesson")))).toList();
    }

    private EventSpaces.Space space(Map<String, Object> event, String resource) {
        EventSpaces.Space found = EventSpaces.spaces(db, event).stream().filter(p -> p.label().equals(resource)).findFirst().orElse(null);
        check(found != null, "운동에 설정된 코트·구장을 선택해 주세요."); return found;
    }

    private List<Map<String, Object>> assignments(Map<String, Object> event) {
        return db.all("""
                select a.*,u.name from assignments a join app_users u on u.id=a.user_id
                where a.event_id=?
                """ + ("BASKETBALL".equals(event.get("sport")) ? "" : " and a.round_no=1")
                + " order by a.round_no,a.resource_label,a.side,a.id", Db.id(event, "id"));
    }

    private int number(Map<String, Object> map, String key) { return Math.toIntExact(Db.id(map, key)); }
    private boolean bool(Object value) { return Boolean.TRUE.equals(value) || (value instanceof Number n && n.intValue() != 0) || "true".equalsIgnoreCase(String.valueOf(value)); }
    private static void check(boolean condition, String message) {
        if (!condition) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    private String text(Map<String, Object> body, String key, int min, int max) {
        Object raw = body.get(key);
        check(raw == null || raw instanceof String, key + " 값을 문자열로 입력해 주세요.");
        String value = raw == null ? "" : ((String) raw).trim();
        check(value.length() >= min && value.length() <= max, key + " 값을 " + min + "~" + max + "자 이내로 입력해 주세요.");
        return value;
    }
    private String nullableText(Map<String, Object> body, String key, int max) {
        String value = text(body, key, 0, max);
        return value.isEmpty() ? null : value;
    }
    private int integer(Map<String, Object> body, String key, int min, int max) {
        long value = longInteger(body, key);
        check(value >= min && value <= max, key + " 값은 " + min + "~" + max + " 범위로 입력해 주세요.");
        return (int) value;
    }
    private long longInteger(Map<String, Object> body, String key) {
        Object value = body.get(key);
        check(value instanceof Number && !(value instanceof Double) && !(value instanceof Float), key + " 값을 정수로 입력해 주세요.");
        long result = ((Number) value).longValue();
        check(result > 0, key + " 값은 양수여야 합니다.");
        return result;
    }
}
