package impl;

import generated.Splc;
import generated.SplcBaseVisitor;
import java.util.List;

public final class IRGenerator extends SplcBaseVisitor<Void> {
    private final IRGenerateContext ctx = new IRGenerateContext();
    private final DeclarationEmitter declarations = new DeclarationEmitter(ctx);
    private final FunctionEmitter functions = new FunctionEmitter(ctx);
    private final StatementEmitter statements = new StatementEmitter(ctx);

    private final ExpressionEmitter expressions = new ExpressionEmitter(ctx);

    public String generate(Splc.ProgramContext program) {
        ctx.reset();

        ctx.emitModule("declare i32 @read()");
        ctx.emitModule("declare i32 @write(i32)");
        ctx.emitModule("declare i32 @__spl_pow(i32, i32)");
        ctx.emitModule("");
        ctx.registerFunction(new FuncInfo("read", IntType.INSTANCE, List.of()));
        ctx.registerFunction(new FuncInfo("write", IntType.INSTANCE, List.of(IntType.INSTANCE)));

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

    @Override
    public Void visitExprStmt(Splc.ExprStmtContext c) {
        return visitExpression(c.expressionStatement().expression(), null, null);
    }

    // An expression statement has no branch targets. Conditions provide both.
    public Void visitExpression(Splc.ExpressionContext c, String trueLabel, String falseLabel) {
        if (trueLabel != null && falseLabel != null) {
            return expressions.condition(c, trueLabel, falseLabel);
        }
        if (trueLabel != null || falseLabel != null) {
            throw new IllegalArgumentException("Both branch targets are required");
        }
        expressions.value(c);
        return null;
    }
}
