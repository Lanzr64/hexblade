package com.lanzr.hexblade.client;

import com.lanzr.hexblade.intent.IntentClock;
import com.lanzr.hexblade.network.IntentPackets.Gesture;
import com.lanzr.hexblade.network.IntentPackets.Motion;
import com.lanzr.hexblade.network.IntentPackets.Snapshot;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class IntentGestureTest {
    private static final UUID PLAYER = new UUID(0, 1);

    private static IntentClient.View active() {
        var view = new IntentClient.View();
        view.state = new Snapshot(PLAYER, 90, 1, 0, true, new IntentClock(0, 90, 200), null);
        view.appeared = view.state.clock().start();
        view.vanished = 200;
        return view;
    }

    @Test void releaseBurstUsesOriginalTimestampAndStopsOnClose() {
        var view = active();
        assertEquals(-1f, view.burstAge(89, .9f));
        assertEquals(0f, view.burstAge(90, 0));
        view.schedule(cast(1, 90, Motion.SEAL), 90);
        assertEquals(Motion.SEAL, view.motionAt(96, .5f));
        assertEquals(6.5f, view.burstAge(96, .5f));
        assertEquals(14.75f, view.burstAge(104, .75f));
        assertEquals(-1f, view.burstAge(90 + IntentBurst.DURATION, 0));
        view.vanished = 97;
        assertEquals(-1f, view.burstAge(97, 0));
    }

    private static Gesture cast(long sequence, long time, Motion motion) {
        return new Gesture(PLAYER, 1, sequence, time, motion, (int) sequence);
    }

    @Test void closingMidSwingFreezesTheLastVisibleGestureJustOnce() {
        var view = active();
        view.schedule(cast(1, 100, Motion.SWEEP), 100);
        view.schedule(cast(2, 103, Motion.DRAW), 103);
        var closed = new Snapshot(PLAYER, 107, 1, 1, true, IntentClock.EMPTY, null);
        view = IntentClient.updated(view, closed);
        assertTrue(view.beginDeparture(107));
        assertEquals(Motion.SWEEP, view.motionAt(106, .999f));
        assertNull(view.motionAt(107, 0));
        assertFalse(IntentClient.updated(view, closed).beginDeparture(108));
    }

    @Test void expiryDoesNotNeedAPacketOrReplayAfterTheEffectEnds() {
        var view = active();
        assertFalse(view.beginDeparture(199));
        assertTrue(view.beginDeparture(200));
        assertFalse(view.beginDeparture(201));
        assertFalse(active().beginDeparture(200 + DoubleTransition.LEAVE));
        assertFalse(new IntentClient.View().beginDeparture(20));
        var reopened = IntentClient.updated(view, new Snapshot(PLAYER, 220, 2, 0, true,
                new IntentClock(0, 220, 320), null));
        assertTrue(reopened.beginDeparture(320));
    }

    @Test void serverImpactFollowsTheDelayedStrokeOrSeal() {
        for (Motion motion : Motion.values()) {
            var gesture = cast(1, 100, motion);
            long start = IntentClient.startTick(gesture);
            long impact = motion.impactTick(gesture.time());
            assertEquals(switch (motion) {
                case SWEEP, SHEATHE -> 108L;
                case DRAW, SEAL -> 110L;
            }, impact);
            assertTrue(impact > start && impact < start + motion.duration);
        }
    }

    @Test void allMotionsStartFourTicksAfterCastAndKeepTheirDuration() {
        for (Motion motion : Motion.values()) {
            var view = active();
            view.schedule(cast(1, 100, motion), 102);
            assertNull(view.motionAt(103, .99f));
            assertNull(view.gesture);
            assertEquals(0, view.tint);
            assertEquals(motion, view.motionAt(104, 0));
            assertEquals(1, view.tint);
            assertEquals(motion, view.motionAt(103 + motion.duration, .99f));
            assertNull(view.motionAt(104 + motion.duration, 0));
        }
    }

    @Test void rapidCastsPreserveSpacingWithoutRestartingOnCameraChange() {
        var view = active();
        view.schedule(cast(1, 100, Motion.DRAW), 100);
        view.schedule(cast(2, 102, Motion.SHEATHE), 102);
        view.schedule(cast(2, 103, Motion.SEAL), 103);
        assertEquals(Motion.DRAW, view.motionAt(104, 0));
        assertEquals(Motion.DRAW, view.motionAt(105, .99f));
        var expected = IntentAvatar.atGestureStart(view, 106);
        assertEquals(Motion.SHEATHE, view.motionAt(106, .2f));
        assertEquals(expected, view.startPose);
        assertEquals(Motion.SHEATHE, view.motionAt(107, .5f));
        assertEquals(106, IntentClient.startTick(view.gesture));
        assertEquals(2, view.tint);
    }

    @Test void latePacketUsesRemainingAnimationTimeAndExpiredPacketsAreIgnored() {
        var view = active();
        view.schedule(cast(1, 100, Motion.SWEEP), 109);
        assertEquals(Motion.SWEEP, view.motionAt(109, 0));
        assertNull(view.motionAt(111, 0));
        view.schedule(cast(2, 103, Motion.SEAL), 116);
        assertNull(view.motionAt(116, 0));
        assertEquals(1, view.gesture.sequence());
    }

    @Test void closingOrReplacingReleaseCancelsDelayedActions() {
        var view = active();
        view.schedule(cast(1, 100, Motion.SEAL), 100);
        view.vanished = 103;
        assertNull(view.motionAt(104, 0));
        assertNull(view.gesture);
        var next = active();
        next.schedule(new Gesture(PLAYER, 0, 2, 100, Motion.DRAW, 0), 101);
        next.schedule(cast(3, 196, Motion.SWEEP), 196);
        assertNull(next.motionAt(199, 0));
        assertNull(next.motionAt(200, 0));
        assertNull(next.gesture);
    }
}
