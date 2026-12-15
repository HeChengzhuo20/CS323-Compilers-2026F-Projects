package impl.build;

import impl.ir.IrFunction;
import impl.ir.IrValue;
import impl.ir.Type;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One lexical environment per compilation. The bottom scope contains globals. */
final class Symbols {
    record VarBinding(Type type, IrValue address) {
        VarBinding {
            if (address.type() != Type.PTR) throw new IllegalArgumentException("Expected storage address");
        }
    }

    // Array arguments lower to ptr, but indexing still needs their source dimensions.
    record FuncInfo(IrFunction target, List<Type> parameterTypes) {
        FuncInfo { parameterTypes = List.copyOf(parameterTypes); }
    }

    private final Deque<Map<String, VarBinding>> scopes = new ArrayDeque<>();
    private final Map<String, Type.Struct> structs = new HashMap<>();
    private final Map<String, FuncInfo> functions = new HashMap<>();

    Symbols() { push(); }

    void push() { scopes.push(new HashMap<>()); }

    void pop() {
        if (scopes.size() == 1) throw new IllegalStateException("Cannot leave global scope");
        scopes.pop();
    }

    void define(String name, Type type, IrValue address) {
        scopes.getFirst().put(name, new VarBinding(type, address));
    }

    VarBinding resolve(String name) {
        for (var scope : scopes) {
            var binding = scope.get(name);
            if (binding != null) return binding;
        }
        throw new IllegalArgumentException("Unknown variable: " + name);
    }

    void addStruct(Type.Struct type) { structs.put(type.name(), type); }

    Type.Struct struct(String name) {
        var type = structs.get(name);
        if (type == null) throw new IllegalArgumentException("Unknown struct: " + name);
        return type;
    }

    void addFunction(String name, IrFunction function, List<Type> sourceTypes) {
        functions.put(name, new FuncInfo(function, sourceTypes));
    }

    FuncInfo function(String name) {
        var function = functions.get(name);
        if (function == null) throw new IllegalArgumentException("Unknown function: " + name);
        return function;
    }
}
