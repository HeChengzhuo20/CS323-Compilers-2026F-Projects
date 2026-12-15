package impl;

import generated.Splc;
import impl.build.BuildPipeline;
import impl.ir.IrModule;
import impl.llvm.LlvmPrinter;
import impl.opt.PassManager;

/** Stable entry point used by the supplied Main. No state is shared across programs. */
public final class IRGenerator {
    public String generate(Splc.ProgramContext program) {
        IrModule module = new BuildPipeline().build(program);
        new PassManager().run(module);
        return new LlvmPrinter().print(module);
    }
}
