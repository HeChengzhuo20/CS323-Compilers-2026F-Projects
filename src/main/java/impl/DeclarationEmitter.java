package impl;

import generated.Splc;

final class DeclarationEmitter {
    private final IRGenerateContext ctx;

    DeclarationEmitter(IRGenerateContext ctx) {
        this.ctx = ctx;
    }

    void struct(Splc.StructDefContext definition) {
        String name = definition.Identifier().getText();
        StructType type = new StructType(name);
        for (Splc.FieldDefContext field : definition.fieldDef()) {
            Splc.VariableDeclContext declaration = field.variableDecl();
            type.addField(
                    declaration.Identifier().getText(),
                    ctx.resolveDeclaredType(declaration));
        }
        ctx.registerStruct(name, type);
        ctx.emitModule(type.definition());
    }

    void globalVar(Splc.GlobalVarDefContext definition) {
        Splc.VariableDeclContext declaration = definition.variableDecl();
        String name = declaration.Identifier().getText();
        Type type = ctx.resolveDeclaredType(declaration);
        String address = "@spl.global." + name;
        ctx.emitModule(address + " = global " + type.llvm() + " zeroinitializer");
        ctx.defineGlobal(name, new VarBinding(type, address));
    }
}
