package com.maphack.doublebogey.shared.route

import com.maphack.doublebogey.shared.geo.Geo
import com.maphack.doublebogey.shared.geo.LatLng
import com.maphack.doublebogey.shared.geo.LocalPoint
import java.util.PriorityQueue
import kotlin.math.hypot

/**
 * A way to walk from one spot to another: [points] run from the start to the end, [meters] is their length, and [onPathMeters]
 * is how much of that is along a path, not the straight stretches on and off it.
 */
data class PathRoute(val points: List<LatLng>, val meters: Double, val onPathMeters: Double)

/**
 * The cart paths and walking paths of a course, joined into a network that finds the way between two spots.
 *
 * Two paths are joined where they share a point (OSM ways that meet at a node have the same coordinates there), and where the
 * end of one path lies on another ([SNAP_METERS]), the way a T-junction is mapped, including the end of a path that meets
 * itself. Paths that merely cross are not joined: one can be a bridge.
 *
 * [route] walks from a spot to the nearest point of a path, along the paths, and off again at the point nearest the end. It
 * returns null when a path doesn't help: none is within [REACH_METERS] of either end, the paths don't connect, the way
 * round is much longer than the straight line ([isWorthTaking]), or the walk would follow a path for less than
 * [MIN_PATH_METERS].
 */
class PathNetwork(paths: List<List<LatLng>>) {
    private class Segment(val a: Int, val b: Int)

    private class Hit(val segment: Segment, val spot: LocalPoint, val legMeters: Double)

    private val origin: LatLng? = paths.firstOrNull { it.isNotEmpty() }?.first()
    private val spots = ArrayList<LocalPoint>()
    private val neighbors = ArrayList<MutableList<Pair<Int, Double>>>()
    private val segments = ArrayList<Segment>()

    /** True when the course has no paths to route along. */
    val isEmpty: Boolean get() = segments.isEmpty()

    init {
        val ends = mutableListOf<Int>()
        for (path in paths) {
            val line = path.filter { it.lat.isFinite() && it.lon.isFinite() }
            if (line.size < 2 || origin == null) continue
            var previous = -1
            var first = -1
            for (point in line) {
                val spot = Geo.toLocal(origin, point)
                val node = if (previous >= 0 && distance(spots[previous], spot) < 1e-6) previous else newNode(spot)
                if (previous >= 0 && node != previous) {
                    connect(previous, node)
                    segments += Segment(previous, node)
                }
                if (first < 0) first = node
                previous = node
            }
            if (first >= 0) ends += listOf(first, previous)
        }
        val vertexCount = spots.size
        joinSharedPoints(vertexCount)
        for (end in ends.distinct()) snapEnd(end)
    }

    /**
     * The way from [from] to [to] along the paths, or null when no path helps. The route starts at [from] and ends at
     * [to]; the stretches between them and the paths are straight lines.
     */
    fun route(from: LatLng, to: LatLng, minPathMeters: Double = MIN_PATH_METERS): PathRoute? {
        val origin = origin ?: return null
        if (segments.isEmpty()) return null
        val start = Geo.toLocal(origin, from)
        val end = Geo.toLocal(origin, to)
        val straight = distance(start, end)
        val startHits = hitsNear(start)
        val endHits = hitsNear(end)
        if (startHits.isEmpty() || endHits.isEmpty()) return null

        // Dijkstra from every path point the start can reach at once, each with the cost of getting there.
        val count = spots.size
        val cost = DoubleArray(count) { Double.MAX_VALUE }
        val previous = IntArray(count) { -1 }
        val startHitOf = arrayOfNulls<Hit>(count)
        val queue = PriorityQueue<Pair<Double, Int>>(compareBy { it.first })
        for (hit in startHits) {
            for (node in listOf(hit.segment.a, hit.segment.b)) {
                val total = hit.legMeters + distance(hit.spot, spots[node])
                if (total < cost[node]) {
                    cost[node] = total
                    startHitOf[node] = hit
                    queue.add(total to node)
                }
            }
        }
        while (queue.isNotEmpty()) {
            val (spent, node) = queue.poll()
            if (spent > cost[node]) continue
            for ((next, meters) in neighbors[node]) {
                val total = spent + meters
                if (total < cost[next]) {
                    cost[next] = total
                    previous[next] = node
                    startHitOf[next] = null
                    queue.add(total to next)
                }
            }
        }

        // The cheapest way off: from a node to the end's path point, then straight to the end.
        var bestMeters = Double.MAX_VALUE
        var bestNode = -1
        var bestEnd: Hit? = null
        for (hit in endHits) {
            for (node in listOf(hit.segment.a, hit.segment.b)) {
                if (cost[node] == Double.MAX_VALUE) continue
                val total = cost[node] + distance(spots[node], hit.spot) + hit.legMeters
                if (total < bestMeters) {
                    bestMeters = total
                    bestNode = node
                    bestEnd = hit
                }
            }
        }
        // Both ends can be on the same stretch of path, with no node between them.
        var direct: Pair<Hit, Hit>? = null
        for (s in startHits) for (e in endHits) {
            if (s.segment !== e.segment) continue
            val total = s.legMeters + distance(s.spot, e.spot) + e.legMeters
            if (total < bestMeters) {
                bestMeters = total
                direct = s to e
            }
        }
        if (!isWorthTaking(bestMeters, straight)) return null
        // The part of the walk on a path: the whole route less the straight stretches on and off it.
        val onPathMeters = if (direct != null) {
            distance(direct.first.spot, direct.second.spot)
        } else {
            (bestMeters - firstHit(previous, bestNode, startHitOf).legMeters - bestEnd!!.legMeters).coerceAtLeast(0.0)
        }
        if (onPathMeters < minPathMeters) return null

        val local = mutableListOf(start)
        if (direct != null) {
            local += direct.first.spot
            local += direct.second.spot
        } else {
            val nodes = mutableListOf<Int>()
            var node = bestNode
            while (node >= 0) {
                nodes += node
                node = previous[node]
            }
            nodes.reverse()
            local += firstHit(previous, bestNode, startHitOf).spot
            nodes.forEach { local += spots[it] }
            local += bestEnd!!.spot
        }
        local += end
        val line = local.dedupe().map { Geo.fromLocal(origin, it) }
        return PathRoute(line, Geo.polylineLengthMeters(line), onPathMeters)
    }

