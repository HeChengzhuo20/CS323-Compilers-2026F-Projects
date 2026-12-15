package impl.ir;

import impl.ir.IrInstruction.Terminator;
import impl.ir.IrValue.Local;
import java.util.*;
import java.util.function.UnaryOperator;

/** Two-phase cloning within a module. Globals and callees are shared. */
public final class IrCloner {
    private IrCloner() {}

    public record Copy(Map<IrBasicBlock, IrBasicBlock> blocks, Map<Local, IrValue> values) {
        public Copy {
            blocks = Collections.unmodifiableMap(new LinkedHashMap<>(blocks));
            values = Map.copyOf(values);
        }

        public IrValue value(IrValue original) {
            return original instanceof Local l ? values.getOrDefault(l, l) : original;
        }
    }

    /** Copy a complete callee. The caller must connect the entry and handle all returns. */
    public static Copy cloneBody(IrFunction source, IrFunction target, List<? extends IrValue> args) {
        if (source.external() || args.size() != source.parameters().size())
            throw new IllegalArgumentException("Expected a definition and matching arguments");
        var bindings = new HashMap<Local, IrValue>();
        for (int i = 0; i < args.size(); i++) {
            var parameter = source.parameters().get(i);
            if (!parameter.type().equals(args.get(i).type()))
                throw new IllegalArgumentException("Argument type mismatch");
            bindings.put(parameter, args.get(i));
        }
        return copy(source.blocks(), target, bindings);
    }

    /**
     * Duplicate a region in its own function. References outside the region are preserved.
     * The caller must reconnect incoming edges and repair boundary phis before verification.
     */
    public static Copy cloneRegion(List<IrBasicBlock> region) {
        if (region.isEmpty()) throw new IllegalArgumentException("Empty region");
        return copy(region, region.get(0).parent(), new HashMap<>());
    }

    private static Copy copy(List<IrBasicBlock> region, IrFunction target, Map<Local, IrValue> values) {
        if (region.isEmpty() || target.external()) throw new IllegalArgumentException("Invalid clone");
        var source = region.get(0).parent();
        var members = new HashSet<>(source.blocks());
        for (var block : region) {
            if (!members.remove(block) || !block.isTerminated())
                throw new IllegalArgumentException("Duplicate, foreign or unfinished block");
        }
        // Allocate every name before reading operands: loop phis can refer to later blocks.
        var blocks = new LinkedHashMap<IrBasicBlock, IrBasicBlock>();
        for (var block : region) {
            blocks.put(block, target.addBlock("clone"));
            for (var i : block.body()) {
                if (i.result() != null) values.put(i.result(), target.fresh(i.result().type()));
            }
        }
        var result = new Copy(blocks, values);
        UnaryOperator<IrBasicBlock> label = b -> blocks.getOrDefault(b, b);
        UnaryOperator<Local> definition = l -> (Local) values.get(l);
        for (var block : region) {
            var dest = blocks.get(block);
            for (var i : block.body()) {
                dest.append(IrRewriter.remap(i, result::value, definition, label));
            }
            dest.setTerminator((Terminator) IrRewriter.remap(block.terminator(), result::value, definition, label));
        }
        return result;
    }
}
