package impl.opt;

import impl.analysis.ControlFlowGraph;
import impl.ir.*;
import impl.ir.IrInstruction.*;
import impl.ir.IrValue.Local;
import java.util.*;

/** Edge edits maintain phi predecessor lists. Callers own the semantics and dominance of new values. */
public final class CfgEditor {
    private CfgEditor() {}

    private static List<Phi> phis(IrBasicBlock block) {
        return block.body().stream().takeWhile(Phi.class::isInstance).map(Phi.class::cast).toList();
    }

    /** Transfer an existing predecessor's phi values when moving its terminator. */
    public static void replacePhiPredecessor(IrBasicBlock block, IrBasicBlock old, IrBasicBlock next) {
        if (old.parent() != block.parent() || next.parent() != block.parent() || old == next)
            throw new IllegalArgumentException("Invalid predecessor replacement");
        var list = phis(block);
        for (var phi : list) {
            if (phi.incoming().stream().noneMatch(in -> in.from() == old)
                    || phi.incoming().stream().anyMatch(in -> in.from() == next))
                throw new IllegalArgumentException("Missing or duplicate phi predecessor");
        }
        for (int i = 0; i < list.size(); i++) {
            var phi = list.get(i);
            block.replace(i, new Phi(phi.result(), phi.incoming().stream()
                    .map(in -> in.from() == old ? new Incoming(in.value(), next) : in).toList()));
        }
    }

    /** Split before body[index], or just before the terminator. All phis stay in the first block. */
    public static IrBasicBlock splitBlock(IrBasicBlock block, int index, String hint) {
        var body = block.body();
        if (!block.isTerminated() || index < 0 || index > body.size()
                || (index < body.size() && body.get(index) instanceof Phi))
            throw new IllegalArgumentException("Invalid split point");
        var tail = block.parent().addBlock(hint);
        for (int i = index; i < body.size(); i++) tail.insert(i - index, body.get(i));
        while (body.size() > index) block.remove(body.size() - 1);
        tail.setTerminator(block.terminator());
        block.setTerminator(new Br(tail));
        for (var target : tail.successors()) replacePhiPredecessor(target, block, tail);
        return tail;
    }

    /** Fuse a reachable unconditional edge if it is the second block's only incoming edge. */
    public static boolean mergeBlocks(IrBasicBlock first, IrBasicBlock second) {
        var f = first.parent();
        if (!(first.terminator() instanceof Br br) || br.target() != second
                || first == second || second == f.entry()) return false;
        var cfg = ControlFlowGraph.ANALYSIS.analyze(f);
        if (!cfg.isReachable(first) || cfg.predecessors(second).size() != 1) return false;
        var replacements = new HashMap<Local, IrValue>();
        for (var phi : phis(second)) replacements.put(phi.result(), phi.incoming().get(0).value());
        if (!replacements.isEmpty()) IrRewriter.replaceUses(f, replacements);
        for (var i : second.body()) {
            if (!(i instanceof Phi)) first.insert(first.body().size(), i);
        }
        first.setTerminator(second.terminator());
        for (var target : first.successors()) replacePhiPredecessor(target, second, first);
        f.removeBlock(second);
        return true;
    }

    /**
     * Retarget one edge. Supply a value per destination phi for a new predecessor.
     * If the edge already exists its phi values are retained. Reject ambiguous or empty phis
     * before mutating either endpoint.
     */
    public static void redirectEdge(IrBasicBlock from, IrBasicBlock old, IrBasicBlock next,
                                    Map<Local, ? extends IrValue> values) {
        var f = from.parent();
        if (!from.successors().contains(old) || next == old || next == f.entry()
                || !f.blocks().contains(next)) throw new IllegalArgumentException("Invalid redirect");
        var removed = phis(old);
        for (var phi : removed) {
            if (phi.incoming().size() <= 1) throw new IllegalArgumentException("Would empty phi");
        }
        boolean existing = from.successors().contains(next);
        var added = phis(next);
        int supplied = 0;
        for (var phi : added) {
            var value = values.get(phi.result());
            if (existing && value == null) continue;
            if (value == null || !value.type().equals(phi.result().type()))
                throw new IllegalArgumentException("Missing or mistyped phi value");
            if (existing && phi.incoming().stream().noneMatch(in -> in.from() == from && in.value().equals(value)))
                throw new IllegalArgumentException("Conflicting phi values");
            supplied++;
        }
        if (supplied != values.size()) throw new IllegalArgumentException("Unknown phi result");

        for (int i = 0; i < removed.size(); i++) {
            var phi = removed.get(i);
            old.replace(i, new Phi(phi.result(), phi.incoming().stream().filter(in -> in.from() != from).toList()));
        }
        if (!existing) {
            for (int i = 0; i < added.size(); i++) {
                var phi = added.get(i);
                var incoming = new ArrayList<>(phi.incoming());
                incoming.add(new Incoming(values.get(phi.result()), from));
                next.replace(i, new Phi(phi.result(), incoming));
            }
        }
        if (from.terminator() instanceof CondBr br) {
            from.setTerminator(new CondBr(br.condition(), br.yes() == old ? next : br.yes(),
                    br.no() == old ? next : br.no()));
        } else from.setTerminator(new Br(next));
    }

    /** Remove an entire unreachable region at once, including cycles. */
    public static boolean removeUnreachableBlocks(IrFunction function) {
        var cfg = ControlFlowGraph.ANALYSIS.analyze(function);
        var blocks = function.blocks();
        if (cfg.reversePostOrder().size() == blocks.size()) return false;
        for (var block : blocks) {
            if (!cfg.isReachable(block)) {
                function.removeBlock(block);
                continue;
            }
            var list = phis(block);
            for (int i = 0; i < list.size(); i++) {
                var phi = list.get(i);
                var live = phi.incoming().stream().filter(in -> cfg.isReachable(in.from())).toList();
                if (live.size() != phi.incoming().size()) block.replace(i, new Phi(phi.result(), live));
            }
        }
        return true;
    }

    /** Eliminate one trivial phi, ignoring self references but never guessing an initial value. */
    public static boolean simplifyPhi(IrBasicBlock block, int index) {
        if (!(block.body().get(index) instanceof Phi phi)) return false;
        IrValue unique = null;
        for (var in : phi.incoming()) {
            if (in.value() == phi.result()) continue;
            if (unique != null && !unique.equals(in.value())) return false;
            unique = in.value();
        }
        if (unique == null) return false;
        IrRewriter.replaceAllUses(block.parent(), phi.result(), unique);
        block.remove(index);
        return true;
    }
}
