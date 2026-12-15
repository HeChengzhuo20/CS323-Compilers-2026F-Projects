package impl.build;

import generated.Splc;
import impl.ir.IrBasicBlock;

final class StatementEmitter {
    private final CodegenContext ctx;
    private final ExpressionEmitter expr;

    StatementEmitter(CodegenContext ctx, ExpressionEmitter expr) {
        this.ctx = ctx;
        this.expr = expr;
    }

    void block(Splc.BlockContext block, boolean nested) {
        if (nested) ctx.symbols.push();
        try {
            for (var s : block.statement()) {
                if (ctx.builder().isTerminated()) break;
                if (s instanceof Splc.BlockStmtContext c) block(c.block(), true);
                else if (s instanceof Splc.LocalVarStmtContext c) localVar(c.localVarDef());
                else if (s instanceof Splc.IfStmtContext c) ifStmt(c.ifStatement());
                else if (s instanceof Splc.WhileStmtContext c) whileStmt(c.whileStatement());
                else if (s instanceof Splc.ReturnStmtContext c) returnStmt(c.returnStatement());
                else if (s instanceof Splc.ExprStmtContext c) expressionStmt(c.expressionStatement());
                else throw new IllegalArgumentException(s.getText());
            }
        } finally {
            if (nested) ctx.symbols.pop();
        }
    }

    void returnStmt(Splc.ReturnStatementContext statement) {
        ctx.builder().ret(expr.value(statement.expression()));
    }

    void expressionStmt(Splc.ExpressionStatementContext statement) {
        expr.value(statement.expression());
    }

    void localVar(Splc.LocalVarDefContext d) {
        var decl = d.variableDecl();
        var t = ctx.declared(decl);
        var slot = ctx.builder().allocaInEntry(t);
        ctx.symbols.define(decl.Identifier().getText(), t, slot);
        if (d.expression() != null) ctx.builder().store(expr.value(d.expression()), slot);
    }

    void ifStmt(Splc.IfStatementContext s) {
        var b = ctx.builder();
        var yes = b.newBlock("if.then");
        boolean hasElse = s.ELSE() != null;
        var no = b.newBlock(hasElse ? "if.else" : "if.end");
        expr.condition(s.expression(), yes, no);
        b.start(yes);
        block(s.block(0), true);
        // Only create a merge block when a path actually reaches it.
        IrBasicBlock end = hasElse ? null : no;
        if (!b.isTerminated()) {
            if (end == null) end = b.newBlock("if.end");
            b.br(end);
        }
        if (hasElse) {
            b.start(no);
            block(s.block(1), true);
            if (!b.isTerminated()) {
                if (end == null) end = b.newBlock("if.end");
                b.br(end);
            }
        }
        if (end != null) b.start(end);
    }

    void whileStmt(Splc.WhileStatementContext s) {
        var b = ctx.builder();
        var test = b.newBlock("while.cond");
        var body = b.newBlock("while.body");
        var end = b.newBlock("while.end");
        b.br(test);
        b.start(test);
        expr.condition(s.expression(), body, end);
        b.start(body);
        block(s.block(), true);
        if (!b.isTerminated()) b.br(test);
        b.start(end);
    }
}
