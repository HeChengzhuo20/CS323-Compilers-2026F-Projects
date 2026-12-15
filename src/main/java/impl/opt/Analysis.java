package impl.opt;

import impl.ir.IrFunction;

/** Read-only analysis of a definition. Recompute its result after mutating the function. */
@FunctionalInterface
public interface Analysis<T> {
    T analyze(IrFunction function);
}
