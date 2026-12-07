import Foundation

struct GroupedPoint: Identifiable, Equatable {
    var id: String { pointName }
    let pointName: String
    let sources: [String]
}

struct PointTreeNode: Equatable {
    let segment: String
    let path: String
    let leafPoint: GroupedPoint?
    let children: [PointTreeNode]
    let totalPointCount: Int

    var isBranch: Bool { !children.isEmpty }
}

enum VisibleTreeRow: Identifiable {
    case branch(path: String, segment: String, pointCount: Int, isExpanded: Bool, depth: Int)
    case leaf(segment: String, point: GroupedPoint, depth: Int)

    var id: String {
        switch self {
        case .branch(let path, _, _, _, _): return "branch:\(path)"
        case .leaf(_, let point, _): return "leaf:\(point.pointName)"
        }
    }
}

enum PointTreeBuilder {
    private final class MutableNode {
        let segment: String
        let path: String
        var leafPoint: GroupedPoint?
        var children: [String: MutableNode] = [:]

        init(segment: String, path: String) {
            self.segment = segment
            self.path = path
        }

        func toImmutable() -> PointTreeNode {
            let childNodes = children.values
                .map { $0.toImmutable() }
                .sorted { a, b in
                    if a.isBranch != b.isBranch { return a.isBranch && !b.isBranch }
                    return a.segment.localizedCaseInsensitiveCompare(b.segment) == .orderedAscending
                }
            let count = (leafPoint != nil ? 1 : 0) + childNodes.reduce(0) { $0 + $1.totalPointCount }
            return PointTreeNode(
                segment: segment,
                path: path,
                leafPoint: leafPoint,
                children: childNodes,
                totalPointCount: count
            )
        }
    }

    static func groupPoints(_ allPointNames: [String]) -> [GroupedPoint] {
        var byPoint: [String: Set<String>] = [:]
        for fullName in allPointNames {
            if let dot = fullName.firstIndex(of: "."), dot > fullName.startIndex {
                let src = String(fullName[..<dot])
                let pt = String(fullName[fullName.index(after: dot)...])
                byPoint[pt, default: []].insert(src)
            } else {
                _ = byPoint[fullName, default: []]
            }
        }
        return byPoint.map { GroupedPoint(pointName: $0.key, sources: $0.value.sorted()) }
            .sorted { $0.pointName.localizedCaseInsensitiveCompare($1.pointName) == .orderedAscending }
    }

    static func buildTree(points: [GroupedPoint], query: String = "") -> [PointTreeNode] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let filtered: [GroupedPoint]
        if q.isEmpty {
            filtered = points
        } else {
            filtered = points.filter { group in
                group.pointName.lowercased().contains(q) ||
                    group.sources.contains { $0.lowercased().contains(q) }
            }
        }

        var roots: [String: MutableNode] = [:]
        for group in filtered {
            let segments = group.pointName.split(separator: ".").map(String.init).filter { !$0.isEmpty }
            guard !segments.isEmpty else { continue }

            var currentPath = ""
            var currentNode: MutableNode? = nil
            for (idx, seg) in segments.enumerated() {
                currentPath = currentPath.isEmpty ? seg : "\(currentPath).\(seg)"
                if idx == 0 {
                    if let existing = roots[seg] {
                        currentNode = existing
                    } else {
                        let created = MutableNode(segment: seg, path: currentPath)
                        roots[seg] = created
                        currentNode = created
                    }
                } else if let parent = currentNode {
                    if let existing = parent.children[seg] {
                        currentNode = existing
                    } else {
                        let created = MutableNode(segment: seg, path: currentPath)
                        parent.children[seg] = created
                        currentNode = created
                    }
                }
            }
            currentNode?.leafPoint = group
        }

        return roots.values
            .map { $0.toImmutable() }
            .sorted { a, b in
                if a.isBranch != b.isBranch { return a.isBranch && !b.isBranch }
                return a.segment.localizedCaseInsensitiveCompare(b.segment) == .orderedAscending
            }
    }

    static func flattenVisible(
        roots: [PointTreeNode],
        expandedPaths: Set<String>,
        forceExpandAll: Bool = false
    ) -> [VisibleTreeRow] {
        var result: [VisibleTreeRow] = []

        func visit(_ nodes: [PointTreeNode], depth: Int) {
            for node in nodes {
                if node.isBranch {
                    let expanded = forceExpandAll || expandedPaths.contains(node.path)
                    result.append(.branch(
                        path: node.path,
                        segment: node.segment,
                        pointCount: node.totalPointCount,
                        isExpanded: expanded,
                        depth: depth
                    ))
                    if expanded {
                        if let leaf = node.leafPoint {
                            result.append(.leaf(segment: node.segment, point: leaf, depth: depth + 1))
                        }
                        visit(node.children, depth: depth + 1)
                    }
                } else if let leaf = node.leafPoint {
                    result.append(.leaf(segment: node.segment, point: leaf, depth: depth))
                }
            }
        }

        visit(roots, depth: 0)
        return result
    }
}
