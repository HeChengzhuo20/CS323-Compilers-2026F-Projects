package impl;

import generated.Splc;

final class ExpressionEmitter {
    record Value(Type type, String operand) {
    }

    record Address(Type type, String pointer) {
    }

    private final IRGenerateContext ctx;

    ExpressionEmitter(IRGenerateContext ctx) {
        this.ctx = ctx;
    }

    Value value(Splc.ExpressionContext expression) {
        throw new UnsupportedOperationException("expression code generation is not implemented");
    }

    Address address(Splc.ExpressionContext expression) {
        throw new UnsupportedOperationException("expression code generation is not implemented");
    }
}
