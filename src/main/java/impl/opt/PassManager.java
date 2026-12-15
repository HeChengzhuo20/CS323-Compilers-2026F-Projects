package impl.opt;

import impl.ir.IrModule;
import impl.verify.IrVerifier;
import java.util.List;

/** Keep the scheduling policy here. Passes only report whether they modified the IR. */
public final class PassManager {
    public record Phase(List<Pass> passes, int maxRounds, boolean onlyAfterChange) {
        public Phase {
            passes = List.copyOf(passes);
            if (maxRounds < 1) throw new IllegalArgumentException("Expected a positive round limit");
        }

        public static Phase once(Pass... passes) { return repeat(1, passes); }
        public static Phase repeat(int limit, Pass... passes) {
            return new Phase(List.of(passes), limit, false);
        }
        /** Only run if the immediately preceding phase changed the module. */
        public static Phase afterChange(Pass... passes) {
            return new Phase(List.of(passes), 1, true);
        }
    }

    private final List<Phase> phases;

    public PassManager() {
        this(Phase.once(new Mem2Reg()),
             Phase.once(new Inline()),
             Phase.afterChange(new Mem2Reg()),
             Phase.repeat(6, new ConstantFold(), new ConstantPropagation(),
                          new SimplifyCFG(), new DeadCodeElimination()));
    }

    /** Preserve single-round execution for custom lists, including the empty baseline. */
    public PassManager(List<? extends Pass> passes) {
        this(new Phase(List.copyOf(passes), 1, false));
    }

    public PassManager(Phase... phases) {
        this.phases = List.of(phases);
    }

    public List<Phase> phases() { return phases; }
    public List<Pass> passes() {
        return phases.stream().flatMap(phase -> phase.passes().stream()).toList();
    }

    public boolean run(IrModule module) {
        IrVerifier.check(module);
        boolean changed = false;
        boolean previous = false;
        for (var phase : phases) {
            if (phase.onlyAfterChange() && !previous) continue;
            previous = runPhase(module, phase);
            changed |= previous;
        }
        return changed;
    }

    private static boolean runPhase(IrModule module, Phase phase) {
        boolean changed = false;
        for (int round = 0; round < phase.maxRounds(); round++) {
            boolean dirty = false;
            for (var pass : phase.passes()) {
                if (!pass.run(module)) continue;
                dirty = true;
                try {
                    IrVerifier.check(module);
                } catch (IllegalStateException e) {
                    throw new IllegalStateException("Invalid IR after " + pass.name()
                            + " (round " + (round + 1) + "): " + e.getMessage(), e);
                }
            }
            if (!dirty) break;
            changed = true;
        }
        return changed;
    }
}
