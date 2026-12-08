package impl;

import generated.Splc;

final class StatementEmitter {
    private final IRGenerateContext ctx;
    private final ExpressionEmitter expressions;

    StatementEmitter(IRGenerateContext ctx) {
        this.ctx = ctx;
        this.expressions = new ExpressionEmitter(ctx);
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
}
