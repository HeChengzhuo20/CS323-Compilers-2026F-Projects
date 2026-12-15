package impl.opt;

import impl.ir.IrFunction;
import impl.ir.IrModule;

/** A local transformation that cannot add or remove functions. */
@FunctionalInterface
public interface FunctionPass extends Pass {
    boolean runOnFunction(IrFunction function);

    @Override
    default boolean run(IrModule module) {
        boolean changed = false;
        for (IrFunction f : module.functions()) {
            // Always visit every definition, even after the first change.
            if (!f.external()) changed |= runOnFunction(f);
        }
        return changed;
    }
}
