package org.homeruntime.tv;

import static org.homeruntime.tv.LocatorState.Step.*;
import static org.junit.Assert.*;

import org.json.JSONObject;
import org.junit.Test;

public final class LocatorStateTest {
    private static final long HEARD = 1_000_000;
    private static final long LEFT_HOME = HEARD + 600_000;

    private static NovaLocate.Item item(boolean left, long heardAt, Boolean atHome) {
        return new NovaLocate.Item("00112233445566aa", "Llaves", left, heardAt, atHome, false);
    }

    private static LocatorState.Decision next(NovaLocate.Item item, LocatorState before, Boolean inside, long now) {
        return LocatorState.next(item, before, inside, LEFT_HOME, now);
    }

    @Test public void leftWhileOutsideIsToldAtOnceAndOnlyOnce() {
        var first = next(item(true, HEARD, true), null, false, LEFT_HOME + 165_000);
        assertEquals(TELL, first.step());
        assertTrue(first.state().leftAtHome(false, LEFT_HOME));
        assertEquals(NOTHING, next(item(true, HEARD, true), first.state().asTold(), false, LEFT_HOME + 200_000).step());
    }

    @Test public void outOfReachInAnotherRoomWaitsUntilLeavingAndTheSearch() {
        var home = next(item(true, HEARD, true), null, true, LEFT_HOME - 1);
        assertEquals(WAIT, home.step());
        var leaving = next(item(true, HEARD, true), home.state(), false, LEFT_HOME + 1_000);
        assertEquals(WAIT, leaving.step());
        assertEquals(TELL, next(item(true, HEARD, true), leaving.state(), false,
                LEFT_HOME + LocatorState.SEARCH_MS).step());
    }

    @Test public void takenAlongIsForgottenWhenHeardAgain() {
        var home = next(item(true, HEARD, true), null, true, LEFT_HOME - 1);
        var heard = next(item(false, LEFT_HOME + 60_000, false), home.state(), false, LEFT_HOME + 60_000);
        assertEquals(BACK, heard.step());
        assertNull(heard.state());
    }

    @Test public void elsewhereIsToldButNotAsLeftAtHome() {
        var away = next(item(true, HEARD, false), null, null, LEFT_HOME);
        assertEquals(TELL, away.step());
        assertFalse(away.state().leftAtHome(false, LEFT_HOME));
    }

    @Test public void unknownPlaceCountsAsHomeOnlyIfHeardBeforeLeaving() {
        assertTrue(next(item(true, HEARD, null), null, false, LEFT_HOME).state().leftAtHome(false, LEFT_HOME));
        assertFalse(next(item(true, LEFT_HOME + 1, null), null, false, LEFT_HOME + 9).state().leftAtHome(false, LEFT_HOME));
    }

    @Test public void aRestartOfNovaLocateDoesNotLoseNorRepeatIt() {
        var home = next(item(true, HEARD, true), null, true, LEFT_HOME - 1);
        var restarted = next(item(false, 0, null), home.state(), true, LEFT_HOME - 1);
        assertEquals(NOTHING, restarted.step());
        assertEquals(home.state(), restarted.state());
        assertEquals(NOTHING, next(item(false, 0, null), null, false, LEFT_HOME).step());
    }

    @Test public void stillThereTheNextTimeIsToldAgain() {
        var told = next(item(true, HEARD, true), null, false, LEFT_HOME).state().asTold().asArrived();
        assertEquals(WAIT, next(item(true, HEARD, true), told, false, LEFT_HOME + 1_000).step());
        assertEquals(TELL, next(item(true, HEARD, true), told, false, LEFT_HOME + LocatorState.SEARCH_MS).step());
    }

    @Test public void stateAndAnswerAreRead() throws Exception {
        var state = new LocatorState(HEARD, null, true, true, false);
        assertEquals(state, LocatorState.read(new JSONObject(state.json().toString())));
        var items = NovaLocate.read("[{\"key\":\"00112233445566aa\",\"name\":\" Llaves \",\"left\":true,\"heard_at\":5},"
                + "{\"key\":\"../x\",\"name\":\"no\"}]");
        assertEquals(java.util.List.of(new NovaLocate.Item("00112233445566aa", "Llaves", true, 5, null, false)), items);
    }
}
