package au.csiro.atnf.monica.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PointTreeTest {

    @Test
    fun buildsPeriodDelimitedAccordionHierarchyAndFlattensOnExpand() {
        val raw = listOf(
            "site.environment.weather.temp",
            "site.environment.weather.humidity",
            "ca01.ant.az",
            "ca02.ant.az",
            "ca01.ant.el"
        )
        val grouped = PointTreeBuilder.groupPoints(raw)
        val tree = PointTreeBuilder.buildTree(grouped)

        // Two top-level branches: ant, environment
        assertEquals(2, tree.size)
        assertEquals("ant", tree[0].segment)
        assertEquals(2, tree[0].totalPointCount)
        assertEquals("environment", tree[1].segment)
        assertEquals(2, tree[1].totalPointCount)

        // Initially collapsed: only 2 top-level branch rows visible
        val collapsed = PointTreeBuilder.flattenVisible(tree, emptySet())
        assertEquals(2, collapsed.size)
        assertTrue(collapsed.all { it is VisibleTreeRow.BranchRow })

        // Expand "environment" -> shows "weather" sub-branch
        val envExpanded = PointTreeBuilder.flattenVisible(tree, setOf("environment"))
        assertEquals(3, envExpanded.size)
        assertEquals("weather", (envExpanded[2] as VisibleTreeRow.BranchRow).segment)
        assertEquals(1, envExpanded[2].depth)

        // Expand "environment" and "environment.weather" -> shows humidity and temp leaves
        val weatherExpanded = PointTreeBuilder.flattenVisible(tree, setOf("environment", "environment.weather"))
        assertEquals(5, weatherExpanded.size)
        val leaf1 = weatherExpanded[3] as VisibleTreeRow.LeafRow
        val leaf2 = weatherExpanded[4] as VisibleTreeRow.LeafRow
        assertEquals("humidity", leaf1.segment)
        assertEquals("environment.weather.humidity", leaf1.point.pointName)
        assertEquals(listOf("site"), leaf1.point.sources)
        assertEquals("temp", leaf2.segment)
        assertEquals(2, leaf2.depth)
    }

    @Test
    fun searchQueryFiltersAndAutoExpandsMatches() {
        val raw = listOf(
            "ca01.misc.dryair.VapourPressure",
            "ca02.misc.dryair.VapourPressure",
            "site.environment.weather.temp"
        )
        val grouped = PointTreeBuilder.groupPoints(raw)
        val filteredTree = PointTreeBuilder.buildTree(grouped, query = "vapour")
        val rows = PointTreeBuilder.flattenVisible(filteredTree, emptySet(), forceExpandAll = true)

        // misc -> dryair -> VapourPressure
        assertEquals(3, rows.size)
        assertEquals("misc", (rows[0] as VisibleTreeRow.BranchRow).segment)
        assertEquals("dryair", (rows[1] as VisibleTreeRow.BranchRow).segment)
        val leaf = rows[2] as VisibleTreeRow.LeafRow
        assertEquals("VapourPressure", leaf.segment)
        assertEquals(listOf("ca01", "ca02"), leaf.point.sources)
    }
}
