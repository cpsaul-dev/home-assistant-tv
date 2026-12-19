package org.homeruntime.tv;

import static org.junit.Assert.*;
import org.junit.Test;

public final class DoorCheckTest {
    @Test public void onlyClearlyInsideSkipsSlideForDetailActions() {
        assertTrue(DoorCheck.insideZone(45,10,100,79,10));
        assertFalse(DoorCheck.insideZone(45,10,100,80,10));
        assertFalse(DoorCheck.insideZone(45,10,100,81,10));
        assertFalse(DoorCheck.insideZone(45,10,100,110,1));
        assertFalse(DoorCheck.insideZone(45,10,100,0,500));
    }

    @Test public void malformedZonesOrReadingsRequireSlide() {
        assertFalse(DoorCheck.insideZone(91,10,100,1,1));
        assertFalse(DoorCheck.insideZone(45,-181,100,1,1));
        assertFalse(DoorCheck.insideZone(45,10,Double.POSITIVE_INFINITY,1,1));
        assertFalse(DoorCheck.insideZone(45,10,100,1,0));
        assertFalse(DoorCheck.insideZone(45,10,100,Double.NaN,1));
    }

    @Test public void rejectsFutureAndOldFixes() {
        assertFalse(DoorCheck.recent(-1));
        assertTrue(DoorCheck.recent(15_000_000_000L));
        assertFalse(DoorCheck.recent(15_000_000_001L));
    }

    @Test public void tapsAndIncompleteDragsCannotRequestBiometrics() {
        for(int tap=0;tap<2;tap++) assertFalse(DoorSlide.completed(true,0,false,0,100,20,64));
        assertFalse(DoorSlide.completed(true,0,false,100,100,20,64));
        assertTrue(DoorSlide.completed(true,.9f,true,94,100,20,64));
        assertTrue(DoorSlide.completed(true,1,true,82,100,70,64));
        assertFalse(DoorSlide.completed(true,.75f,false,77,100,20,64));
        assertFalse(DoorSlide.completed(true,1,true,75,100,20,64));
        assertFalse(DoorSlide.completed(false,1,true,100,100,20,64));
        assertFalse(DoorSlide.completed(true,1,true,100,100,95,64));
        assertTrue(DoorSlide.completed(true,1,true,100,100,20,64));
    }

    @Test public void thumbTracksFingerAcrossReleaseThreshold() {
        for (int x : new int[]{0,70,84,85,86,94,99,100,91,82,79}) {
            org.junit.Assert.assertEquals(x/100f,DoorSlide.position(x,100),.00001f);
        }
    }

    @Test public void tinyRetreatOnLiftIsAllowedButDeliberateReversalDisarms() {
        boolean armed=DoorSlide.ready(false,.85f);
        assertTrue(armed);
        armed=DoorSlide.ready(armed,.82f);
        assertTrue(DoorSlide.completed(true,.82f,armed,80,100,20,64));
        armed=DoorSlide.ready(armed,.79f);
        assertFalse(DoorSlide.completed(true,.82f,armed,82,100,20,64));
        assertTrue(DoorSlide.completed(true,.82f,armed,85,100,20,64));
    }
}
