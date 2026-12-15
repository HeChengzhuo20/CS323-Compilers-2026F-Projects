package impl.opt;

import impl.ir.IrFunction;

/** Remove unused pure results while preserving calls, stores and terminators. */
public final class DeadCodeElimination implements FunctionPass {
    @Override
    public boolean runOnFunction(IrFunction function) {
        // TODO: implement DeadCodeElimination. Keep the unoptimized baseline until the pass has its own tests.
        return false;
    }
}
