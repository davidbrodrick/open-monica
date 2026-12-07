package au.csiro.atnf.monica.ui.screens

/**
 * A unique monitor point name (without its source prefix) together with all sources that publish it.
 */
data class GroupedPoint(
    val pointName: String,
    val sources: List<String>
)

/**
 * Hierarchical tree node constructed by splitting monitor point names on `.`.
 */
data class PointTreeNode(
    val segment: String,
    val path: String,
    val leafPoint: GroupedPoint? = null,
    val children: List<PointTreeNode> = emptyList(),
    val totalPointCount: Int = 0
) {
    val isBranch: Boolean get() = children.isNotEmpty()
}

/**
 * Flattened row for rendering the expandable accordion tree efficiently inside a LazyColumn.
 */
sealed class VisibleTreeRow(val key: String, val depth: Int) {
    class BranchRow(
        val path: String,
        val segment: String,
        val pointCount: Int,
        val isExpanded: Boolean,
        depth: Int
    ) : VisibleTreeRow(key = "branch:$path", depth = depth)

    class LeafRow(
        val segment: String,
        val point: GroupedPoint,
        depth: Int
    ) : VisibleTreeRow(key = "leaf:${point.pointName}", depth = depth)
}

object PointTreeBuilder {

    private class MutableNode(val segment: String, val path: String) {
        var leafPoint: GroupedPoint? = null
        val children = LinkedHashMap<String, MutableNode>()

        fun toImmutable(): PointTreeNode {
            val childNodes = children.values
                .map { it.toImmutable() }
                .sortedWith(compareByDescending<PointTreeNode> { it.isBranch }.thenBy { it.segment.lowercase() })
            val count = (if (leafPoint != null) 1 else 0) + childNodes.sumOf { it.totalPointCount }
            return PointTreeNode(
                segment = segment,
                path = path,
                leafPoint = leafPoint,
                children = childNodes,
                totalPointCount = count
            )
        }
    }

    /**
     * Group raw `<source>.<pointName>` strings into unique [GroupedPoint] entries.
     */
    fun groupPoints(allPointNames: List<String>): List<GroupedPoint> {
        val byPoint = LinkedHashMap<String, MutableList<String>>()
        for (fullName in allPointNames) {
            val dot = fullName.indexOf('.')
            val source = if (dot > 0) fullName.substring(0, dot) else ""
            val pointName = if (dot > 0) fullName.substring(dot + 1) else fullName
            val list = byPoint.getOrPut(pointName) { mutableListOf() }
            if (source.isNotEmpty() && source !in list) {
                list.add(source)
            }
        }
        return byPoint.entries
            .map { (pt, srcs) -> GroupedPoint(pointName = pt, sources = srcs.sorted()) }
            .sortedBy { it.pointName.lowercase() }
    }

    /**
     * Build a period-delimited accordion tree from [points], optionally filtered by [query].
     */
    fun buildTree(points: List<GroupedPoint>, query: String = ""): List<PointTreeNode> {
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) {
            points
        } else {
            points.filter { group ->
                group.pointName.lowercase().contains(q) ||
                    group.sources.any { it.lowercase().contains(q) }
            }
        }

        val roots = LinkedHashMap<String, MutableNode>()
        for (group in filtered) {
            val segments = group.pointName.split('.').filter { it.isNotEmpty() }
            if (segments.isEmpty()) continue

            var currentMap = roots
            var currentPath = ""
            var currentNode: MutableNode? = null

            for (seg in segments) {
                currentPath = if (currentPath.isEmpty()) seg else "$currentPath.$seg"
                val node = currentMap.getOrPut(seg) { MutableNode(segment = seg, path = currentPath) }
                currentNode = node
                currentMap = node.children
            }
            currentNode?.leafPoint = group
        }

        return roots.values
            .map { it.toImmutable() }
            .sortedWith(compareByDescending<PointTreeNode> { it.isBranch }.thenBy { it.segment.lowercase() })
    }

    /**
     * Flatten the tree into the currently visible rows based on [expandedPaths].
     * When [forceExpandAll] is true (e.g. while searching), all branches are expanded.
     */
    fun flattenVisible(
        roots: List<PointTreeNode>,
        expandedPaths: Set<String>,
        forceExpandAll: Boolean = false
    ): List<VisibleTreeRow> {
        val result = ArrayList<VisibleTreeRow>()

        fun visit(nodes: List<PointTreeNode>, depth: Int) {
            for (node in nodes) {
                if (node.isBranch) {
                    val expanded = forceExpandAll || node.path in expandedPaths
                    result.add(
                        VisibleTreeRow.BranchRow(
                            path = node.path,
                            segment = node.segment,
                            pointCount = node.totalPointCount,
                            isExpanded = expanded,
                            depth = depth
                        )
                    )
                    if (expanded) {
                        node.leafPoint?.let { leaf ->
                            result.add(
                                VisibleTreeRow.LeafRow(
                                    segment = node.segment,
                                    point = leaf,
                                    depth = depth + 1
                                )
                            )
                        }
                        visit(node.children, depth + 1)
                    }
                } else if (node.leafPoint != null) {
                    result.add(
                        VisibleTreeRow.LeafRow(
                            segment = node.segment,
                            point = node.leafPoint,
                            depth = depth
                        )
                    )
                }
            }
        }

        visit(roots, 0)
        return result
    }
}
