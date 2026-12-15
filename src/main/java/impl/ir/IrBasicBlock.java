package impl.ir;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import impl.ir.IrInstruction.*;

public final class IrBasicBlock {
    private final IrFunction parent;
    private final String name;
    private final List<IrInstruction> body = new ArrayList<>();
    private final List<IrInstruction> view = Collections.unmodifiableList(body);
    private Terminator terminator;

    IrBasicBlock(IrFunction parent, String name) { this.parent = parent; this.name = name; }
    public IrFunction parent() { return parent; }
    public String name() { return name; }
    // The terminator lives separately. Print it exactly once after the body.
    public List<IrInstruction> body() { return view; }
    public Terminator terminator() { return terminator; }
    public boolean isTerminated() { return terminator != null; }
    public List<IrBasicBlock> successors() {
        return terminator == null ? List.of() : terminator.successors();
    }
    public void setTerminator(Terminator next) {
        if (next instanceof CondBr branch && branch.yes() == branch.no()) next = new Br(branch.yes());
        for (var s : next.successors())
            if (s.parent != parent) throw new IllegalArgumentException("Cross-function branch");
        terminator = next;
    }
    /** Insert a new SSA definition after any existing phi instructions. */
    public void insertPhi(Phi phi) {
        int index = 0;
        while (index < body.size() && body.get(index) instanceof Phi) index++;
        insert(index, phi);
    }
    void append(IrInstruction insn) {
        if (isTerminated()) throw new IllegalStateException("Instruction after terminator");
        insert(body.size(), insn);
    }

    public void insert(int index, IrInstruction insn) {
        Objects.requireNonNull(insn);
        if (insn instanceof Terminator) throw new IllegalArgumentException("Use setTerminator");
        if (insn instanceof Phi && index > 0 && !(body.get(index - 1) instanceof Phi))
            throw new IllegalArgumentException("Phi after non-phi");
        if (!(insn instanceof Phi) && index < body.size() && body.get(index) instanceof Phi)
            throw new IllegalArgumentException("Non-phi before phi");
        body.add(index, insn);
    }
    public void replace(int index, IrInstruction insn) {
        if ((body.get(index) instanceof Phi) != (insn instanceof Phi) || insn instanceof Terminator)
            throw new IllegalArgumentException("Use remove/insert to change instruction category");
        body.set(index, Objects.requireNonNull(insn));
    }
    public IrInstruction remove(int index) { return body.remove(index); }
}
