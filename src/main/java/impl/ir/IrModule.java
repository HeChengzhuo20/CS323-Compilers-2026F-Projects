package impl.ir;

import java.util.ArrayList;
import java.util.List;

public final class IrModule {
    private final List<Type.Struct> structs = new ArrayList<>();
    private final List<IrValue.Global> globals = new ArrayList<>();
    private final List<IrFunction> functions = new ArrayList<>();

    public List<Type.Struct> structs() { return List.copyOf(structs); }
    public List<IrValue.Global> globals() { return List.copyOf(globals); }
    public List<IrFunction> functions() { return List.copyOf(functions); }
    public void addStruct(Type.Struct type) { structs.add(type); }
    public IrValue.Global addGlobal(String name, Type storageType) {
        var g = new IrValue.Global(name, storageType);
        globals.add(g);
        return g;
    }
    public IrFunction addFunction(String name, Type ret, List<Type> params, boolean external) {
        var f = new IrFunction(name, ret, params, external);
        functions.add(f);
        return f;
    }
}
