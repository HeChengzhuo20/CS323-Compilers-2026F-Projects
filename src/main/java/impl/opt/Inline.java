package impl.opt;

import impl.ir.IrModule;

/** Choose callees across the module and clone their definitions at eligible call sites. */
public final class Inline implements Pass {
    @Override
    public boolean run(IrModule module) {
        // TODO: implement Inline. Keep the unoptimized baseline until the pass has its own tests.
        return false;
    }
}
