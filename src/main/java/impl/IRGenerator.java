package impl;

import generated.Splc;
import generated.SplcBaseVisitor;

public final class IRGenerator extends SplcBaseVisitor<Void> {
    private final IRGenerateContext ctx = new IRGenerateContext();
    private final DeclarationEmitter declarations = new DeclarationEmitter(ctx);
    private final FunctionEmitter functions = new FunctionEmitter(ctx);
    private final StatementEmitter statements = new StatementEmitter(ctx);

    public String generate(Splc.ProgramContext program) {
        ctx.reset();

        ctx.emitModule("declare i32 @read()");
        ctx.emitModule("declare i32 @write(i32)");
        ctx.emitModule("declare i32 @__spl_pow(i32, i32)");
        ctx.emitModule("");

        Scope global = new Scope(null);
        ctx.setGlobalScope(global);
        ctx.pushScope(global);

        visit(program);
        return ctx.module();
    }

    @Override
    public Void visitStructDef(Splc.StructDefContext c) {
        declarations.struct(c);
        return null;
    }

    @Override
    public Void visitGlobalVarDef(Splc.GlobalVarDefContext c) {
        declarations.globalVar(c);
        return null;
    }

    @Override
    public Void visitFunctionDef(Splc.FunctionDefContext c) {
        functions.begin(c);
        try {
            for (Splc.StatementContext statement : c.block().statement()) {
                visit(statement);
            }
        } finally {
            functions.finish();
        }
        return null;
    }

    @Override
    public Void visitBlock(Splc.BlockContext c) {
        statements.enterBlock();
        try {
            for (Splc.StatementContext statement : c.statement()) {
                visit(statement);
            }
        } finally {
            statements.exitBlock();
        }
        return null;
    }

    @Override
    public Void visitLocalVarStmt(Splc.LocalVarStmtContext c) {
        statements.localVar(c.localVarDef());
        return null;
    }
}
