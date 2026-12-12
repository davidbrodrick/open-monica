/**
 * Groups `<source>.<pointName>` entries by relative pointName and builds a hierarchical tree.
 */
export function groupPoints(allPointNames) {
  const byPoint = new Map();
  for (const full of allPointNames) {
    const dot = full.indexOf('.');
    const source = dot > 0 ? full.slice(0, dot) : '';
    const pointName = dot > 0 ? full.slice(dot + 1) : full;
    if (!byPoint.has(pointName)) {
      byPoint.set(pointName, new Set());
    }
    if (source) byPoint.get(pointName).add(source);
  }
  return Array.from(byPoint.entries())
    .sort((a, b) => a[0].localeCompare(b[0]))
    .map(([pointName, sourcesSet]) => ({
      pointName,
      sources: Array.from(sourcesSet).sort()
    }));
}

export function buildPointTree(groupedPoints, query = '') {
  const q = query.trim().toLowerCase();
  const filtered = q
    ? groupedPoints.filter(
        (gp) =>
          gp.pointName.toLowerCase().includes(q) ||
          gp.sources.some((s) => `${s}.${gp.pointName}`.toLowerCase().includes(q))
      )
    : groupedPoints;

  const root = { children: new Map(), leaf: null };

  for (const gp of filtered) {
    const parts = gp.pointName.split('.');
    let node = root;
    for (let i = 0; i < parts.length; i++) {
      const part = parts[i];
      if (!node.children.has(part)) {
        node.children.set(part, {
          segment: part,
          path: parts.slice(0, i + 1).join('.'),
          children: new Map(),
          leaf: null
        });
      }
      node = node.children.get(part);
      if (i === parts.length - 1) {
        node.leaf = gp;
      }
    }
  }

  return sortChildren(root);
}

function sortChildren(node) {
  const arr = Array.from(node.children.values()).sort((a, b) => {
    const aBranch = a.children.size > 0;
    const bBranch = b.children.size > 0;
    if (aBranch !== bBranch) return aBranch ? -1 : 1;
    return a.segment.localeCompare(b.segment);
  });
  return arr.map((child) => ({
    ...child,
    childList: sortChildren(child)
  }));
}

export function flattenTree(nodes, expandedPaths, forceExpandAll = false, depth = 0) {
  const rows = [];
  for (const n of nodes) {
    const hasChildren = n.childList.length > 0;
    const expanded = forceExpandAll || expandedPaths.has(n.path);
    rows.push({ node: n, depth, hasChildren, expanded });
    if (hasChildren && expanded) {
      rows.push(...flattenTree(n.childList, expandedPaths, forceExpandAll, depth + 1));
    }
  }
  return rows;
}
