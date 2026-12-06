package kr.clubmate.domain;

import java.util.*;
import java.util.stream.Collectors;

/** Deterministic, bounded heuristic. It does not infer ability or promise an optimal tournament. */
public final class MatchPlanner {
    public record Player(long id, String name, String grade, String primaryPosition,
                         String secondaryPosition, boolean lesson) {
        int level() {
            return switch (grade == null ? "" : grade) {
                case "A" -> 5; case "B" -> 4; case "D" -> 2; case "E" -> 1; default -> 3;
            };
        }
        boolean keeper() {
            return "GK".equals(primaryPosition) || "GK".equals(secondaryPosition);
        }
    }
    public record Placement(int roundNo, String resourceLabel, String groupLabel, String category,
                            String side, long userId, String position) {}

    private record TeamGame(List<Player> a, List<Player> b) {}
    private record Candidate(List<TeamGame> games, double score) {}

    public record Space(String label, int capacity) {}

    /** Compatibility wrapper: the requested capacity is now a configurable maximum. */
    public List<Placement> plan(String sport, int courts, int requestedCapacity,
                                List<Player> players, int rounds, String mode) {
        if (courts < 1 || courts > 50) throw new IllegalArgumentException("공간은 1~50개로 설정해 주세요.");
        List<Space> spaces = new ArrayList<>();
        for (int i = 1; i <= courts; i++) spaces.add(new Space(resource(sport, i), requestedCapacity));
        return plan(sport, spaces, players, rounds, mode);
    }

    public List<Placement> plan(String sport, List<Space> spaces,
                                List<Player> players, int rounds, String mode) {
        if (spaces == null || spaces.isEmpty() || spaces.size() > 50 || rounds < 1 || rounds > 12
                || (!"BASKETBALL".equals(sport) && rounds != 1)
                || !Set.of("BALANCED", "SIMILAR").contains(mode)) {
            throw new IllegalArgumentException("농구는 1~12라운드, 다른 종목은 단일 배정으로 생성해 주세요.");
        }
        Set<String> labels = new HashSet<>();
        for (Space space : spaces) if (space.label() == null || space.label().isBlank()
                || !labels.add(space.label()) || space.capacity() < 0 || space.capacity() > 1000)
            throw new IllegalArgumentException("공간 이름과 0~1000명 정원을 확인해 주세요.");
        if (players.stream().map(Player::id).distinct().count() != players.size())
            throw new IllegalArgumentException("참석자가 중복되었습니다.");
        if (!Set.of("BADMINTON", "TENNIS").contains(sport)) {
            players = players.stream().map(p -> new Player(p.id(), p.name(), "C", p.primaryPosition(),
                    p.secondaryPosition(), p.lesson())).toList();
        }
        List<Space> active = spaces.stream().filter(space -> space.capacity() > 0).toList();
        List<Player> lessons = players.stream().filter(Player::lesson).toList();
        List<Player> competitors = players.stream().filter(p -> !p.lesson()).toList();
        Map<Long, Integer> played = new HashMap<>(), lastPlayed = new HashMap<>();
        Map<String, Integer> partners = new HashMap<>(), opponents = new HashMap<>();
        List<Placement> output = new ArrayList<>();
        for (int round = 1; round <= rounds; round++) {
            Set<Long> assigned = new HashSet<>();
            int reserved = 0, lessonSlots = 0;
            while (reserved < active.size() && lessonSlots < lessons.size()) lessonSlots += active.get(reserved++).capacity();
            List<Player> selectedLesson = rotate(lessons, played, lastPlayed, lessonSlots);
            int lessonIndex = 0;
            for (int court = 0; court < reserved; court++) for (int slot = 0; slot < active.get(court).capacity() && lessonIndex < selectedLesson.size(); slot++) {
                Player p = selectedLesson.get(lessonIndex++);
                output.add(new Placement(round, active.get(court).label(), "레슨", "LESSON", "", p.id(), ""));
                mark(p, round, assigned, played, lastPlayed);
            }
            List<Space> playingSpaces = new ArrayList<>(); List<Integer> sizes = new ArrayList<>();
            int remaining = competitors.size(), slots = 0;
            for (int court = reserved; court < active.size() && remaining > 0; court++) {
                Space space = active.get(court); int size = Math.min(space.capacity(), remaining);
                playingSpaces.add(space); sizes.add(size); slots += size; remaining -= size;
            }
            int keeperSlots = sizes.stream().mapToInt(size -> Math.min(2, size)).sum();
            List<Player> selected = "FUTSAL".equals(sport)
                    ? futsalRoster(competitors, played, lastPlayed, slots, keeperSlots)
                    : rotate(competitors, played, lastPlayed, slots);
            Candidate chosen = choose(sport, selected, sizes, mode, round, partners, opponents);
            for (int game = 0; game < chosen.games().size(); game++) {
                TeamGame teams = chosen.games().get(game); String label = playingSpaces.get(game).label();
                appendTeam(output, teams.a(), "A", sport, round, label, assigned, played, lastPlayed);
                appendTeam(output, teams.b(), "B", sport, round, label, assigned, played, lastPlayed);
                recordPairs(teams.a(), partners); recordPairs(teams.b(), partners);
                for (Player a : teams.a()) for (Player b : teams.b()) opponents.merge(pair(a.id(), b.id()), 1, Integer::sum);
            }
            for (Player p : players) if (!assigned.contains(p.id()))
                output.add(new Placement(round, "휴식 구역", "휴식", "REST", "", p.id(), ""));
        }
        return List.copyOf(output);
    }

