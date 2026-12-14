package impl;

import generated.Splc;

import java.util.function.Consumer;

final class StatementEmitter {
    private final IRGenerateContext ctx;
    private final ExpressionEmitter expressions;

    StatementEmitter(IRGenerateContext ctx, ExpressionEmitter expressions) {
        this.ctx = ctx;
        this.expressions = expressions;
    }

    void enterBlock() {
        ctx.pushScope(new Scope(ctx.currentScope()));
    }

    void exitBlock() {
        ctx.popScope();
    }

    void localVar(Splc.LocalVarDefContext definition) {
        Splc.VariableDeclContext declaration = definition.variableDecl();
        String name = declaration.Identifier().getText();
        Type type = ctx.resolveDeclaredType(declaration);
        String slot = ctx.fresh(name + ".addr");
        ctx.emitAlloca(slot + " = alloca " + type.llvm());
        ctx.currentScope().define(name, new VarBinding(type, slot));
        if (definition.expression() != null) {
            ExpressionEmitter.Value value = expressions.value(definition.expression());
            ctx.emit("store " + type.llvm() + " " + value.operand() + ", ptr " + slot);
        }
    }

    void returnStmt(Splc.ReturnStatementContext statement) {
        ExpressionEmitter.Value value = expressions.value(statement.expression());
        ctx.emitTerminator("ret " + value.type().llvm() + " " + value.operand());
    }

    void ifStmt(Splc.IfStatementContext statement, Consumer<Splc.BlockContext> emitBlock) {
        String thenLabel = ctx.freshLabel("if.then");
        String endLabel = ctx.freshLabel("if.end");
        if (statement.ELSE() == null) {
            expressions.condition(statement.expression(), thenLabel, endLabel);

            ctx.startBasicBlock(thenLabel);
            emitBlock.accept(statement.block(0));
            if (!ctx.isTerminated()) {
                ctx.emitTerminator("br label %" + endLabel);
            }

            ctx.startBasicBlock(endLabel);
            return;
        }

        String elseLabel = ctx.freshLabel("if.else");
        expressions.condition(statement.expression(), thenLabel, elseLabel);

        ctx.startBasicBlock(thenLabel);
        emitBlock.accept(statement.block(0));
        boolean thenFallsThrough = !ctx.isTerminated();
        if (thenFallsThrough) {
            ctx.emitTerminator("br label %" + endLabel);
        }

        ctx.startBasicBlock(elseLabel);
        emitBlock.accept(statement.block(1));
        boolean elseFallsThrough = !ctx.isTerminated();
        if (elseFallsThrough) {
            ctx.emitTerminator("br label %" + endLabel);
        }

        if (thenFallsThrough || elseFallsThrough) {
            ctx.startBasicBlock(endLabel);
        }
    }

    void whileStmt(Splc.WhileStatementContext statement, Consumer<Splc.BlockContext> emitBlock) {
        String condLabel = ctx.freshLabel("while.cond");
        String bodyLabel = ctx.freshLabel("while.body");
        String endLabel = ctx.freshLabel("while.end");

        ctx.emitTerminator("br label %" + condLabel);

        ctx.startBasicBlock(condLabel);
        expressions.condition(statement.expression(), bodyLabel, endLabel);

        ctx.startBasicBlock(bodyLabel);
        emitBlock.accept(statement.block());
        if (!ctx.isTerminated()) {
            ctx.emitTerminator("br label %" + condLabel);
        }

        ctx.startBasicBlock(endLabel);
    }
}
