package impl.analysis;

import impl.ir.IrBasicBlock;
import impl.ir.IrFunction;
import impl.ir.IrInstruction;
import impl.ir.IrRewriter;
import impl.ir.IrValue;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Per-function snapshot. Operand indices follow IrRewriter.operands(), including phi values. */
public final class DefUse {
    public static final Analysis<DefUse> ANALYSIS = DefUse::new;

    public record Definition(IrBasicBlock block, IrInstruction instruction) {}
    public record Use(IrBasicBlock block, IrInstruction instruction, int operandIndex) {}

    private final Map<IrValue.Local, Definition> definitions = new HashMap<>();
    private final Map<IrValue, List<Use>> uses = new HashMap<>();

    private DefUse(IrFunction f) {
        if (f.external()) throw new IllegalArgumentException("External function has no instructions");
        for (var block : f.blocks()) {
            for (var i : block.body()) index(block, i);
            index(block, block.terminator());
        }
        uses.replaceAll((key, entries) -> List.copyOf(entries));
    }

    private void index(IrBasicBlock block, IrInstruction i) {
        if (i.result() != null) definitions.put(i.result(), new Definition(block, i));
        var operands = IrRewriter.operands(i);
        for (int index = 0; index < operands.size(); index++) {
            uses.computeIfAbsent(operands.get(index), ignored -> new ArrayList<>())
                    .add(new Use(block, i, index));
        }
    }

    /** Parameters have no defining instruction. */
    public Optional<Definition> definition(IrValue.Local value) {
        return Optional.ofNullable(definitions.get(value));
    }

    public List<Use> uses(IrValue value) {
        return uses.getOrDefault(value, List.of());
    }
}
