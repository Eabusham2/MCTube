package dev.eyad.mctube.core;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SkyAnchorHorizonTest {
    @Test
    void aLevelOrDownwardViewRestsTheEntireBottomEdgeOnTheHorizon() {
        for (double width : new double[]{15, 54, 110}) {
            // Place a physical 16-by-9 rectangle at the distance that gives this horizontal angle.
            double distance = 8 / Math.tan(Math.toRadians(width / 2));
            for (double pitch : new double[]{0, 35, 90}) {
                var aim = SkyAnchor.aboveHorizon(405, pitch, width);
                assertEquals(45, aim.yaw());
                var rotation = new Quaterniond().rotationYXZ(
                        Math.PI - Math.toRadians(aim.yaw()), -Math.toRadians(aim.pitch()), 0);
                // The last x also checks the bottom edge of the optional sidebar.
                for (double x : new double[]{-8, 0, 8, 8 + 16.0 / 3}) {
                    assertEquals(0, new Vector3d(x, -4.5, -distance).rotate(rotation).y, 1e-12);
                    assertTrue(new Vector3d(x, 4.5, -distance).rotate(rotation).y > 0);
                }
            }
        }
    }

    @Test
    void followsTheCameraContinuouslyAboveTheCutoffAndKeepsFollowingYawBelowIt() {
        double cutoff = SkyAnchor.aboveHorizon(0, 90, 54).pitch();
        assertEquals(cutoff - .001, SkyAnchor.aboveHorizon(0, cutoff - .001, 54).pitch());
        assertEquals(cutoff, SkyAnchor.aboveHorizon(0, cutoff, 54).pitch());
        assertEquals(new SkyAnchor.Direction(-160, cutoff), SkyAnchor.aboveHorizon(200, cutoff + .001, 54));
        assertEquals(new SkyAnchor.Direction(80, -90), SkyAnchor.aboveHorizon(80, -90, 110));
    }

    @Test
    void aLockedDirectionCanStayFixedOrRiseAsTheScreenGetsWider() {
        var locked = SkyAnchor.aboveHorizon(-32, 50, 54);
        assertEquals(locked, SkyAnchor.aboveHorizon(locked.yaw(), locked.pitch(), 15));
        var larger = SkyAnchor.aboveHorizon(locked.yaw(), locked.pitch(), 110);
        assertTrue(larger.pitch() < locked.pitch());
        assertEquals(locked.yaw(), larger.yaw());
    }

    @Test
    void aLowerHorizonInTheAirLowersTheWholeBottomEdgeByItsDip() {
        for (double width : new double[]{15, 54, 110}) {
            double distance = 8 / Math.tan(Math.toRadians(width / 2));
            for (double dip : new double[]{4, 17.5, SkyAnchor.MAX_DIP}) {
                var aim = SkyAnchor.aboveHorizon(-60, 90, width, dip);
                assertEquals(-60, aim.yaw());
                var rotation = new Quaterniond().rotationYXZ(
                        Math.PI - Math.toRadians(aim.yaw()), -Math.toRadians(aim.pitch()), 0);
                var middle = new Vector3d(0, -4.5, -distance).rotate(rotation);
                assertEquals(-dip, elevation(middle), 1e-9);
                for (double x : new double[]{-8, 8, 8 + 16.0 / 3}) {
                    var corner = new Vector3d(x, -4.5, -distance).rotate(rotation);
                    // The edge stays level, so its far ends sit slightly higher than its middle.
                    assertEquals(middle.y, corner.y, 1e-9);
                    assertTrue(elevation(corner) > -dip);
                }
            }
        }
    }

    @Test
    void theGroundHorizonIsTheDefaultAndTheDipIsLimited() {
        assertEquals(SkyAnchor.aboveHorizon(30, 90, 54), SkyAnchor.aboveHorizon(30, 90, 54, 0));
        assertEquals(SkyAnchor.aboveHorizon(30, 90, 54), SkyAnchor.aboveHorizon(30, 90, 54, -12));
        assertEquals(SkyAnchor.aboveHorizon(30, 90, 54), SkyAnchor.aboveHorizon(30, 90, 54, Double.NaN));
        assertEquals(SkyAnchor.aboveHorizon(30, 90, 54, SkyAnchor.MAX_DIP), SkyAnchor.aboveHorizon(30, 90, 54, 85));
        double groundCutoff = SkyAnchor.aboveHorizon(0, 90, 54).pitch();
        double airCutoff = SkyAnchor.aboveHorizon(0, 90, 54, 20).pitch();
        assertEquals(groundCutoff + 20, airCutoff, 1e-12);
        // Looking a little down in the air now keeps following instead of stopping at eye level.
        assertEquals(airCutoff - .001, SkyAnchor.aboveHorizon(0, airCutoff - .001, 54, 20).pitch());
        assertEquals(new SkyAnchor.Direction(0, airCutoff), SkyAnchor.aboveHorizon(0, airCutoff + 5, 54, 20));
    }

    private static double elevation(Vector3d direction) {
        return Math.toDegrees(Math.atan2(direction.y, Math.hypot(direction.x, direction.z)));
    }
}
