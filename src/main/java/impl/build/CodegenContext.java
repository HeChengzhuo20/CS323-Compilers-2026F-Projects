package impl.build;

import generated.Splc;
import impl.ir.IrBuilder;
import impl.ir.IrFunction;
import impl.ir.IrModule;
import impl.ir.Type;
import java.util.List;

/** Module-level state plus the builder for the currently active definition. */
final class CodegenContext {
    final IrModule module = new IrModule();
    final Symbols symbols = new Symbols();
    final IrFunction pow;
    private IrBuilder active;

    CodegenContext() {
        register("read", "read", Type.I32, List.of(), true);
        register("write", "write", Type.I32, List.of(Type.I32), true);
        pow = module.addFunction("__spl_pow", Type.I32, List.of(Type.I32, Type.I32), true);
    }

    void register(String name, String symbol, Type ret, List<Type> params, boolean external) {
        var abi = params.stream().map(Type::parameter).toList();
        var target = module.addFunction(symbol, ret, abi, external);
        symbols.addFunction(name, target, params);
    }

    IrBuilder beginFunction(IrFunction function) {
        if (active != null) throw new IllegalStateException("Nested function definition");
        active = new IrBuilder(function);
        symbols.push();
        return active;
    }

    IrBuilder builder() {
        if (active == null) throw new IllegalStateException("No active function");
        return active;
    }

    void endFunction() {
        if (!builder().isTerminated()) throw new IllegalStateException("Unterminated function");
        symbols.pop();
        active = null;
    }

    Type resolve(Splc.TypeContext c) {
        return c.INT() != null ? Type.I32 : symbols.struct(c.Identifier().getText());
    }

    Type declared(Splc.VariableDeclContext c) {
        Type type = resolve(c.type());
        var dims = c.arrayDimension();
        for (int i = dims.size() - 1; i >= 0; i--) {
            int length = Integer.parseInt(dims.get(i).Number().getText());
            type = new Type.Array(type, length);
        }
        return type;
    }
}
