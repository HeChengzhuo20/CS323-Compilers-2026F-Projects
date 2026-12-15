package impl.analysis;

import impl.ir.IrBasicBlock;
import impl.ir.IrFunction;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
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
    private final List<IrBasicBlock> reversePostOrder;

    private ControlFlowGraph(IrFunction function) {
        if (function.external()) throw new IllegalArgumentException("External function has no CFG");
        var blocks = function.blocks();
        if (blocks.isEmpty()) throw new IllegalStateException("Missing body");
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

        // Iterative DFS: long chains of generated blocks must fit a small JVM stack.
        var post = new ArrayList<IrBasicBlock>();
        var stack = new ArrayDeque<IrBasicBlock>();
        stack.push(function.entry());
        reachable.add(function.entry());
        dfs: while (!stack.isEmpty()) {
            for (var next : successors.get(stack.peek())) {
                if (reachable.add(next)) {
                    stack.push(next);
                    continue dfs;
                }
            }
            post.add(stack.pop());
        }
        Collections.reverse(post);
        reversePostOrder = List.copyOf(post);
    }

    /** Entry first, unreachable blocks omitted. */
    public List<IrBasicBlock> reversePostOrder() { return reversePostOrder; }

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
