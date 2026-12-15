package impl.verify;

import impl.analysis.ControlFlowGraph;
import impl.analysis.DominatorTree;
import impl.ir.*;
import impl.ir.IrInstruction.*;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Structural, type and SSA dominance checks at pass boundaries. */
public final class IrVerifier {
    private IrVerifier() {}

    public static void check(IrModule module) {
        var names = new HashSet<String>();
        var functions = new HashSet<>(module.functions());
        var globals = new HashSet<>(module.globals());
        for (var g : module.globals()) require(names.add(g.name()), "Duplicate global " + g.name());
        for (var f : module.functions()) {
            require(names.add(f.name()), "Duplicate function " + f.name());
            if (f.external()) {
                require(f.blocks().isEmpty(), "External has body");
                continue;
            }
            try {
                checkFunction(f, functions, globals);
            } catch (IllegalStateException ex) {
                throw new IllegalStateException(f.name() + ": " + ex.getMessage(), ex);
            }
        }
    }

    private record Definition(IrBasicBlock block, int position) {}

    private static void checkFunction(IrFunction f, Set<IrFunction> functions, Set<IrValue.Global> globals) {
        var blocks = f.blocks();
        require(!blocks.isEmpty(), "Missing body");
        var names = new HashSet<String>();
        var defs = new HashMap<IrValue.Local, Definition>();
        for (var p : f.parameters()) {
            require(names.add(p.name()), "Duplicate parameter " + p.name());
            defs.put(p, new Definition(f.entry(), -1));
        }
        for (var b : blocks) {
            require(b.parent() == f && names.add(b.name()), "Invalid block " + b.name());
            require(b.isTerminated(), "Missing terminator in " + b.name());
            int index = 0;
            for (var i : b.body()) {
                if (i.result() != null) {
                    require(names.add(i.result().name()), "Duplicate local " + i.result().name());
                    defs.put(i.result(), new Definition(b, index));
                }
                index++;
            }
        }
        var cfg = ControlFlowGraph.ANALYSIS.analyze(f);
        var dom = new DominatorTree(cfg);
        for (var b : blocks) {
            var preds = new HashSet<>(cfg.predecessors(b));
            int position = 0;
            boolean pastPhi = false;
            for (var i : b.body()) {
                if (i instanceof Phi phi) {
                    require(!pastPhi && !phi.incoming().isEmpty(), "Bad phi position or count");
                    checkPhi(phi, preds, defs, globals, dom);
                } else {
                    pastPhi = true;
                    checkTypes(i, functions);
                    for (var v : IrRewriter.operands(i)) checkUse(v, b, position, defs, globals, dom);
                }
                position++;
            }
            var term = b.terminator();
            if (term instanceof CondBr br) require(br.condition().type() == Type.I1, "Expected i1");
            if (term instanceof Ret ret) require(ret.value().type().equals(f.returnType()), "Wrong return type");
            for (var v : IrRewriter.operands(term)) checkUse(v, b, position, defs, globals, dom);
        }
    }

    private static void checkPhi(Phi phi, Set<IrBasicBlock> preds,
                                 Map<IrValue.Local, Definition> defs, Set<IrValue.Global> globals,
                                 DominatorTree dom) {
        var seen = new HashSet<IrBasicBlock>();
        for (var in : phi.incoming()) {
            require(in.value().type().equals(phi.result().type()), "Phi type mismatch");
            require(preds.contains(in.from()) && seen.add(in.from()), "Phi predecessors do not match CFG");
            // Phi operands are used on the incoming edges, including loop back edges.
            checkUse(in.value(), in.from(), in.from().body().size(), defs, globals, dom);
        }
        require(seen.equals(preds), "Phi predecessors do not match CFG");
    }

    private static void checkUse(IrValue v, IrBasicBlock block, int position,
                                 Map<IrValue.Local, Definition> defs, Set<IrValue.Global> globals,
                                 DominatorTree dom) {
        if (v instanceof IrValue.Local local) {
            var def = defs.get(local);
            require(def != null, "Undefined local " + local.name());
            if (def.block() == block) {
                require(def.position() < position, "Use before definition: " + local.name());
            } else if (dom.cfg().isReachable(block)) {
                require(dom.dominates(def.block(), block),
                        local.name() + " from " + def.block().name() + " does not dominate " + block.name());
            }
        } else if (v instanceof IrValue.Global global) {
            require(globals.contains(global), "Unknown global " + global.name());
        }
    }

    private static void checkGep(Gep gep) {
        require(gep.base().type() == Type.PTR && gep.result().type() == Type.PTR, "Invalid GEP address");
        require(!gep.indices().isEmpty(), "Missing GEP index");
        Type type = gep.sourceType();
        for (int i = 0; i < gep.indices().size(); i++) {
            var index = gep.indices().get(i);
            require(index.type() == Type.I32, "Expected i32 GEP index");
            if (i == 0) continue; // The first index steps over objects of sourceType.
            if (type instanceof Type.Array array) {
                type = array.element();
            } else if (type instanceof Type.Struct struct && index instanceof IrValue.IntConstant field) {
                require(field.value() >= 0 && field.value() < struct.fields().size(), "Invalid field index");
                type = struct.fields().get((int) field.value()).type();
            } else {
                throw new IllegalStateException("Invalid aggregate index");
            }
        }
    }

    private static int width(Type type) {
        if (type == Type.I1) return 1;
        if (type == Type.I32) return 32;
        if (type == Type.I64) return 64;
        throw new IllegalStateException("Expected integer type");
    }

    private static void checkTypes(IrInstruction i, Set<IrFunction> functions) {
        if (i instanceof Alloca a) {
            require(a.result().type() == Type.PTR, "Alloca must return ptr");
        } else if (i instanceof Load l) {
            require(l.address().type() == Type.PTR, "Load needs ptr");
        } else if (i instanceof Store s) {
            require(s.address().type() == Type.PTR, "Store needs ptr");
        } else if (i instanceof Binary b) {
            width(b.left().type());
            require(b.left().type() == b.right().type() && b.result().type() == b.left().type(),
                    "Binary operands and result must agree");
        } else if (i instanceof Compare c) {
            width(c.left().type());
            require(c.left().type() == c.right().type() && c.result().type() == Type.I1, "Invalid comparison");
        } else if (i instanceof Cast c) {
            int from = width(c.value().type()), to = width(c.result().type());
            require(c.op() == CastOp.TRUNC ? from > to : from < to, "Invalid cast width");
        } else if (i instanceof Gep g) {
            checkGep(g);
        } else if (i instanceof Call c) {
            require(functions.contains(c.callee()), "Unknown callee");
            var params = c.callee().parameters();
            require(c.result().type().equals(c.callee().returnType()), "Call result type mismatch");
            require(params.size() == c.args().size(), "Wrong argument count");
            for (int k = 0; k < params.size(); k++)
                require(params.get(k).type().equals(c.args().get(k).type()), "Argument type mismatch");
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
