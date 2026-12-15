package impl.opt;

import impl.ir.IrModule;

/** A module transformation. Return true exactly when the IR was modified. */
@FunctionalInterface
public interface Pass {
    boolean run(IrModule module);

    default String name() {
        return getClass().getSimpleName();
    }
}
