package kr.clubmate;

import kr.clubmate.domain.*;

import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class MatchPlannerTests {
    private final MatchPlanner planner = new MatchPlanner();

    @Test
    void eachRoundHasEveryPlayerExactlyOnceAndRestIsFair() {
        List<MatchPlanner.Player> people = players(18, false);
        List<MatchPlanner.Placement> result = planner.plan("BASKETBALL", 3, 4, people, 9, "BALANCED");
        assertEquals(18 * 9, result.size());
        Map<Long, Long> games = result.stream().filter(p -> "GAME".equals(p.category()))
                .collect(Collectors.groupingBy(MatchPlanner.Placement::userId, Collectors.counting()));
        assertEquals(1, games.values().stream().distinct().count(), "18 players divide 108 game slots fairly");
        for (int round = 1; round <= 9; round++) {
            int r = round;
            List<MatchPlanner.Placement> current = result.stream().filter(p -> p.roundNo() == r).toList();
            assertEquals(18, current.stream().map(MatchPlanner.Placement::userId).distinct().count());
            assertEquals(6, current.stream().filter(p -> "REST".equals(p.category())).count());
            Map<String, Long> courts = current.stream().filter(p -> "GAME".equals(p.category()))
                    .collect(Collectors.groupingBy(MatchPlanner.Placement::resourceLabel, Collectors.counting()));
            assertTrue(courts.values().stream().allMatch(c -> c == 4));
        }
    }

    @Test
    void basketballCustomSmallTeamsChangePartnersOverThreeRounds() {
        List<MatchPlanner.Player> people = IntStream.rangeClosed(1, 4).mapToObj(i -> person(i, "C", null, false)).toList();
        List<MatchPlanner.Placement> result = planner.plan("BASKETBALL", 1, 4, people, 3, "BALANCED");
        Set<String> pairs = new HashSet<>();
        for (int round = 1; round <= 3; round++) for (String side : List.of("A", "B")) {
            int r = round;
            List<Long> team = result.stream().filter(p -> p.roundNo() == r && side.equals(p.side()))
                    .map(MatchPlanner.Placement::userId).sorted().toList();
            assertEquals(2, team.size());
            assertTrue(pairs.add(team.getFirst() + ":" + team.getLast()), "partner must change where alternatives exist");
        }
        assertEquals(6, pairs.size());
    }

    @Test
    void lessonsHaveDedicatedCourtsAndRotateWhenLessonGroupExceedsAvailableSlots() {
        List<MatchPlanner.Player> people = players(10, true);
        List<MatchPlanner.Placement> result = planner.plan("BASKETBALL", 1, 4, people, 5, "BALANCED");
        assertEquals(50, result.size());
        assertFalse(result.stream().anyMatch(p -> "GAME".equals(p.category())));
        Map<Long, Long> lessons = result.stream().filter(p -> "LESSON".equals(p.category()))
                .collect(Collectors.groupingBy(MatchPlanner.Placement::userId, Collectors.counting()));
        assertEquals(Set.of(2L), new HashSet<>(lessons.values()));
    }

    @Test
    void lessonsAndGamesCannotShareACourt() {
        List<MatchPlanner.Player> people = new ArrayList<>(players(8, false));
        people.add(person(9, "C", null, true));
        people.add(person(10, "C", null, true));
        List<MatchPlanner.Placement> result = planner.plan("BASKETBALL", 3, 4, people, 2, "BALANCED");
        for (int round = 1; round <= 2; round++) {
            int r = round;
            Map<String, List<MatchPlanner.Placement>> courts = result.stream().filter(p -> p.roundNo() == r)
                    .collect(Collectors.groupingBy(MatchPlanner.Placement::resourceLabel));
            courts.values().forEach(list -> assertEquals(1, list.stream().map(MatchPlanner.Placement::category).distinct().count()));
        }
    }

    @Test
    void similarModeGroupsCloseGradesAndBalancedModeEqualizesTeams() {
        List<MatchPlanner.Player> people = new ArrayList<>();
        for (int i = 1; i <= 4; i++) people.add(person(i, "A", null, false));
        for (int i = 5; i <= 8; i++) people.add(person(i, "E", null, false));
        List<MatchPlanner.Placement> similar = planner.plan("BADMINTON", 2, 4, people, 1, "SIMILAR");
        Map<String, List<MatchPlanner.Placement>> courts = similar.stream().collect(Collectors.groupingBy(MatchPlanner.Placement::resourceLabel));
        for (List<MatchPlanner.Placement> court : courts.values()) {
            assertTrue(court.stream().allMatch(p -> p.userId() <= 4) || court.stream().allMatch(p -> p.userId() > 4));
        }
        List<MatchPlanner.Placement> balanced = planner.plan("BADMINTON", 2, 4, people, 1, "BALANCED");
        Map<String, List<MatchPlanner.Placement>> teams = balanced.stream()
                .collect(Collectors.groupingBy(p -> p.resourceLabel() + ":" + p.side()));
        for (List<MatchPlanner.Placement> team : teams.values()) assertEquals(1, team.stream().filter(p -> p.userId() <= 4).count());
    }

    @Test
    void futsalPrioritizesRegisteredKeepersAndFillsFiveSlotsOnEachSide() {
        List<MatchPlanner.Player> people = new ArrayList<>(players(8, false));
        people.add(person(9, "B", "GK", false));
        people.add(person(10, "D", "GK", false));
        List<MatchPlanner.Placement> result = planner.plan("FUTSAL", 1, 10, people, 1, "BALANCED");
        for (int round = 1; round <= 1; round++) for (String side : List.of("A", "B")) {
            int r = round;
            List<MatchPlanner.Placement> team = result.stream().filter(p -> p.roundNo() == r && side.equals(p.side())).toList();
            assertEquals(5, team.size());
            List<MatchPlanner.Placement> keepers = team.stream().filter(p -> "GK".equals(p.position())).toList();
            assertEquals(1, keepers.size());
            assertTrue(keepers.getFirst().userId() >= 9);
        }
    }

    @Test
    void sameInputIsDeterministicAndPartialGamesUseAvailableSpaces() {
        List<MatchPlanner.Player> people = players(7, false);
        List<MatchPlanner.Placement> result = planner.plan("BADMINTON", 2, 4, people, 1, "BALANCED");
        assertEquals(result, planner.plan("BADMINTON", 2, 4, people, 1, "BALANCED"));
        assertEquals(0, result.stream().filter(p -> "REST".equals(p.category())).count());
        assertThrows(IllegalArgumentException.class, () -> planner.plan("BADMINTON", 2, 4, people, 13, "BALANCED"));
    }

    @Test
    void goalkeeperPreferenceIsConsideredBeforeTheFutsalRestRoster() {
        List<MatchPlanner.Player> people = new ArrayList<>(players(12, false));
        people.add(person(13, "C", "GK", false));
        people.add(person(14, "C", "GK", false));
        List<MatchPlanner.Placement> result = planner.plan("FUTSAL", 1, 10, people, 1, "BALANCED");
        assertEquals(2, result.stream().filter(p -> "GK".equals(p.position()) && p.userId() >= 13).count());
        assertEquals(4, result.stream().filter(p -> "REST".equals(p.category())).count());
    }

    @Test
    void unsupportedGradesCannotInfluenceFutsalOrOtherSportsAllocations() {
        List<MatchPlanner.Player> legacy = players(20, false);
        List<MatchPlanner.Player> neutral = legacy.stream().map(p -> new MatchPlanner.Player(
                p.id(), p.name(), "C", p.primaryPosition(), p.secondaryPosition(), p.lesson())).toList();
        for (String sport : List.of("FUTSAL", "RUNNING", "BASKETBALL", "VOLLEYBALL", "OTHER")) {
            assertEquals(planner.plan(sport, 2, 10, neutral, "BASKETBALL".equals(sport) ? 3 : 1, "BALANCED"),
                    planner.plan(sport, 2, 10, legacy, "BASKETBALL".equals(sport) ? 3 : 1, "BALANCED"), sport + " must ignore old grade values");
        }
    }

    @Test
    void perSpaceCapacitiesSupportDisabledAndOddSizedCourtsWithPartialGames() {
        List<MatchPlanner.Space> spaces = List.of(new MatchPlanner.Space("중앙 구장", 15),
                new MatchPlanner.Space("미사용 구장", 0), new MatchPlanner.Space("연습 구장", 3));
        List<MatchPlanner.Placement> result = planner.plan("FUTSAL", spaces, players(17, false), 1, "BALANCED");
        assertEquals(17, result.size());
        assertTrue(result.stream().allMatch(p -> p.category().equals("GAME")));
        assertEquals(15, result.stream().filter(p -> p.resourceLabel().equals("중앙 구장")).count());
        assertEquals(8, result.stream().filter(p -> p.resourceLabel().equals("중앙 구장") && p.side().equals("A")).count());
        assertEquals(7, result.stream().filter(p -> p.resourceLabel().equals("중앙 구장") && p.side().equals("B")).count());
        assertEquals(2, result.stream().filter(p -> p.resourceLabel().equals("연습 구장")).count());
        assertFalse(result.stream().anyMatch(p -> p.resourceLabel().equals("미사용 구장")));
    }

    @Test
    void zeroCapacityAndSinglePersonSpacesNeverCreateEmptyTeamErrorsOrLosePeople() {
        List<MatchPlanner.Player> people = players(3, false);
        List<MatchPlanner.Placement> disabled = planner.plan("BADMINTON", 2, 0, people, 1, "BALANCED");
        assertEquals(3, disabled.size()); assertTrue(disabled.stream().allMatch(p -> p.category().equals("REST")));
        List<MatchPlanner.Placement> one = planner.plan("FUTSAL", List.of(new MatchPlanner.Space("개인 연습", 1)), people, 1, "BALANCED");
        assertEquals(1, one.stream().filter(p -> p.category().equals("GAME") && p.side().equals("A")).count());
        assertEquals(2, one.stream().filter(p -> p.category().equals("REST")).count());
        List<MatchPlanner.Placement> partial = planner.plan("FUTSAL", 1, 1000, people, 1, "BALANCED");
        assertEquals(3, partial.stream().filter(p -> p.category().equals("GAME")).count());
    }

    @Test
    void onlyBasketballMayGenerateMultipleRoundsAndConfiguredCapacityIsNeverOverriddenBySport() {
        for (String sport : List.of("BADMINTON", "TENNIS", "FUTSAL", "RUNNING", "OTHER")) {
            assertThrows(IllegalArgumentException.class, () -> planner.plan(sport, 1, 4, players(4, false), 2, "BALANCED"));
        }
        assertEquals(17, MatchPlanner.capacity("FUTSAL", 17));
        assertEquals(0, MatchPlanner.capacity("BADMINTON", 0));
        assertEquals(8, planner.plan("BASKETBALL", 1, 4, players(4, false), 2, "BALANCED").size());
    }

    private List<MatchPlanner.Player> players(int count, boolean lesson) {
        return IntStream.rangeClosed(1, count).mapToObj(i -> person(i, "ABCDE".substring((i - 1) % 5, (i - 1) % 5 + 1), null, lesson)).toList();
    }
    private MatchPlanner.Player person(int id, String grade, String position, boolean lesson) {
        return new MatchPlanner.Player(id, "회원" + id, grade, position, null, lesson);
    }
}
