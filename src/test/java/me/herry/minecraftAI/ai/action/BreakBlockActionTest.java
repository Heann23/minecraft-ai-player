package me.herry.minecraftAI.ai.action;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BreakBlockActionTest {
    @Test void bareHandProgressReachesTheThresholdOnTheSixtiethTick() {
        float speed = 1.0F / 60;
        double progress = 0;
        for (int tick = 0; tick < 59; tick++) progress += speed;

        assertFalse(BreakBlockAction.completedMining(progress));
        assertTrue(BreakBlockAction.completedMining(progress + speed));
    }

    @Test void completionRoundsTheTotalOnceWithoutAddingAProgressTolerance() {
        float speed = 0.02F;
        assertFalse(BreakBlockAction.completedMining(49 * (double) speed));
        assertTrue(BreakBlockAction.completedMining(50 * (double) speed));
    }

    @Test void multiPointAimOffsetsStayInsideBlockAndExposeDeepPitTopEdge() {
        double[][] offsets = NearbyBlocks.aimOffsets();
        assertTrue(offsets.length >= 11);
        for (double[] off : offsets) {
            for (double coord : off) {
                assertTrue(coord > 0.0 && coord < 1.0);
            }
        }
        // Standing at (0.5, 64.0, 0.5) with eye at (0.5, 65.62, 0.5) mining (1, 61, 0):
        // ray crossing y=64.0 clears standing floor (0, 63, 0) iff x(y=64.0) > 1.0.
        double eyeX = 0.5;
        double eyeY = 65.62;
        double centerX = 1.5;
        double centerY = 61.5;
        double centerT = (64.0 - eyeY) / (centerY - eyeY);
        assertTrue(eyeX + centerT * (centerX - eyeX) < 1.0);

        boolean hasExposedTopEdge = false;
        for (double[] off : offsets) {
            double aimX = 1.0 + off[0];
            double aimY = 61.0 + off[1];
            double t = (64.0 - eyeY) / (aimY - eyeY);
            if (eyeX + t * (aimX - eyeX) > 1.0) {
                hasExposedTopEdge = true;
                break;
            }
        }
        assertTrue(hasExposedTopEdge);

        // Exposed pit block (1, 61, 0) viewed from (0.5, 65.62, 0.5) has testUp=true, dxFromEye=+1.0, dzFromEye=0.0:
        // only center, top-center, and far +X top edge need raytracing (3 of 11 offsets).
        int pitTested = 0;
        for (double[] off : offsets) {
            if (NearbyBlocks.shouldTestOffset(off, true, false, false, false, false, false, 1.0, 0.0)) {
                pitTested++;
            }
        }
        assertTrue(pitTested == 3);
        assertFalse(NearbyBlocks.shouldTestOffset(new double[]{0.05, 0.95, 0.5}, true, false, false, false, false, false, 1.0, 0.0));
        assertTrue(NearbyBlocks.shouldTestOffset(new double[]{0.95, 0.95, 0.5}, true, false, false, false, false, false, 1.0, 0.0));
    }
}
