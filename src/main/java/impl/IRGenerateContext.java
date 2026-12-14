package impl;

import generated.Splc;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class IRGenerateContext {
    private final StringBuilder module = new StringBuilder();
    private StringBuilder body;
    private StringBuilder prologue;
    private boolean terminated;

    private final Deque<Scope> scopes = new ArrayDeque<>();
    private final Map<String, StructType> structs = new LinkedHashMap<>();
    private final Map<String, FuncInfo> functions = new LinkedHashMap<>();
    private Scope globalScope;
    private int nextId;

    void reset() {
        module.setLength(0);
        body = null;
        prologue = null;
        terminated = false;
        scopes.clear();
        structs.clear();
        functions.clear();
        globalScope = null;
        nextId = 0;
    }

    String module() {
        return module.toString();
    }

    void emitModule(String line) {
        module.append(line).append('\n');
    }

    void emit(String line) {
        if (body == null) {
            module.append(line).append('\n');
            return;
        }
        if (terminated) {
            throw new IllegalStateException("instruction after terminator");
        }
        body.append(line).append('\n');
    }

    void emitAlloca(String line) {
        if (prologue == null) {
            throw new IllegalStateException("alloca outside function");
        }
        prologue.append(line).append('\n');
    }

    String fresh(String base) {
        return "%" + base + "." + nextId++;
    }

    String freshLabel(String base) {
        return base + "." + nextId++;
    }

    boolean isTerminated() {
        return terminated;
    }

    void beginFunction() {
        body = new StringBuilder();
        prologue = new StringBuilder();
        terminated = false;
    }

    void emitTerminator(String line) {
        if (body == null || terminated) {
            throw new IllegalStateException("invalid terminator");
        }
        emit(line);
        terminated = true;
    }

    void startBasicBlock(String label) {
        if (body == null || !terminated) {
            throw new IllegalStateException("previous block is not terminated");
        }
        body.append(label).append(":\n");
        terminated = false;
    }

    void finishFunction(String header, Type returnType) {
        if (body == null || prologue == null) {
            throw new IllegalStateException("no active function");
        }
        if (!terminated) {
            throw new IllegalStateException("unterminated basic block");
        }
        assembleFunction(header);
    }

    void finishFunctionWithDefaultRet(String header, Type returnType) {
        if (body == null || prologue == null) {
            throw new IllegalStateException("no active function");
        }
        if (!terminated) {
            emit("ret " + returnType.llvm() + " " + zeroValue(returnType));
        }
        assembleFunction(header);
    }

    private void assembleFunction(String header) {
        if (body == null || prologue == null) {
            throw new IllegalStateException("no active function");
        }
        module.append(header).append('\n')
                .append("entry:\n")
                .append(prologue)
                .append(body)
                .append("}\n\n");
        body = null;
        prologue = null;
        terminated = false;
    }

    private String zeroValue(Type type) {
        return type instanceof IntType ? "0" : "zeroinitializer";
    }

    Scope globalScope() {
        return globalScope;
    }

    void setGlobalScope(Scope globalScope) {
        this.globalScope = globalScope;
    }

    Scope currentScope() {
        return scopes.peek();
    }

    void pushScope(Scope scope) {
        scopes.push(scope);
    }

    void popScope() {
        scopes.pop();
    }

    void defineGlobal(String name, VarBinding binding) {
        globalScope.define(name, binding);
    }

    void registerStruct(String name, StructType type) {
        structs.put(name, type);
    }

    StructType resolveStruct(String name) {
        return structs.get(name);
    }

    void registerFunction(FuncInfo function) {
        functions.put(function.name(), function);
    }

    FuncInfo resolveFunction(String name) {
        return functions.get(name);
    }

    Type resolveType(Splc.TypeContext type) {
        if (type.INT() != null) {
            return IntType.INSTANCE;
        }
        return structs.get(type.Identifier().getText());
    }

    Type resolveDeclaredType(Splc.VariableDeclContext declaration) {
        Type type = resolveType(declaration.type());
        List<Splc.ArrayDimensionContext> dimensions = declaration.arrayDimension();
        for (int i = dimensions.size() - 1; i >= 0; i--) {
            type = new ArrayType(
                    type,
                    Integer.parseInt(dimensions.get(i).Number().getText()));
        }
        return type;
    }
}
