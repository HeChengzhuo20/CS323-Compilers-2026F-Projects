package impl.ir;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class IrFunction {
    private static final Pattern LABEL = Pattern.compile("[a-zA-Z_.$][a-zA-Z0-9_.$-]*");

    private final String name;
    private final Type returnType;
    private final List<IrValue.Local> parameters;
    private final List<IrBasicBlock> blocks = new ArrayList<>();
    private final boolean external;
    private int nextLocal, nextBlock;

    IrFunction(String name, Type ret, List<Type> paramTypes, boolean external) {
        this.name = name;
        this.returnType = ret;
        this.external = external;
        parameters = paramTypes.stream().map(this::fresh).toList();
    }

    public String name() { return name; }
    public Type returnType() { return returnType; }
    public boolean external() { return external; }
    public List<IrValue.Local> parameters() { return parameters; }
    public List<IrBasicBlock> blocks() { return List.copyOf(blocks); }
    public IrBasicBlock entry() { return blocks.get(0); }
    public IrValue.Local fresh(Type type) { return new IrValue.Local(type, "v" + nextLocal++); }
    public IrBasicBlock addBlock(String hint) {
        if (external) throw new IllegalStateException("External function");
        if (!LABEL.matcher(hint).matches())
            throw new IllegalArgumentException("Invalid block name: " + hint);
        var block = new IrBasicBlock(this, hint + "." + nextBlock++);
        blocks.add(block);
        return block;
    }
    // Caller must repair branches and phi edges before running the verifier.
    public void removeBlock(IrBasicBlock block) {
        if (block == entry() || !blocks.remove(block))
            throw new IllegalArgumentException("Invalid block removal");
    }
}
