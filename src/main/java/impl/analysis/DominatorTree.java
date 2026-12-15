package impl.analysis;

import impl.ir.IrBasicBlock;
import java.util.*;

/** Dominance over reachable blocks. Rebuild after changing CFG edges. */
public final class DominatorTree {
    public static final Analysis<DominatorTree> ANALYSIS =
            f -> new DominatorTree(ControlFlowGraph.ANALYSIS.analyze(f));

    private final ControlFlowGraph cfg;
    private final Map<IrBasicBlock, IrBasicBlock> parent = new HashMap<>();
    private final Map<IrBasicBlock, List<IrBasicBlock>> children = new HashMap<>();
    private final Map<IrBasicBlock, Integer> start = new HashMap<>(), end = new HashMap<>();
    private Map<IrBasicBlock, Set<IrBasicBlock>> frontiers;

    public DominatorTree(ControlFlowGraph cfg) {
        this.cfg = cfg;
        var order = cfg.reversePostOrder();
        var entry = order.get(0);
        if (!cfg.predecessors(entry).isEmpty()) throw new IllegalStateException("Entry has predecessor");
        var index = new HashMap<IrBasicBlock, Integer>();
        for (int i = 0; i < order.size(); i++) index.put(order.get(i), i);

        // Cooper-Harvey-Kennedy: intersect known predecessor chains until stable.
        parent.put(entry, entry);
        boolean changed;
        do {
            changed = false;
            for (var block : order) {
                if (block == entry) continue;
                IrBasicBlock common = null;
                for (var pred : cfg.predecessors(block)) {
                    if (!parent.containsKey(pred)) continue;
                    common = common == null ? pred : intersect(common, pred, index);
                }
                if (parent.put(block, common) != common) changed = true;
            }
        } while (changed);
        parent.remove(entry);
        for (var block : order) {
            if (block != entry) children.computeIfAbsent(parent.get(block), k -> new ArrayList<>()).add(block);
        }
        children.replaceAll((block, list) -> List.copyOf(list));
        // Number subtrees as half-open intervals for constant-time dominance checks.
        var stack = new ArrayDeque<IrBasicBlock>();
        stack.push(entry);
        while (!stack.isEmpty()) {
            var block = stack.peek();
            if (start.containsKey(block)) {
                end.put(stack.pop(), start.size());
            } else {
                start.put(block, start.size());
                var list = children(block);
                for (int i = list.size() - 1; i >= 0; i--) stack.push(list.get(i));
            }
        }
    }

    private IrBasicBlock intersect(IrBasicBlock a, IrBasicBlock b, Map<IrBasicBlock, Integer> index) {
        while (a != b) {
            if (index.get(a) > index.get(b)) a = parent.get(a);
            else b = parent.get(b);
        }
        return a;
    }

    public ControlFlowGraph cfg() { return cfg; }

    /** Entry and unreachable blocks have no immediate dominator. */
    public Optional<IrBasicBlock> idom(IrBasicBlock block) {
        return Optional.ofNullable(parent.get(block));
    }

    public List<IrBasicBlock> children(IrBasicBlock block) {
        return children.getOrDefault(block, List.of());
    }

    public boolean dominates(IrBasicBlock a, IrBasicBlock b) {
        return start.containsKey(a) && start.containsKey(b)
                && start.get(a) <= start.get(b) && start.get(b) < end.get(a);
    }

    /** Only clients placing phi nodes pay for computing the dominance frontiers. */
    public Set<IrBasicBlock> frontier(IrBasicBlock block) {
        if (frontiers == null) {
            frontiers = new HashMap<>();
            for (var join : cfg.reversePostOrder()) {
                if (cfg.predecessors(join).size() < 2) continue;
                for (var pred : cfg.predecessors(join)) {
                    if (!cfg.isReachable(pred)) continue;
                    for (var p = pred; p != parent.get(join); p = parent.get(p)) {
                        if (!frontiers.computeIfAbsent(p, k -> new LinkedHashSet<>()).add(join)) break;
                    }
                }
            }
            frontiers.replaceAll((k, v) -> Collections.unmodifiableSet(v));
        }
        return frontiers.getOrDefault(block, Set.of());
    }
}
