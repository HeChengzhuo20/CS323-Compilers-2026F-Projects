package impl.opt;

import impl.ir.IrModule;
import impl.ir.IrVerifier;
import java.util.List;

/** Run each pass once in declaration order. Use the list constructor for isolated tests. */
public final class PassManager {
    private final List<Pass> passes;

    public PassManager() {
        this(List.of(new Mem2Reg(), new ConstantFold(), new ConstantPropagation(),
                new SimplifyCFG(), new DeadCodeElimination(), new Inline()));
    }

    public PassManager(List<? extends Pass> passes) {
        this.passes = List.copyOf(passes);
    }

    public List<Pass> passes() {
        return passes;
    }

    /** Validate the initial IR and every modified module at pass boundaries. */
    public boolean run(IrModule module) {
        IrVerifier.check(module);
        boolean changed = false;
        for (Pass pass : passes) {
            if (!pass.run(module)) continue;
            changed = true;
            try {
                IrVerifier.check(module);
            } catch (IllegalStateException e) {
                throw new IllegalStateException("Invalid IR after " + pass.name() + ": " + e.getMessage(), e);
            }
        }
        return changed;
    }
}
