package impl.llvm;

import impl.ir.IrBasicBlock;
import impl.ir.IrFunction;
import impl.ir.IrInstruction;
import impl.ir.IrInstruction.*;
import impl.ir.IrModule;
import impl.ir.IrValue;
import impl.ir.Type;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Read-only serialization. Names in the IR do not include LLVM sigils. */
public final class LlvmPrinter {
    public String print(IrModule module) {
        StringBuilder out = new StringBuilder();
        for (Type.Struct s : module.structs()) {
            String fields = s.fields().stream().map(f -> type(f.type())).collect(Collectors.joining(", "));
            out.append(type(s)).append(" = type { ").append(fields).append(" }\n");
        }
        for (IrValue.Global g : module.globals()) {
            out.append(operand(g)).append(" = global ").append(type(g.storageType()))
                    .append(" zeroinitializer\n");
        }
        for (IrFunction function : module.functions()) printFunction(out, function);
        return out.toString();
    }

    private void printFunction(StringBuilder out, IrFunction f) {
        String params = f.parameters().stream()
                .map(p -> f.external() ? type(p.type()) : typed(p))
                .collect(Collectors.joining(", "));
        out.append(f.external() ? "declare " : "define ").append(type(f.returnType()))
                .append(" @").append(f.name()).append('(').append(params).append(')');
        if (f.external()) {
            out.append('\n');
            return;
        }
        out.append(" {\n");
        for (IrBasicBlock block : f.blocks()) printBlock(out, block);
        out.append("}\n\n");
    }

    private void printBlock(StringBuilder out, IrBasicBlock block) {
        out.append(block.name()).append(":\n");
        for (IrInstruction insn : block.body()) {
            out.append("  ");
            if (insn.result() != null) out.append(operand(insn.result())).append(" = ");
            out.append(instruction(insn)).append('\n');
        }
        out.append("  ").append(instruction(block.terminator())).append('\n');
    }

    private String type(Type t) {
        if (t instanceof Type.Array a) return "[" + a.length() + " x " + type(a.element()) + "]";
        if (t instanceof Type.Struct s) return "%struct." + s.name();
        return mnemonic((Type.Scalar) t);
    }

    private static String mnemonic(Enum<?> tag) {
        return tag.name().toLowerCase(Locale.ROOT);
    }

    private String operand(IrValue v) {
        if (v instanceof IrValue.Local l) return "%" + l.name();
        if (v instanceof IrValue.IntConstant c) return Long.toString(c.value());
        if (v instanceof IrValue.Global g) return "@" + g.name();
        if (v instanceof IrValue.Zero) return "zeroinitializer";
        throw new IllegalArgumentException("Unsupported operand: " + v);
    }

    private String typed(IrValue value) {
        return type(value.type()) + " " + operand(value);
    }

    private String arguments(List<IrValue> args) {
        return args.stream().map(this::typed).collect(Collectors.joining(", "));
    }

    private String instruction(IrInstruction i) {
        if (i instanceof Alloca x) return "alloca " + type(x.allocatedType());
        if (i instanceof Load x) return "load " + type(x.result().type()) + ", " + typed(x.address());
        if (i instanceof Store x) return "store " + typed(x.value()) + ", " + typed(x.address());
        if (i instanceof Binary x) return mnemonic(x.op()) + " " + typed(x.left()) + ", " + operand(x.right());
        if (i instanceof Compare x)
            return "icmp " + mnemonic(x.pred()) + " " + typed(x.left()) + ", " + operand(x.right());
        if (i instanceof Cast x)
            return mnemonic(x.op()) + " " + typed(x.value()) + " to " + type(x.result().type());
        if (i instanceof Call x)
            return "call " + type(x.result().type()) + " @" + x.callee().name() + "(" + arguments(x.args()) + ")";
        if (i instanceof Gep x)
            return "getelementptr " + type(x.sourceType()) + ", " + typed(x.base()) + ", " + arguments(x.indices());
        if (i instanceof Phi x) {
            String incoming = x.incoming().stream()
                    .map(edge -> "[ " + operand(edge.value()) + ", %" + edge.from().name() + " ]")
                    .collect(Collectors.joining(", "));
            return "phi " + type(x.result().type()) + " " + incoming;
        }
        if (i instanceof Br x) return "br label %" + x.target().name();
        if (i instanceof CondBr x)
            return "br " + typed(x.condition()) + ", label %" + x.yes().name() + ", label %" + x.no().name();
        if (i instanceof Ret x) return "ret " + typed(x.value());
        throw new IllegalArgumentException("Unsupported instruction: " + i);
    }
}
