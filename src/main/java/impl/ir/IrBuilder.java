package impl.ir;

import java.util.List;
import impl.ir.IrInstruction.*;

public final class IrBuilder {
    private final IrFunction function;
    private IrBasicBlock block;
    private int entrySlots;

    public IrBuilder(IrFunction function) {
        if (function.external() || !function.blocks().isEmpty())
            throw new IllegalArgumentException("Expected a fresh definition");
        this.function = function;
        this.block = function.addBlock("entry");
    }

    public IrFunction function() { return function; }
    public IrBasicBlock current() { return block; }
    public boolean isTerminated() { return block.isTerminated(); }
    public IrBasicBlock newBlock(String hint) { return function.addBlock(hint); }
    public void start(IrBasicBlock next) {
        if (!isTerminated() || next.parent() != function || next.isTerminated())
            throw new IllegalStateException("Invalid change of insertion point");
        block = next;
    }
    private void requireOpen() {
        if (isTerminated()) throw new IllegalStateException("Instruction after terminator");
    }
    private IrValue emit(IrInstruction i) {
        block.append(i);
        return i.result();
    }
    private void end(Terminator t) { requireOpen(); block.setTerminator(t); }
    private static void expect(IrValue v, Type expected) {
        if (!v.type().equals(expected)) throw new IllegalArgumentException("Expected " + expected);
    }
    public IrValue allocaInEntry(Type type) {
        requireOpen();
        var ptr = function.fresh(Type.PTR);
        // Entry may already have a terminator when visiting a nested declaration.
        function.entry().insert(entrySlots, new Alloca(ptr, type));
        entrySlots++;
        return ptr;
    }
    public IrValue load(Type type, IrValue address) {
        expect(address, Type.PTR);
        return emit(new Load(function.fresh(type), address));
    }
    public void store(IrValue value, IrValue address) {
        expect(address, Type.PTR);
        emit(new Store(value, address));
    }
    public IrValue binary(Op op, IrValue a, IrValue b) {
        expect(b, a.type());
        return emit(new Binary(function.fresh(a.type()), op, a, b));
    }
    public IrValue icmp(Pred pred, IrValue a, IrValue b) {
        expect(b, a.type());
        return emit(new Compare(function.fresh(Type.I1), pred, a, b));
    }
    public IrValue cast(CastOp op, IrValue v, Type type) {
        return emit(new Cast(function.fresh(type), op, v));
    }
    public IrValue call(IrFunction callee, List<IrValue> args) {
        var params = callee.parameters();
        if (params.size() != args.size()) throw new IllegalArgumentException("Argument count");
        for (int i = 0; i < args.size(); i++) expect(args.get(i), params.get(i).type());
        return emit(new Call(function.fresh(callee.returnType()), callee, args));
    }
    public IrValue gep(Type sourceType, IrValue base, IrValue... indices) {
        expect(base, Type.PTR);
        for (var index : indices) expect(index, Type.I32);
        return emit(new Gep(function.fresh(Type.PTR), sourceType, base, List.of(indices)));
    }
    public IrValue phi(Type type, Incoming... incoming) {
        requireOpen();
        for (var in : incoming) {
            if (in.from().parent() != function) throw new IllegalArgumentException("Cross-function phi");
            expect(in.value(), type);
        }
        var phi = new Phi(function.fresh(type), List.of(incoming));
        block.insertPhi(phi);
        return phi.result();
    }
    public void br(IrBasicBlock target) { end(new Br(target)); }
    public void condBr(IrValue cond, IrBasicBlock yes, IrBasicBlock no) {
        expect(cond, Type.I1);
        end(new CondBr(cond, yes, no));
    }
    public void ret(IrValue value) { expect(value, function.returnType()); end(new Ret(value)); }
}
