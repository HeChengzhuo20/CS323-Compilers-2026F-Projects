package impl.opt;

import impl.ir.IrBasicBlock;
import impl.ir.IrFunction;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Snapshot of both directions of every edge, including blocks unreachable from entry. */
public final class ControlFlowGraph {
    public static final Analysis<ControlFlowGraph> ANALYSIS = ControlFlowGraph::new;

    private final Map<IrBasicBlock, List<IrBasicBlock>> predecessors = new LinkedHashMap<>();
    private final Map<IrBasicBlock, List<IrBasicBlock>> successors = new LinkedHashMap<>();
    private final Set<IrBasicBlock> reachable = new LinkedHashSet<>();

    private ControlFlowGraph(IrFunction function) {
        if (function.external()) throw new IllegalArgumentException("External function has no CFG");
        var blocks = function.blocks();
        for (var block : blocks) {
            if (!block.isTerminated()) throw new IllegalStateException("Unfinished block " + block.name());
            predecessors.put(block, new ArrayList<>());
            successors.put(block, block.successors());
        }
        for (var block : blocks) {
            for (var target : successors.get(block)) {
                if (!predecessors.containsKey(target)) throw new IllegalStateException("Unknown target");
                predecessors.get(target).add(block);
            }
        }
        predecessors.replaceAll((key, edges) -> List.copyOf(edges));

        var pending = new ArrayDeque<IrBasicBlock>();
        pending.add(function.entry());
        while (!pending.isEmpty()) {
            var block = pending.removeFirst();
            if (reachable.add(block)) pending.addAll(successors.get(block));
        }
    }

    public List<IrBasicBlock> predecessors(IrBasicBlock block) {
        checkBlock(block);
        return predecessors.get(block);
    }

    public List<IrBasicBlock> successors(IrBasicBlock block) {
        checkBlock(block);
        return successors.get(block);
    }

    public boolean isReachable(IrBasicBlock block) {
        checkBlock(block);
        return reachable.contains(block);
    }

    private void checkBlock(IrBasicBlock block) {
        if (!successors.containsKey(block)) throw new IllegalArgumentException("Block not in CFG");
    }
}
