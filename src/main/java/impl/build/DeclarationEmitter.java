package impl.build;

import generated.Splc;
import impl.ir.Type;

final class DeclarationEmitter {
    private final CodegenContext ctx;
    DeclarationEmitter(CodegenContext ctx) { this.ctx = ctx; }

    void struct(Splc.StructDefContext def) {
        String name = def.Identifier().getText();
        var fields = def.fieldDef().stream().map(Splc.FieldDefContext::variableDecl)
                .map(d -> new Type.Field(d.Identifier().getText(), ctx.declared(d))).toList();
        var type = new Type.Struct(name, fields);
        ctx.symbols.addStruct(type);
        ctx.module.addStruct(type);
    }

    void globalVar(Splc.GlobalVarDefContext def) {
        var d = def.variableDecl();
        String name = d.Identifier().getText();
        var type = ctx.declared(d);
        var global = ctx.module.addGlobal("spl.global." + name, type);
        ctx.symbols.define(name, type, global);
    }
}