    public static int capacity(String sport, int requested) { return requested; }

    public static String resource(String sport, int number) {
        return number + ("FUTSAL".equals(sport) ? "번 구장" : "번 코트");
    }

    private List<Player> rotate(List<Player> people, Map<Long, Integer> played,
                                 Map<Long, Integer> lastPlayed, int limit) {
        return people.stream().sorted(Comparator
                .comparingInt((Player p) -> played.getOrDefault(p.id(), 0))
                .thenComparingInt(p -> lastPlayed.getOrDefault(p.id(), 0))
                .thenComparingLong(Player::id)).limit(limit).toList();
    }

    private List<Player> futsalRoster(List<Player> people, Map<Long, Integer> played,
                                       Map<Long, Integer> lastPlayed, int slots, int keeperSlots) {
        List<Player> roster = new ArrayList<>(rotate(people.stream().filter(Player::keeper).toList(), played, lastPlayed, keeperSlots));
        Set<Long> selected = roster.stream().map(Player::id).collect(Collectors.toSet());
        roster.addAll(rotate(people.stream().filter(p -> !selected.contains(p.id())).toList(), played, lastPlayed, slots - roster.size()));
        return roster;
    }

    private Candidate choose(String sport, List<Player> players, List<Integer> sizes, String mode,
                               int round, Map<String, Integer> partners, Map<String, Integer> opponents) {
        int courts = sizes.size();
        if (courts == 0) return new Candidate(List.of(), 0);
        int slots = sizes.stream().mapToInt(Integer::intValue).max().orElse(1);
        List<Player> ordered = players.stream().sorted(Comparator.comparingInt(Player::level).reversed()
                .thenComparingLong(Player::id)).collect(Collectors.toCollection(ArrayList::new));
        Random random = new Random(31L * round + players.stream().mapToLong(Player::id).sum());
        Candidate best = null;
        // Bound work for large generic groups as well as ordinary doubles/futsal events.
        int attempts = Math.min(120, Math.min(24 + players.size() * 2,
                Math.max(6, 12000 / Math.max(1, slots * players.size()))));
        for (int attempt = 0; attempt < attempts; attempt++) {
            List<Player> roster = new ArrayList<>(ordered);
            if ("SIMILAR".equals(mode)) {
                // Small perturbations keep courts close in level while allowing partner changes.
                for (int i = 1; i < roster.size(); i++) if (random.nextBoolean()
                        && Math.abs(roster.get(i).level() - roster.get(i - 1).level()) <= 1) {
                    Collections.swap(roster, i, i - 1);
                }
            } else if (attempt > 0) {
                Collections.shuffle(roster, random);
            }
            List<List<Player>> groups = new ArrayList<>();
            for (int i = 0; i < courts; i++) groups.add(new ArrayList<>());
            if ("BALANCED".equals(mode) && attempt == 0) {
                int next = 0;
                for (int row = 0; row < slots; row++) for (int column = 0; column < courts; column++) {
                    int group = row % 2 == 0 ? column : courts - 1 - column;
                    if (row < sizes.get(group)) groups.get(group).add(roster.get(next++));
                }
            } else {
                int next = 0;
                for (int group = 0; group < courts; group++) for (int slot = 0; slot < sizes.get(group); slot++)
                    groups.get(group).add(roster.get(next++));
            }
            // Give each active futsal court two goalkeeper candidates where the roster permits it.
            if ("FUTSAL".equals(sport)) spreadKeepers(groups);
            List<TeamGame> games = new ArrayList<>();
            double score = 0;
            double overall = players.stream().mapToInt(Player::level).average().orElse(3);
            for (List<Player> group : groups) {
                TeamGame game = bestTeams(group, sport, partners, opponents, random);
                games.add(game);
                score += teamScore(game, partners, opponents);
                double average = group.stream().mapToInt(Player::level).average().orElse(3);
                if ("SIMILAR".equals(mode)) {
                    score += group.stream().mapToDouble(p -> Math.pow(p.level() - average, 2)).sum() * 24;
                } else score += Math.pow(average - overall, 2) * group.size() * 14;
            }
            Candidate candidate = new Candidate(games, score);
            if (best == null || candidate.score() < best.score()) best = candidate;
        }
        return best;
    }

