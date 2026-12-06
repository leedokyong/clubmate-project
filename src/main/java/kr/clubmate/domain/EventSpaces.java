package kr.clubmate.domain;

import kr.clubmate.service.*;
import kr.clubmate.repository.*;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

/** Space configuration shared by event creation, match generation and manual placement. */
public final class EventSpaces {
    public record Space(int spaceNo, String label, int capacity) {}
    private EventSpaces() {}

    public static int defaultCapacity(String sport) {
        return switch (sport) {
            case "BADMINTON", "TENNIS" -> 4;
            case "VOLLEYBALL" -> 12;
            case "RUNNING" -> 20;
            default -> 10;
        };
    }

    public static List<Space> spaces(Db db, Map<String, Object> event) {
        List<Map<String, Object>> stored = db.all("select space_no,label,capacity from event_spaces where event_id=? order by space_no", Db.id(event, "id"));
        if (!stored.isEmpty()) return stored.stream().map(p -> new Space((int) Db.id(p, "space_no"), Db.str(p, "label"), (int) Db.id(p, "capacity"))).toList();
        int courts = (int) Db.id(event, "courts");
        int capacity = event.get("court_capacity") == null ? defaultCapacity(Db.str(event, "sport")) : (int) Db.id(event, "court_capacity");
        return legacy(Db.str(event, "sport"), courts, capacity);
    }

    public static List<Map<String, Object>> rows(Db db, Map<String, Object> event) {
        return spaces(db, event).stream().map(p -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("space_no", p.spaceNo()); row.put("label", p.label()); row.put("capacity", p.capacity()); return row;
        }).toList();
    }

    public static void initialize(Db db, long eventId, String sport, int courts, int capacity) {
        if (db.maybe("select space_no from event_spaces where event_id=? limit 1", eventId) != null) return;
        write(db, eventId, legacy(sport, courts, capacity));
    }

    public static void replaceLegacy(Db db, Map<String, Object> event, Map<String, Object> changed) {
        List<Space> replacement = legacy(Db.str(changed, "sport"), (int) Db.id(changed, "courts"), (int) Db.id(changed, "court_capacity"));
        replace(db, event, replacement);
    }

    /** Caller must hold the club row and the event row, in that order. */
    public static void replace(Db db, Map<String, Object> event, List<Space> replacement) {
        validate(replacement);
        long eventId = Db.id(event, "id");
        String rounds = "BASKETBALL".equals(Db.str(event, "sport")) ? "" : " and round_no=1";
        List<Map<String, Object>> occupied = db.all("select * from assignments where event_id=? and category<>'REST'" + rounds, eventId);
        Map<String, Space> destinations = new HashMap<>();
        replacement.forEach(p -> destinations.put(p.label(), p));
        Map<String, List<Map<String, Object>>> groups = new HashMap<>();
        for (Map<String, Object> row : occupied) groups.computeIfAbsent(Db.str(row, "resource_label") + "\u0000" + Db.id(row, "round_no"), ignored -> new ArrayList<>()).add(row);
        for (List<Map<String, Object>> group : groups.values()) {
            Space target = destinations.get(Db.str(group.getFirst(), "resource_label"));
            require(target != null, "배정된 공간은 삭제하거나 이름을 변경할 수 없습니다. 먼저 해당 인원을 휴식으로 이동해 주세요.");
            require(group.size() <= target.capacity(), "기존 배정 인원보다 공간 정원을 줄일 수 없습니다. 먼저 초과 인원을 휴식으로 이동해 주세요.");
            long a = group.stream().filter(p -> "GAME".equals(p.get("category")) && "A".equals(p.get("side"))).count();
            long b = group.stream().filter(p -> "GAME".equals(p.get("category")) && "B".equals(p.get("side"))).count();
            require(a <= (target.capacity() + 1) / 2 && b <= target.capacity() / 2,
                    "기존 팀 인원이 새 공간 정원을 초과합니다. 먼저 초과 인원을 휴식으로 이동해 주세요.");
        }
        db.update("delete from event_spaces where event_id=?", eventId);
        write(db, eventId, replacement);
        db.update("update events set courts=?,court_capacity=? where id=?", replacement.size(), replacement.getFirst().capacity(), eventId);
    }

    public static List<Space> parse(Object value) {
        require(value instanceof List<?>, "공간 목록을 입력해 주세요.");
        List<Space> spaces = new ArrayList<>();
        for (Object item : (List<?>) value) {
            require(item instanceof Map<?, ?>, "공간 설정을 확인해 주세요.");
            Map<?, ?> row = (Map<?, ?>) item;
            require(row.get("label") instanceof String, "공간 이름을 입력해 주세요.");
            spaces.add(new Space(integer(row.get("space_no"), 1, 50), ((String) row.get("label")).trim(), integer(row.get("capacity"), 0, 1000)));
        }
        validate(spaces);
        return spaces.stream().sorted(Comparator.comparingInt(Space::spaceNo)).toList();
    }

    public static void validate(List<Space> spaces) {
        require(!spaces.isEmpty() && spaces.size() <= 50, "공간은 1~50개로 설정해 주세요.");
        Set<Integer> numbers = new HashSet<>(); Set<String> labels = new HashSet<>();
        for (Space p : spaces) {
            require(p.spaceNo() >= 1 && p.spaceNo() <= 50 && numbers.add(p.spaceNo()), "공간 번호는 중복 없이 1~50으로 설정해 주세요.");
            require(p.label() != null && !p.label().isBlank() && p.label().length() <= 80 && !MatchService.REST_AREA.equals(p.label()) && !MatchService.NEXT_UP.equals(p.label()), "공간 이름은 휴식 구역·다음 투입을 제외한 1~80자로 설정해 주세요.");
            require(labels.add(p.label().toLowerCase(Locale.ROOT)), "공간 이름이 중복되었습니다.");
            require(p.capacity() >= 0 && p.capacity() <= 1000, "공간 정원은 0~1000명으로 설정해 주세요. 0명은 미사용입니다.");
        }
    }

    private static List<Space> legacy(String sport, int courts, int capacity) {
        require(courts >= 1 && courts <= 50 && capacity >= 0 && capacity <= 1000, "공간 수와 정원을 확인해 주세요.");
        List<Space> result = new ArrayList<>();
        for (int i = 1; i <= courts; i++) result.add(new Space(i, MatchPlanner.resource(sport, i), capacity));
        return result;
    }
    private static void write(Db db, long eventId, List<Space> spaces) {
        for (Space p : spaces) db.update("insert into event_spaces(event_id,space_no,label,capacity) values(?,?,?,?)", eventId, p.spaceNo(), p.label(), p.capacity());
    }
    private static int integer(Object value, int min, int max) {
        require(value instanceof Integer || value instanceof Long || value instanceof Short || value instanceof Byte, "공간 번호와 정원은 정수로 입력해 주세요.");
        long number = ((Number) value).longValue(); require(number >= min && number <= max, "공간 번호와 정원 범위를 확인해 주세요."); return (int) number;
    }
    private static void require(boolean condition, String message) { if (!condition) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