    /** The start's hit that the chain ending at [node] begins with. */
    private fun firstHit(previous: IntArray, node: Int, startHitOf: Array<Hit?>): Hit {
        var first = node
        while (previous[first] >= 0) first = previous[first]
        return startHitOf[first]!!
    }

    /** True when a route of [routeMeters] is short enough, next to the [straightMeters] straight line, to be worth showing. */
    private fun isWorthTaking(routeMeters: Double, straightMeters: Double): Boolean =
        routeMeters < Double.MAX_VALUE && routeMeters <= straightMeters * MAX_DETOUR_RATIO + MAX_EXTRA_METERS

    /** The nearest point of every stretch of path within [REACH_METERS] of [p]. */
    private fun hitsNear(p: LocalPoint): List<Hit> = segments.mapNotNull { segment ->
        val spot = project(p, spots[segment.a], spots[segment.b])
        distance(p, spot).takeIf { it <= REACH_METERS }?.let { Hit(segment, spot, it) }
    }

    private fun newNode(spot: LocalPoint): Int {
        spots += spot
        neighbors += mutableListOf<Pair<Int, Double>>()
        return spots.lastIndex
    }

    private fun connect(a: Int, b: Int) {
        if (a == b) return
        val meters = distance(spots[a], spots[b])
        neighbors[a] += b to meters
        neighbors[b] += a to meters
    }

    /** Joins points of different paths that are at the same place, such as a node two OSM ways share. */
    private fun joinSharedPoints(count: Int) {
        val cells = HashMap<Pair<Long, Long>, MutableList<Int>>()
        fun cell(p: LocalPoint) = Math.floorDiv(p.x.toLong(), CELL_METERS) to Math.floorDiv(p.y.toLong(), CELL_METERS)
        for (node in 0 until count) {
            val (cx, cy) = cell(spots[node])
            for (dx in -1L..1L) for (dy in -1L..1L) {
                for (other in cells[cx + dx to cy + dy].orEmpty()) {
                    if (distance(spots[node], spots[other]) <= SAME_POINT_METERS && neighbors[node].none { it.first == other }) connect(node, other)
                }
            }
            cells.getOrPut(cx to cy) { mutableListOf() } += node
        }
    }

    /** Joins the end of a path to the stretch of path it lies on, within [SNAP_METERS], when that isn't already joined. */
    private fun snapEnd(end: Int) {
        val spot = spots[end]
        var best: Segment? = null
        var bestSpot = spot
        var bestDistance = SNAP_METERS
        for (segment in segments) {
            if (segment.a == end || segment.b == end) continue
            val onSegment = project(spot, spots[segment.a], spots[segment.b])
            val d = distance(spot, onSegment)
            if (d <= bestDistance) {
                best = segment
                bestSpot = onSegment
                bestDistance = d
            }
        }
        val segment = best ?: return
        val joint = when {
            distance(bestSpot, spots[segment.a]) <= SAME_POINT_METERS -> segment.a
            distance(bestSpot, spots[segment.b]) <= SAME_POINT_METERS -> segment.b
            else -> newNode(bestSpot).also { connect(it, segment.a); connect(it, segment.b) }
        }
        connect(end, joint)
    }

    private fun distance(a: LocalPoint, b: LocalPoint) = hypot(a.x - b.x, a.y - b.y)

    /** The point of the segment from [a] to [b] nearest [p]. */
    private fun project(p: LocalPoint, a: LocalPoint, b: LocalPoint): LocalPoint {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val lengthSquared = dx * dx + dy * dy
        if (lengthSquared == 0.0) return a
        val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / lengthSquared).coerceIn(0.0, 1.0)
        return LocalPoint(a.x + t * dx, a.y + t * dy)
    }

    private fun List<LocalPoint>.dedupe(): List<LocalPoint> {
        val kept = mutableListOf<LocalPoint>()
        for (p in this) if (kept.isEmpty() || distance(kept.last(), p) >= MIN_STEP_METERS) kept += p
        // Keep the very last point, the end of the walk, even if it is close to the one before.
        if (kept.last() !== last() && distance(kept.last(), last()) > 0.0) kept += last()
        return kept
    }

    companion object {
        /** The end of a path this close to another path is joined to it. */
        const val SNAP_METERS = 3.0

        /** How far from a spot the route may enter or leave a path. Greens and tee boxes are big, so the path can run a way from their middle. */
        const val REACH_METERS = 40.0

        /** A route may be this many times the straight line, plus [MAX_EXTRA_METERS], before the straight line is the better walk. */
        const val MAX_DETOUR_RATIO = 1.6
        const val MAX_EXTRA_METERS = 30.0

        /** A route has to follow a path for at least this far. Less is a detour to touch a path, and the straight line is a better walk. */
        const val MIN_PATH_METERS = 15.0

        private const val SAME_POINT_METERS = 1.0
        private const val CELL_METERS = 2L
        private const val MIN_STEP_METERS = 0.5
    }
}
