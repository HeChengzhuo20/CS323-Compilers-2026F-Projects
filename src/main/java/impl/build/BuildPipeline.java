package impl.build;

import generated.Splc;
import impl.ir.IrModule;

/** Translate a parsed program using fresh symbols and function-local builders. */
public final class BuildPipeline {
    public IrModule build(Splc.ProgramContext program) {
        var ctx = new CodegenContext();
        var declarations = new DeclarationEmitter(ctx);
        var functions = new FunctionEmitter(ctx);
        var statements = new StatementEmitter(ctx, new ExpressionEmitter(ctx));

        var globals = program.globalDef();
        // Install all signatures before translating any bodies.
        for (var g : globals) {
            if (g.structDef() != null) declarations.struct(g.structDef());
            else if (g.globalVarDef() != null) declarations.globalVar(g.globalVarDef());
            else if (g.functionDef() != null) functions.declare(g.functionDef());
        }
        for (var g : globals) {
            var f = g.functionDef();
            if (f == null) continue;
            functions.begin(f);
            statements.block(f.block(), false);
            functions.finish();
        }
        return ctx.module;
    }
}
