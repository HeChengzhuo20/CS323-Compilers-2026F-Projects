package impl.ir;

import java.util.*;
import java.util.function.UnaryOperator;
import impl.ir.IrInstruction.*;

/** Rewrite data operands without changing definitions or CFG edges. */
public final class IrRewriter {
    private IrRewriter() {}

    public static List<IrValue> operands(IrInstruction i) {
        if (i instanceof Alloca || i instanceof Br) return List.of();
        if (i instanceof Load x) return List.of(x.address());
        if (i instanceof Store x) return List.of(x.value(), x.address());
        if (i instanceof Binary x) return List.of(x.left(), x.right());
        if (i instanceof Compare x) return List.of(x.left(), x.right());
        if (i instanceof Cast x) return List.of(x.value());
        if (i instanceof Call x) return x.args();
        if (i instanceof Gep x) {
            var all = new ArrayList<IrValue>();
            all.add(x.base());
            all.addAll(x.indices());
            return List.copyOf(all);
        }
        if (i instanceof Phi x) return x.incoming().stream().map(Incoming::value).toList();
        if (i instanceof CondBr x) return List.of(x.condition());
        if (i instanceof Ret x) return List.of(x.value());
        throw new IllegalArgumentException("Unknown instruction");
    }

    /** Map each Local directly to its final replacement. One scan per batch. */
    public static int replaceUses(IrFunction f, Map<IrValue.Local, IrValue> changes) {
        for (var e : changes.entrySet())
            if (!e.getKey().type().equals(e.getValue().type()))
                throw new IllegalArgumentException("Replacement type mismatch");
        UnaryOperator<IrValue> replace = v ->
                v instanceof IrValue.Local l ? changes.getOrDefault(l, l) : v;
        int changed = 0;
        for (var block : f.blocks()) {
            var body = block.body();
            for (int j = 0; j < body.size(); j++) {
                var old = body.get(j);
                if (operands(old).stream().anyMatch(changes::containsKey)) {
                    block.replace(j, rewrite(old, replace));
                    changed++;
                }
            }
            var t = block.terminator();
            if (t != null && operands(t).stream().anyMatch(changes::containsKey)) {
                block.setTerminator((Terminator) rewrite(t, replace));
                changed++;
            }
        }
        return changed;
    }
    public static int replaceAllUses(IrFunction f, IrValue.Local from, IrValue to) {
        return replaceUses(f, Map.of(from, to));
    }

    /** Copy an instruction with remapped operands, preserving its result and block references. */
    public static IrInstruction rewrite(IrInstruction i, UnaryOperator<IrValue> r) {
        if (i instanceof Alloca || i instanceof Br) return i;
        return remap(i, r, UnaryOperator.identity(), UnaryOperator.identity());
    }

    /** Shared instruction copier. Keep definitions separate from uses (e.g. parameter substitution). */
    static IrInstruction remap(IrInstruction i, UnaryOperator<IrValue> r,
                               UnaryOperator<IrValue.Local> result, UnaryOperator<IrBasicBlock> block) {
        var dest = i.result() == null ? null : result.apply(i.result());
        if (i instanceof Alloca x) return new Alloca(dest, x.allocatedType());
        if (i instanceof Br x) return new Br(block.apply(x.target()));
        if (i instanceof Load x) return new Load(dest, r.apply(x.address()));
        if (i instanceof Store x) return new Store(r.apply(x.value()), r.apply(x.address()));
        if (i instanceof Binary x) return new Binary(dest, x.op(), r.apply(x.left()), r.apply(x.right()));
        if (i instanceof Compare x) return new Compare(dest, x.pred(), r.apply(x.left()), r.apply(x.right()));
        if (i instanceof Cast x) return new Cast(dest, x.op(), r.apply(x.value()));
        if (i instanceof Call x) return new Call(dest, x.callee(), x.args().stream().map(r).toList());
        if (i instanceof Gep x) return new Gep(dest, x.sourceType(), r.apply(x.base()), x.indices().stream().map(r).toList());
        if (i instanceof Phi x) return new Phi(dest, x.incoming().stream()
                .map(in -> new Incoming(r.apply(in.value()), block.apply(in.from()))).toList());
        if (i instanceof CondBr x) return new CondBr(r.apply(x.condition()), block.apply(x.yes()), block.apply(x.no()));
        if (i instanceof Ret x) return new Ret(r.apply(x.value()));
        throw new IllegalArgumentException("Unknown instruction");
    }
}
