import XCTest
@testable import MoniCA

final class MonicaCoreTests: XCTestCase {

    func testBatTimeRoundTrip() {
        let epochMs: Int64 = 1_700_000_000_000 // 2023-11-14T22:13:20Z (dUTC = 37)
        let bat = BatTime.epochMillisToBat(epochMs)
        let expectedBat = (epochMs * 1000) + 37_000_000 + BatTime.bat1970
        XCTAssertEqual(bat, expectedBat)
        XCTAssertEqual(BatTime.batToEpochMillis(bat), epochMs)
    }

    func testHexBatFormatAndParse() {
        let bat: Int64 = 5_206_716_837_000_000
        let hex = BatTime.toHexBat(bat)
        XCTAssertTrue(hex.hasPrefix("0x"))
        XCTAssertEqual(BatTime.parseBat(hex), bat)
    }

    func testParsePoll2LineNormalAndAlarm() {
        let okLine = "ca01.cryo.stage1Temp\t0x127f8c9a123456\t68.42\tK\ttrue"
        let okSample = MonicaAsciiClient.parsePoll2Line(requestedName: "ca01.cryo.stage1Temp", line: okLine)
        XCTAssertEqual(okSample.pointName, "ca01.cryo.stage1Temp")
        XCTAssertEqual(okSample.rawValue, "68.42")
        XCTAssertEqual(okSample.numericValue ?? 0, 68.42, accuracy: 1e-6)
        XCTAssertEqual(okSample.units, "K")
        XCTAssertFalse(okSample.isAlarm)

        let alarmLine = "ca01.cryo.stage1Temp\t0x127f8c9a123456\t78.90\tK\tfalse"
        let alarmSample = MonicaAsciiClient.parsePoll2Line(requestedName: "ca01.cryo.stage1Temp", line: alarmLine)
        XCTAssertTrue(alarmSample.isAlarm)
    }

    func testParseDetailsLine() {
        let line = "site.environment.weather.temp\t5.0\t\"C\"\t\"Ambient Air Temperature\""
        let meta = MonicaAsciiClient.parseDetailsLine(line)
        XCTAssertNotNil(meta)
        XCTAssertEqual(meta?.fullName, "site.environment.weather.temp")
        XCTAssertEqual(meta?.source, "site")
        XCTAssertEqual(meta?.pointName, "environment.weather.temp")
        XCTAssertEqual(meta?.periodSeconds ?? 0, 5.0, accuracy: 1e-6)
        XCTAssertEqual(meta?.units, "C")
        XCTAssertEqual(meta?.description, "Ambient Air Temperature")
    }

    func testPointTreeAccordionGroupingAndSearch() {
        let raw = [
            "site.environment.weather.temp",
            "site.environment.weather.humidity",
            "ca01.ant.az",
            "ca02.ant.az",
            "ca01.ant.el"
        ]
        let grouped = PointTreeBuilder.groupPoints(raw)
        let tree = PointTreeBuilder.buildTree(points: grouped)
        XCTAssertEqual(tree.count, 2)
        XCTAssertEqual(tree[0].segment, "ant")
        XCTAssertEqual(tree[1].segment, "environment")

        let collapsed = PointTreeBuilder.flattenVisible(roots: tree, expandedPaths: [])
        XCTAssertEqual(collapsed.count, 2)

        let expanded = PointTreeBuilder.flattenVisible(roots: tree, expandedPaths: ["environment", "environment.weather"])
        XCTAssertEqual(expanded.count, 5)

        let searchTree = PointTreeBuilder.buildTree(points: grouped, query: "temp")
        let searchRows = PointTreeBuilder.flattenVisible(roots: searchTree, expandedPaths: [], forceExpandAll: true)
        XCTAssertEqual(searchRows.count, 3)
    }
}
