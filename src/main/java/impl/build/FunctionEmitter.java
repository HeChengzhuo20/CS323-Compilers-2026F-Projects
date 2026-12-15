package impl.build;

import generated.Splc;
import impl.ir.*;
import java.util.List;

final class FunctionEmitter {
    private final CodegenContext ctx;
    FunctionEmitter(CodegenContext ctx) { this.ctx = ctx; }

    private List<Splc.VariableDeclContext> params(Splc.FunctionDefContext def) {
        if (def.parameterList() == null) return List.of();
        return def.parameterList().parameter().stream().map(Splc.ParameterContext::variableDecl).toList();
    }

    void declare(Splc.FunctionDefContext def) {
        var name = def.Identifier().getText();
        var symbol = name.equals("main0") ? name : "spl.fn." + name;
        var types = params(def).stream().map(ctx::declared).toList();
        ctx.register(name, symbol, ctx.resolve(def.type()), types, false);
    }

    void begin(Splc.FunctionDefContext def) {
        var info = ctx.symbols.function(def.Identifier().getText());
        var b = ctx.beginFunction(info.target());
        var source = params(def);
        var lowered = info.target().parameters();
        for (int i = 0; i < source.size(); i++) {
            String name = source.get(i).Identifier().getText();
            Type t = info.parameterTypes().get(i);
            IrValue arg = lowered.get(i), address = arg;
            if (!(t instanceof Type.Array)) {
                address = b.allocaInEntry(t);
                b.store(arg, address);
            }
            ctx.symbols.define(name, t, address);
        }
    }

    void finish() {
        var b = ctx.builder();
        if (!b.isTerminated()) b.ret(IrValue.zero(b.function().returnType()));
        ctx.endFunction();
    }
}
