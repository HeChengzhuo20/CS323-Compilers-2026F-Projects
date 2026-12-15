package impl.opt;

import impl.ir.IrFunction;

/** Simplify branches and repair affected phi inputs before returning. */
public final class SimplifyCFG implements FunctionPass {
    @Override
    public boolean runOnFunction(IrFunction function) {
        // TODO: implement SimplifyCFG. Keep the unoptimized baseline until the pass has its own tests.
        return false;
    }
}
