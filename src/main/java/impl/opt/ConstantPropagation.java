package impl.opt;

import impl.ir.IrFunction;

/** Propagate known values across the CFG, including phi inputs. */
public final class ConstantPropagation implements FunctionPass {
    @Override
    public boolean runOnFunction(IrFunction function) {
        // TODO: implement ConstantPropagation. Keep the unoptimized baseline until the pass has its own tests.
        return false;
    }
}
