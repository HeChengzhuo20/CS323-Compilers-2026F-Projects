package impl.opt;

import impl.ir.IrFunction;

/** Promote eligible entry slots, placing phi inputs on predecessor edges. */
public final class Mem2Reg implements FunctionPass {
    @Override
    public boolean runOnFunction(IrFunction function) {
        // TODO: implement Mem2Reg. Keep the unoptimized baseline until the pass has its own tests.
        return false;
    }
}
