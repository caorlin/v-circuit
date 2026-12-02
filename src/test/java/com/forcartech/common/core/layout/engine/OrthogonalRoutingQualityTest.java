package com.forcartech.common.core.layout.engine;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OrthogonalRoutingQualityTest {
    @Test
    void routesAroundAnObstacleEvenWhenBothPinsAreOnTheSameVerticalLine() {
        var source = new OrthogonalRouter.Point(100, 100);
        var target = new OrthogonalRouter.Point(100, 400);
        var request = new OrthogonalRouter.Request("W1", source, "bottom", target, "top",
                List.of(new double[]{50, 180, 150, 260}));
        var vertices = OrthogonalRouter.routeAll(List.of(request)).get("W1");
        assertFalse(vertices.isEmpty());
        var points = points(source, vertices, target);
        for (int i = 1; i < points.size(); i++) {
            var a = points.get(i - 1);
            var b = points.get(i);
            assertTrue(a.x() == b.x() || a.y() == b.y());
            if (a.x() == b.x() && a.x() > 50 && a.x() < 150) {
                assertFalse(Math.min(a.y(), b.y()) < 260 && Math.max(a.y(), b.y()) > 180);
            }
        }
        assertTrue(vertices.getFirst().y() > source.y());
        assertTrue(vertices.getLast().y() < target.y());
    }

    @Test
    void keepsUnobstructedOpposingPinsStraight() {
        var request = new OrthogonalRouter.Request("W1", new OrthogonalRouter.Point(100, 100), "bottom",
                new OrthogonalRouter.Point(100, 400), "top");
        assertTrue(OrthogonalRouter.routeAll(List.of(request)).get("W1").isEmpty());
    }

    @Test
    void leavesBothSameSidePinsPerpendicularlyAndProducesTheSameRouteOnRepeat() {
        var request = new OrthogonalRouter.Request("W1", new OrthogonalRouter.Point(100, 100), "bottom",
                new OrthogonalRouter.Point(300, 100), "bottom");
        var first = OrthogonalRouter.routeAll(List.of(request));
        var vertices = first.get("W1");
        assertTrue(vertices.size() >= 2);
        assertEquals(100, vertices.getFirst().x());
        assertTrue(vertices.getFirst().y() > 100);
        assertEquals(300, vertices.getLast().x());
        assertTrue(vertices.getLast().y() > 100);
        assertEquals(first, OrthogonalRouter.routeAll(List.of(request)));
    }

    private static List<OrthogonalRouter.Point> points(OrthogonalRouter.Point source,
                                                      List<OrthogonalRouter.Point> vertices, OrthogonalRouter.Point target) {
        var points = new ArrayList<OrthogonalRouter.Point>();
        points.add(source);
        points.addAll(vertices);
        points.add(target);
        return points;
    }
}
