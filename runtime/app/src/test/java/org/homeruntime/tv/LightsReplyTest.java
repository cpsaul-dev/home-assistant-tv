package org.homeruntime.tv;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.homeruntime.tv.LightsReply.*;

public class LightsReplyTest {
    @Test public void onlyExplicitApprovalForCurrentQuestionTurnsOffLights() {
        assertEquals(OFF, resolve("current", "current", true));
        assertEquals(KEEP, resolve("current", "current", false));
    }

    @Test public void ignoreOldOrAlreadyAnsweredQuestions() {
        assertEquals(STALE, resolve("old", "new", true));
        assertEquals(STALE, resolve("old", "new", false));
        assertEquals(STALE, resolve("old", "", true));
        assertEquals(STALE, resolve("", "", true));
    }
}
