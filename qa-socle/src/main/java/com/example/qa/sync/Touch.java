package com.example.qa.sync;

import java.time.Duration;
import java.util.List;
import org.openqa.selenium.Point;
import org.openqa.selenium.Rectangle;
import org.openqa.selenium.interactions.Pause;
import org.openqa.selenium.interactions.PointerInput;
import org.openqa.selenium.interactions.Sequence;

/** Construction pure des gestes W3C en coordonnées du viewport natif. */
final class Touch {
    private static final Duration MOVE = Duration.ofMillis(450);

    private Touch() {}

    static Point center(Rectangle r) {
        return new Point(r.x + r.width / 2, r.y + r.height / 2);
    }

    static Sequence tap(Point point, Duration hold, boolean twice) {
        PointerInput finger = finger("tap");
        Sequence gesture = start(finger, point).addAction(new Pause(finger, hold))
                .addAction(finger.createPointerUp(0));
        if (twice) {
            gesture.addAction(new Pause(finger, Duration.ofMillis(90)))
                    .addAction(finger.createPointerDown(0)).addAction(new Pause(finger, hold))
                    .addAction(finger.createPointerUp(0));
        }
        return gesture;
    }

    static Sequence swipe(Rectangle r, SwipeDirection direction) {
        Point c = center(r);
        int dx = switch (direction) {
            case LEFT -> -r.width / 3;
            case RIGHT -> r.width / 3;
            default -> 0;
        };
        int dy = switch (direction) {
            case UP -> -r.height / 3;
            case DOWN -> r.height / 3;
            default -> 0;
        };
        return move("swipe", c.moveBy(-dx, -dy), c.moveBy(dx, dy), Duration.ZERO, MOVE);
    }

    static List<Sequence> scale(Rectangle r, boolean zoom) {
        Point c = center(r);
        int far = r.width / 3;
        if (far < 2) {
            throw new SyncException("Zone trop étroite pour un geste à deux doigts.");
        }
        int near = Math.max(1, far / 5);
        int from = zoom ? near : far;
        int to = zoom ? far : near;
        return List.of(move("left", c.moveBy(-from, 0), c.moveBy(-to, 0), Duration.ZERO, MOVE),
                move("right", c.moveBy(from, 0), c.moveBy(to, 0), Duration.ZERO, MOVE));
    }

    static Sequence move(String id, Point start, Point end, Duration hold, Duration duration) {
        PointerInput finger = finger(id);
        return start(finger, start).addAction(new Pause(finger, hold))
                .addAction(finger.createPointerMove(duration, PointerInput.Origin.viewport(), end.x, end.y))
                .addAction(finger.createPointerUp(0));
    }

    private static PointerInput finger(String id) {
        return new PointerInput(PointerInput.Kind.TOUCH, id);
    }

    private static Sequence start(PointerInput finger, Point point) {
        return new Sequence(finger, 0)
                .addAction(finger.createPointerMove(Duration.ZERO, PointerInput.Origin.viewport(), point.x, point.y))
                .addAction(finger.createPointerDown(0));
    }
}
