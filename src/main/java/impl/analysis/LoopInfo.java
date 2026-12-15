package impl.analysis;

import impl.ir.IrBasicBlock;
import java.util.*;

/** Natural loops only. Group all back edges to the same header, innermost first. */
public final class LoopInfo {
    public static final Analysis<LoopInfo> ANALYSIS = f -> new LoopInfo(DominatorTree.ANALYSIS.analyze(f));

    /**
     * The preheader is unique among reachable incoming paths. A transformation
     * requiring a single physical entry must first prune dead edges and reanalyze.
     */
    public record Loop(IrBasicBlock header, Set<IrBasicBlock> blocks, Set<IrBasicBlock> latches,
                       Optional<IrBasicBlock> preheader, Set<IrBasicBlock> exits) {}

    private final List<Loop> loops;

    public LoopInfo(DominatorTree dom) {
        var cfg = dom.cfg();
        var result = new ArrayList<Loop>();
        for (var header : cfg.reversePostOrder()) {
            var latches = new LinkedHashSet<IrBasicBlock>();
            var outside = new ArrayList<IrBasicBlock>();
            for (var pred : cfg.predecessors(header)) {
                if (!cfg.isReachable(pred)) continue;
                if (dom.dominates(header, pred)) latches.add(pred);
                else outside.add(pred);
            }
            if (latches.isEmpty()) continue;

            var blocks = new LinkedHashSet<IrBasicBlock>();
            blocks.add(header);
            var work = new ArrayDeque<>(latches);
            while (!work.isEmpty()) {
                var block = work.removeFirst();
                if (!cfg.isReachable(block) || !blocks.add(block)) continue;
                work.addAll(cfg.predecessors(block));
            }
            var exits = new LinkedHashSet<IrBasicBlock>();
            for (var block : blocks)
                for (var next : cfg.successors(block))
                    if (!blocks.contains(next)) exits.add(next);
            var preheader = outside.size() == 1 && cfg.successors(outside.get(0)).size() == 1
                    ? Optional.of(outside.get(0)) : Optional.<IrBasicBlock>empty();
            result.add(new Loop(header, Collections.unmodifiableSet(blocks),
                    Collections.unmodifiableSet(latches), preheader, Collections.unmodifiableSet(exits)));
        }
        Collections.reverse(result);
        loops = List.copyOf(result);
    }

    public List<Loop> loops() { return loops; }
}
