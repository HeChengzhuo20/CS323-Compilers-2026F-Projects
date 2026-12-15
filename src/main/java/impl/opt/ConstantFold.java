package impl.opt;

import impl.ir.IrFunction;

/** Evaluate instructions with constant inputs without changing SPL integer semantics. */
public final class ConstantFold implements FunctionPass {
    @Override
    public boolean runOnFunction(IrFunction function) {
        // TODO: implement ConstantFold. Keep the unoptimized baseline until the pass has its own tests.
        return false;
    }
}