    private void spreadKeepers(List<List<Player>> groups) {
        for (List<Player> group : groups) {
            while (group.stream().filter(Player::keeper).count() < 2) {
                List<Player> donor = groups.stream().filter(g -> g.stream().filter(Player::keeper).count() > 2)
                        .findFirst().orElse(null);
                if (donor == null) break;
                Player incoming = donor.stream().filter(Player::keeper).findFirst().orElseThrow();
                Player outgoing = group.stream().filter(p -> !p.keeper()).findFirst().orElse(null);
                if (outgoing == null) break;
                donor.set(donor.indexOf(incoming), outgoing);
                group.set(group.indexOf(outgoing), incoming);
            }
        }
    }

    private TeamGame bestTeams(List<Player> group, String sport, Map<String, Integer> partners,
                                Map<String, Integer> opponents, Random random) {
        int aSize = (group.size() + 1) / 2;
        TeamGame best = null;
        double bestScore = Double.MAX_VALUE;
        // Enumerate doubles exactly; use bounded candidate search for larger teams.
        int attempts = group.size() == 4 ? 3 : Math.min(72, Math.max(3, 720 / group.size()));
        for (int attempt = 0; attempt < attempts; attempt++) {
            List<Player> roster = new ArrayList<>(group);
            if (group.size() == 4) {
                Collections.swap(roster, 1, attempt + 1);
            } else {
                Collections.shuffle(roster, random);
            }
            List<Player> a = new ArrayList<>(roster.subList(0, aSize));
            List<Player> b = new ArrayList<>(roster.subList(aSize, roster.size()));
            if ("FUTSAL".equals(sport)) balanceKeepers(a, b);
            TeamGame candidate = new TeamGame(List.copyOf(a), List.copyOf(b));
            double score = teamScore(candidate, partners, opponents);
            if (score < bestScore) { bestScore = score; best = candidate; }
        }
        return best;
    }

    private void balanceKeepers(List<Player> a, List<Player> b) {
        List<Player> missing = a.stream().noneMatch(Player::keeper) ? a : b.stream().noneMatch(Player::keeper) ? b : null;
        if (missing == null) return;
        List<Player> donor = missing == a ? b : a;
        if (donor.stream().filter(Player::keeper).count() < 2 || missing.isEmpty()) return;
        Player keeper = donor.stream().filter(Player::keeper).findFirst().orElseThrow();
        Player other = missing.getFirst();
        donor.set(donor.indexOf(keeper), other);
        missing.set(0, keeper);
    }

    private double teamScore(TeamGame game, Map<String, Integer> partners, Map<String, Integer> opponents) {
        double a = game.a().stream().mapToInt(Player::level).average().orElse(0);
        double b = game.b().stream().mapToInt(Player::level).average().orElse(0);
        double score = Math.pow(a - b, 2) * 30;
        for (List<Player> team : List.of(game.a(), game.b())) {
            for (int i = 0; i < team.size(); i++) for (int j = i + 1; j < team.size(); j++)
                score += partners.getOrDefault(pair(team.get(i).id(), team.get(j).id()), 0) * 12;
        }
        for (Player pa : game.a()) for (Player pb : game.b()) score += opponents.getOrDefault(pair(pa.id(), pb.id()), 0) * 2;
        return score;
    }

    private void appendTeam(List<Placement> output, List<Player> team, String side, String sport, int round,
                              String court, Set<Long> assigned, Map<Long, Integer> played, Map<Long, Integer> lastPlayed) {
        Player keeper = "FUTSAL".equals(sport) ? team.stream().filter(Player::keeper).findFirst()
                .orElse(team.isEmpty() ? null : team.getFirst()) : null;
        for (Player p : team) {
            String position = "";
            if ("FUTSAL".equals(sport)) {
                if (p.equals(keeper)) position = "GK";
                else {
                    position = p.primaryPosition();
                    if (position == null || position.isBlank() || "GK".equals(position)) position = "MF";
                }
            }
            output.add(new Placement(round, court, "경기", "GAME", side, p.id(), position));
            mark(p, round, assigned, played, lastPlayed);
        }
    }

    private void mark(Player p, int round, Set<Long> assigned, Map<Long, Integer> played, Map<Long, Integer> lastPlayed) {
        assigned.add(p.id()); played.merge(p.id(), 1, Integer::sum); lastPlayed.put(p.id(), round);
    }
    private void recordPairs(List<Player> team, Map<String, Integer> history) {
        for (int i = 0; i < team.size(); i++) for (int j = i + 1; j < team.size(); j++)
            history.merge(pair(team.get(i).id(), team.get(j).id()), 1, Integer::sum);
    }
    private String pair(long first, long second) { return Math.min(first, second) + ":" + Math.max(first, second); }
}
