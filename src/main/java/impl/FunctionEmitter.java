package impl;

import generated.Splc;

import java.util.ArrayList;
import java.util.List;

final class FunctionEmitter {
    private final IRGenerateContext ctx;
    private String header;
    private Type returnType;

    FunctionEmitter(IRGenerateContext ctx) {
        this.ctx = ctx;
    }

    void begin(Splc.FunctionDefContext definition) {
        String name = definition.Identifier().getText();
        returnType = ctx.resolveType(definition.type());

        List<Type> parameterTypes = new ArrayList<>();
        List<String> parameterNames = new ArrayList<>();
        if (definition.parameterList() != null) {
            for (Splc.ParameterContext parameter : definition.parameterList().parameter()) {
                Splc.VariableDeclContext declaration = parameter.variableDecl();
                parameterTypes.add(ctx.resolveDeclaredType(declaration));
                parameterNames.add(declaration.Identifier().getText());
            }
        }

        String llvmName = name.equals("main0") ? name : "spl.fn." + name;
        FuncInfo function = new FuncInfo(name, llvmName, returnType, List.copyOf(parameterTypes));
        ctx.registerFunction(function);
        ctx.pushScope(new Scope(ctx.globalScope()));
        ctx.beginFunction();

        StringBuilder signature = new StringBuilder("define ")
                .append(returnType.llvm())
                .append(" @")
                .append(function.llvmName())
                .append("(");

        for (int i = 0; i < parameterTypes.size(); i++) {
            if (i > 0) {
                signature.append(", ");
            }
            Type type = parameterTypes.get(i);
            String argument = "%arg." + parameterNames.get(i);
            signature.append(type instanceof ArrayType ? "ptr" : type.llvm())
                    .append(" ")
                    .append(argument);

            if (type instanceof ArrayType) {
                ctx.currentScope().define(
                        parameterNames.get(i),
                        new VarBinding(type, argument));
            } else {
                String slot = ctx.fresh(parameterNames.get(i) + ".addr");
                ctx.emitAlloca(slot + " = alloca " + type.llvm());
                ctx.emit("store " + type.llvm() + " " + argument + ", ptr " + slot);
                ctx.currentScope().define(
                        parameterNames.get(i),
                        new VarBinding(type, slot));
            }
        }

        signature.append(") {");
        header = signature.toString();
    }

    void finish() {
        ctx.finishFunctionWithDefaultRet(header, returnType);
        ctx.popScope();
        header = null;
        returnType = null;
    }
}
