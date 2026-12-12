package game.draft;

import game.core.Game;
import game.heroes.HeroRules;
import game.heroes.HeroType;
import game.persistence.GameSaveFile;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import model.Position;
import org.junit.Test;
import static game.core.Positions.pos;
import static game.draft.MatchDraft.Result.*;
import static model.FigureColor.*;
import static org.junit.Assert.*;

public class MatchDraftTest {
    private static MatchDraft create(AtomicLong time) { return new MatchDraft(HeroRules.defaults(),time::get); }
    private static void seconds(AtomicLong time,long seconds) { time.addAndGet(Duration.ofSeconds(seconds).toNanos()); }
    private static void act(MatchDraft d,HeroType hero) {
        var step=d.getSnapshot().expected();
        assertEquals(SUCCESS,step.kind()==MatchDraft.Kind.BAN ? d.ban(step.side(),hero) : d.pick(step.side(),hero));
    }
    private static void fill(MatchDraft d) {
        while(d.getSnapshot().phase()==MatchDraft.Phase.SELECTION) act(d,d.availableHeroes().getFirst());
    }
    @Test public void exactSequenceAndFiveRequiredHeroesPerSide() {
        var time=new AtomicLong(); var d=create(time);
        assertEquals(List.of("BB","WB","BP","WP","WB","BB","WP","BP","BP","WP","BB","WB","BP","WP","WP","BP"),
                MatchDraft.order().stream().map(s->(s.side()==WHITE?"W":"B")+(s.kind()==MatchDraft.Kind.BAN?"B":"P")).toList());
        fill(d); var s=d.getSnapshot(); assertEquals(MatchDraft.Phase.PREPARATION,s.phase());
        assertEquals(6,s.bans().size()); assertEquals(16,s.actions().size());
        for(var side:List.of(WHITE,BLACK)) for(var role:DraftRole.values())
            assertEquals(role.required(),s.rosters().get(side).stream().filter(h->DraftRole.of(s.catalog().definition(h))==role).count());
        assertTrue(s.assignments().isEmpty());
    }
    @Test public void whiteCanAnswerBlackBanBeforeFirstPick() {
        var draft = create(new AtomicLong());
        assertEquals(SUCCESS, draft.ban(BLACK, HeroType.GINSENG));
        assertEquals(SUCCESS, draft.ban(WHITE, HeroType.PHOENIX));
        assertEquals(UNAVAILABLE_HERO, draft.pick(BLACK, HeroType.PHOENIX));
        assertEquals(SUCCESS, draft.pick(BLACK, HeroType.FAUN));
        assertEquals(SUCCESS, draft.pick(WHITE, HeroType.ZEUS));
    }
    @Test public void banRoundsOpenWithAlternatingSidesWithoutChangingDoublePicks() {
        var draft = create(new AtomicLong());
        fill(draft);
        var actions = draft.getSnapshot().actions();
        assertEquals(List.of(BLACK, WHITE, WHITE, BLACK, BLACK, WHITE), actions.stream()
                .filter(action -> action.kind() == MatchDraft.Kind.BAN)
                .map(MatchDraft.Action::side).toList());
        assertEquals(List.of(BLACK, WHITE, WHITE, BLACK, BLACK, WHITE, BLACK, WHITE, WHITE, BLACK),
                actions.stream().filter(action -> action.kind() == MatchDraft.Kind.PICK)
                        .map(MatchDraft.Action::side).toList());
    }
    @Test public void cannotBanLastTwoNeededKnights() {
        var d=create(new AtomicLong()); act(d,HeroType.FAUN); act(d,HeroType.BOLOTNIK);
        act(d,HeroType.BOUNTY_CROW); act(d,HeroType.MOLEMINER);
        var before=d.getSnapshot();
        assertEquals(ROSTER_WOULD_BE_IMPOSSIBLE,d.ban(WHITE,HeroType.CLOWNGANGER));
        assertEquals(before,d.getSnapshot()); assertFalse(d.availableHeroes().contains(HeroType.PHOENIX));
    }
    @Test public void cannotPickSecondKnight() {
        var d=create(new AtomicLong()); act(d,HeroType.SHIVA); act(d,HeroType.ZEUS);
        act(d,HeroType.FAUN); act(d,HeroType.CLOWNGANGER);
        act(d,HeroType.BOUNTY_CROW); act(d,HeroType.MOLEMINER);
        assertEquals(ROSTER_WOULD_BE_IMPOSSIBLE,d.pick(WHITE,HeroType.PHOENIX));
    }
    @Test public void cannotPickThirdPawn() {
        var d=create(new AtomicLong()); act(d,HeroType.SHIVA); act(d,HeroType.ZEUS);
        act(d,HeroType.FAUN); act(d,HeroType.BOUNTY_CROW);
        act(d,HeroType.GINSENG); act(d,HeroType.BOLOTNIK);
        act(d,HeroType.MOLEMINER); act(d,HeroType.ARES); act(d,HeroType.PUDGE);
        assertEquals(ROSTER_WOULD_BE_IMPOSSIBLE,d.pick(WHITE,HeroType.CHRONOMLIN));
    }
    @Test public void lastKnightIsProtectedWhenOnlyOneSideStillNeedsIt() {
        var d=create(new AtomicLong()); act(d,HeroType.FAUN); act(d,HeroType.MOLEMINER);
        act(d,HeroType.BOUNTY_CROW); act(d,HeroType.CLOWNGANGER);
        act(d,HeroType.BOLOTNIK);
        assertEquals(ROSTER_WOULD_BE_IMPOSSIBLE,d.ban(BLACK,HeroType.PHOENIX));
    }
    @Test public void rookReserveIsProtectedToo() {
        var d=create(new AtomicLong()); act(d,HeroType.SHIVA); act(d,HeroType.ZEUS);
        act(d,HeroType.BOUNTY_CROW); act(d,HeroType.MOLEMINER);
        assertEquals(ROSTER_WOULD_BE_IMPOSSIBLE,d.ban(WHITE,HeroType.PUDGE));
    }
    @Test public void reservePersistsAndBasicTimeResetsForConsecutiveActions() {
        var time = new AtomicLong();
        var draft = create(time);
        advanceToWhiteDoublePick(draft);
        seconds(time, 30);
        assertEquals(SUCCESS, draft.pick(WHITE, draft.availableHeroes().getFirst()));
        var second = draft.getSnapshot();
        assertEquals(Duration.ofSeconds(50).toNanos(), second.reserveNanos().get(WHITE).longValue());
        assertEquals(Duration.ofSeconds(20).toNanos(), second.actionNanos());
        var next = draft.availableHeroes().getFirst();
        assertEquals(WRONG_SIDE, draft.pick(BLACK, next));
        seconds(time, 25);
        assertEquals(SUCCESS, draft.pick(WHITE, next));
        assertEquals(Duration.ofSeconds(45).toNanos(), draft.getSnapshot().reserveNanos().get(WHITE).longValue());
        assertEquals(BLACK, draft.getSnapshot().expected().side());
        assertEquals(5, draft.getSnapshot().rosters().get(WHITE).size());
    }
    @Test public void snapshotDoesNotDoubleSpendReserve() {
        var t=new AtomicLong(); var d=create(t); seconds(t,30);
        var first=d.getSnapshot(); assertEquals(first,d.getSnapshot());
        assertEquals(Duration.ofSeconds(50).toNanos(),first.reserveNanos().get(BLACK).longValue());
        assertEquals(0,d.tick().actions().size());
    }
    private static void advanceToWhiteDoublePick(MatchDraft draft) {
        for (int i = 0; i < 13; i++) act(draft, draft.availableHeroes().getFirst());
        assertEquals(WHITE, draft.getSnapshot().expected().side());
        assertEquals(MatchDraft.Kind.PICK, draft.getSnapshot().expected().kind());
    }
    @Test public void expiredCommandCannotAccidentallyMakeTheNextConsecutivePick() {
        var time = new AtomicLong();
        var draft = create(time);
        advanceToWhiteDoublePick(draft);
        var hero = draft.availableHeroes().getLast();
        seconds(time, 80);
        assertEquals(ACTION_EXPIRED, draft.pick(WHITE, hero));
        var state = draft.getSnapshot();
        assertEquals(14, state.actions().size());
        assertTrue(state.actions().getLast().automatic());
        assertEquals(14, state.step());
        assertEquals(WHITE, state.expected().side());
        assertEquals(MatchDraft.Kind.PICK, state.expected().kind());
    }
    @Test public void timeoutAtExactBoundaryAutomaticallyActsAndConsumesReserve() {
        var t=new AtomicLong(); var d=create(t); seconds(t,79); assertEquals(0,d.tick().actions().size());
        seconds(t,1); var s=d.tick(); assertEquals(1,s.actions().size()); assertTrue(s.actions().getFirst().automatic());
        assertEquals(0,s.reserveNanos().get(BLACK).longValue()); assertEquals(WHITE,s.expected().side());
        assertEquals(Duration.ofSeconds(20).toNanos(),s.actionNanos());
    }
    @Test public void delayedTickCompletesWholeDraftAndPreparationWithoutRestartingClocks() {
        var t=new AtomicLong(); var d=create(t); seconds(t,1000); var s=d.tick();
        assertEquals(MatchDraft.Phase.COMPLETE,s.phase()); assertEquals(10,s.assignments().size());
        assertEquals(16,s.actions().size()); assertTrue(s.actions().stream().allMatch(MatchDraft.Action::automatic));
        assertEquals(s,d.tick());
    }
    @Test public void preparationAllowsBothSidesForFiftyNineSecondsAndAutofillsAtSixty() {
        var time = new AtomicLong();
        var draft = create(time);
        fill(draft);
        assertEquals(Duration.ofSeconds(60).toNanos(), draft.getSnapshot().preparationNanos());
        var placed = new HashMap<Position, HeroType>();
        for (var side : List.of(WHITE, BLACK)) {
            var hero = draft.getSnapshot().rosters().get(side).getFirst();
            var before = draft.getSnapshot();
            var cells = draft.placementTargets(side, hero);
            assertFalse(cells.isEmpty());
            assertEquals(cells, draft.placementTargets(side, hero));
            assertEquals(before, draft.getSnapshot());
            assertEquals(INVALID_SQUARE, draft.place(side, hero, pos("d4")));
            assertEquals(NOT_SELECTED, draft.place(side == WHITE ? BLACK : WHITE, hero, cells.getFirst()));
            assertEquals(SUCCESS, draft.place(side, hero, cells.getLast()));
            placed.put(cells.getLast(), hero);
        }
        seconds(time, 59);
        assertEquals(MatchDraft.Phase.PREPARATION, draft.tick().phase());
        assertEquals(Duration.ofSeconds(1).toNanos(), draft.getSnapshot().preparationNanos());
        assertEquals(placed, draft.getSnapshot().assignments());
        for (var side : List.of(WHITE, BLACK)) {
            var hero = draft.getSnapshot().rosters().get(side).getFirst();
            var target = draft.placementTargets(side, hero).getFirst();
            assertEquals(SUCCESS, draft.place(side, hero, target));
            placed.values().removeIf(value -> value == hero);
            placed.put(target, hero);
        }
        assertThrows(IllegalStateException.class, draft::completedDraft);
        seconds(time, 1);
        assertEquals(MatchDraft.Phase.COMPLETE, draft.tick().phase());
        assertEquals(10, draft.getSnapshot().assignments().size());
        placed.forEach((square, hero) -> assertEquals(hero, draft.getSnapshot().assignments().get(square)));
        for (var side : List.of(WHITE, BLACK)) {
            for (var hero : draft.getSnapshot().rosters().get(side)) {
                assertTrue(draft.getSnapshot().assignments().containsValue(hero));
                assertEquals(WRONG_PHASE, draft.clearPlacement(side, hero));
            }
        }
        assertTrue(draft.completedDraft().isComplete());
    }
    @Test public void positionsAreAssignedOnlyAfterSelectionAndCanBeChanged() {
        var d=create(new AtomicLong()); assertTrue(d.placementTargets(WHITE,HeroType.PUDGE).isEmpty()); fill(d);
        var hero=d.getSnapshot().rosters().get(WHITE).getFirst(); var cells=d.placementTargets(WHITE,hero);
        assertEquals(SUCCESS,d.place(WHITE,hero,cells.getFirst()));
        assertEquals(SUCCESS,d.clearPlacement(WHITE,hero)); assertTrue(d.getSnapshot().assignments().isEmpty());
        assertEquals(SUCCESS,d.place(WHITE,hero,cells.getLast()));
    }
    @Test public void completedDraftStartsGameAndRoundTripsExistingSaveFormat() throws Exception {
        var t=new AtomicLong(); var d=create(t); fill(d); seconds(t,60); d.tick();
        var draft=d.completedDraft(); assertTrue(draft.isComplete());
        var game=Game.mobaFromDraft(d,600,()->0L);
        var copy=Game.fromSnapshot(GameSaveFile.decode(GameSaveFile.encode(game.getSnapshot())),()->0L);
        assertEquals(draft,copy.getDraft()); assertEquals(d.getSnapshot().assignments(),copy.getDraft().assignments());
    }
    @Test public void invalidCommandsDoNotChangeSelectionAndSnapshotsAreImmutable() {
        var d=create(new AtomicLong()); var before=d.getSnapshot();
        assertEquals(WRONG_SIDE,d.ban(WHITE,HeroType.PUDGE)); assertEquals(WRONG_PHASE,d.pick(BLACK,HeroType.PUDGE));
        assertEquals(UNAVAILABLE_HERO,d.ban(BLACK,HeroType.BABA_YAGA)); assertEquals(before,d.getSnapshot());
        assertThrows(UnsupportedOperationException.class,()->before.rosters().get(WHITE).add(HeroType.PUDGE));
    }
}
