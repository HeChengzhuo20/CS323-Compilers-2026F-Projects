package impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

record VarBinding(Type type, String address) {
}

record FuncInfo(String name, String llvmName, Type returnType, List<Type> parameterTypes) {
}

final class Scope {
    private final Scope parent;
    private final Map<String, VarBinding> variables = new LinkedHashMap<>();

    Scope(Scope parent) {
        this.parent = parent;
    }

    void define(String name, VarBinding binding) {
        variables.put(name, binding);
    }

    VarBinding resolve(String name) {
        for (Scope scope = this; scope != null; scope = scope.parent) {
            VarBinding binding = scope.variables.get(name);
            if (binding != null) {
                return binding;
            }
        }
        return null;
    }
}