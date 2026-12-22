package dev.devce.rocketnautics.content.items;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Pure-Java bounded 3D flood-fill algorithm for checking spacecraft cabin airtightness
 * and identifying leak points where air escapes outside the hull.
 */
public final class CabinLeakChecker {

    public record Coord(int x, int y, int z) {}

    public record Result(boolean sealed, int enclosedBlocks, List<Coord> leakPoints, boolean tooLarge, boolean hitRadiusLimit) {
        public Result(boolean sealed, int enclosedBlocks, List<Coord> leakPoints) {
            this(sealed, enclosedBlocks, leakPoints, false, false);
        }

        public Result(boolean sealed, int enclosedBlocks, List<Coord> leakPoints, boolean tooLarge) {
            this(sealed, enclosedBlocks, leakPoints, tooLarge, false);
        }
    }

    private static final int[][] DIRS = {
            {1, 0, 0}, {-1, 0, 0},
            {0, 1, 0}, {0, -1, 0},
            {0, 0, 1}, {0, 0, -1}
    };

    private CabinLeakChecker() {}

    /**
     * Flood-fills air space starting from {@code start} up to {@code maxBlocks} and {@code maxRadius}.
     *
     * @param start      starting air coordinate
     * @param isBlocking returns true if a coordinate blocks air (solid hull, sealed door, forcefield)
     * @param maxBlocks  maximum enclosed air volume before declaring volume exceeded
     * @param maxRadius  maximum Chebyshev distance from start before declaring scan boundary reached
     */
    public static Result check(Coord start, Predicate<Coord> isBlocking, int maxBlocks, int maxRadius) {
        if (isBlocking.test(start)) {
            return new Result(true, 0, List.of());
        }

        Set<Coord> visited = new HashSet<>();
        Queue<Coord> queue = new ArrayDeque<>();
        List<Coord> leaks = new ArrayList<>();
        boolean hitRadius = false;

        visited.add(start);
        queue.add(start);

        while (!queue.isEmpty()) {
            Coord cur = queue.poll();
            if (Math.abs(cur.x - start.x) >= maxRadius
                    || Math.abs(cur.y - start.y) >= maxRadius
                    || Math.abs(cur.z - start.z) >= maxRadius) {
                // Only flag as a radius-limit breach if air actually continues beyond maxRadius
                boolean escapesBeyond = false;
                for (int[] d : DIRS) {
                    Coord beyond = new Coord(cur.x + d[0], cur.y + d[1], cur.z + d[2]);
                    boolean farther = Math.abs(beyond.x - start.x) > maxRadius
                            || Math.abs(beyond.y - start.y) > maxRadius
                            || Math.abs(beyond.z - start.z) > maxRadius;
                    if (farther && !isBlocking.test(beyond)) {
                        escapesBeyond = true;
                        break;
                    }
                }
                if (escapesBeyond) {
                    hitRadius = true;
                    leaks.add(cur);
                    if (leaks.size() >= 8) {
                        return new Result(false, visited.size(), leaks, false, true);
                    }
                }
                continue;
            }

            if (visited.size() > maxBlocks) {
                leaks.add(cur);
                return new Result(false, visited.size(), leaks, true, hitRadius);
            }

            for (int[] d : DIRS) {
                Coord next = new Coord(cur.x + d[0], cur.y + d[1], cur.z + d[2]);
                if (visited.contains(next)) continue;
                if (isBlocking.test(next)) continue;
                visited.add(next);
                queue.add(next);
            }
        }

        return new Result(leaks.isEmpty(), visited.size(), leaks, false, hitRadius);
    }
}
