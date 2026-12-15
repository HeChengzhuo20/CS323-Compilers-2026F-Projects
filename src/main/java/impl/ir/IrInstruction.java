package impl.ir;

import java.util.List;
import impl.ir.IrValue.Local;

/** All operands are object references. A missing result denotes a statement. */
public sealed interface IrInstruction {
    default Local result() { return null; }

    enum Op { ADD, SUB, MUL, SDIV, SREM, SHL, ASHR, LSHR, AND, OR, XOR }
    enum Pred { EQ, NE, SLT, SLE, SGT, SGE }
    enum CastOp { ZEXT, SEXT, TRUNC }

    record Alloca(Local result, Type allocatedType) implements IrInstruction {}
    record Load(Local result, IrValue address) implements IrInstruction {}
    record Store(IrValue value, IrValue address) implements IrInstruction {}
    record Binary(Local result, Op op, IrValue left, IrValue right) implements IrInstruction {}
    record Compare(Local result, Pred pred, IrValue left, IrValue right) implements IrInstruction {}
    record Cast(Local result, CastOp op, IrValue value) implements IrInstruction {}
    record Call(Local result, IrFunction callee, List<IrValue> args) implements IrInstruction {
        public Call { args = List.copyOf(args); }
    }
    record Gep(Local result, Type sourceType, IrValue base, List<IrValue> indices) implements IrInstruction {
        public Gep { indices = List.copyOf(indices); }
    }

    record Incoming(IrValue value, IrBasicBlock from) {}
    record Phi(Local result, List<Incoming> incoming) implements IrInstruction {
        public Phi { incoming = List.copyOf(incoming); }
    }

    sealed interface Terminator extends IrInstruction {
        List<IrBasicBlock> successors();
    }
    record Br(IrBasicBlock target) implements Terminator {
        public List<IrBasicBlock> successors() { return List.of(target); }
    }
    record CondBr(IrValue condition, IrBasicBlock yes, IrBasicBlock no) implements Terminator {
        public List<IrBasicBlock> successors() { return List.of(yes, no); }
    }
    record Ret(IrValue value) implements Terminator {
        public List<IrBasicBlock> successors() { return List.of(); }
    }
}
