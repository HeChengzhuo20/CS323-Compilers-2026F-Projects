package impl;

import impl.analysis.*;
import impl.ir.*;
import impl.ir.IrInstruction.*;
import impl.llvm.LlvmPrinter;
import impl.opt.*;
import impl.opt.PassManager.Phase;
import impl.verify.IrVerifier;
import java.util.*;
import static impl.ir.IrValue.i1;
import static impl.ir.IrValue.i32;
import static impl.ir.Type.I32;

/** Run with the JDK source launcher after make build. No test dependency in the submission. */
public final class ArchitectureTest {
    private static final IrModule module = new IrModule();

    public static void main(String[] args) {
        diamond();
        loop();
        nestedLoops();
        unreachableLoopPredecessor();
        redirect();
        schedule();
        IrVerifier.check(module);
        if (args.length > 0 && args[0].equals("--emit-ir")) System.out.print(new LlvmPrinter().print(module));
        else System.out.println("Architecture checks passed");
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void expectFailure(Runnable action, String message) {
        try {
            action.run();
        } catch (IllegalStateException | IllegalArgumentException e) {
            if (e.getMessage().contains(message)) return;
            throw e;
        }
        throw new AssertionError("Expected " + message);
    }

    private static void diamond() {
        var f = module.addFunction("diamond", I32, List.of(), false);
        var entry = f.addBlock("entry");
        var left = f.addBlock("left");
        var right = f.addBlock("right");
        var join = f.addBlock("join");
        var dead = f.addBlock("dead");
        entry.setTerminator(new CondBr(i1(true), left, right));
        var x = f.fresh(I32);
        left.insert(0, new Binary(x, Op.ADD, i32(2), i32(3)));
        left.setTerminator(new Br(join));
        right.setTerminator(new Br(join));
        dead.setTerminator(new Br(join));
        join.setTerminator(new Ret(x));
        var dom = DominatorTree.ANALYSIS.analyze(f);
        check(dom.idom(join).orElseThrow() == entry && dom.idom(entry).isEmpty());
        check(dom.frontier(left).equals(Set.of(join)) && dom.frontier(dead).isEmpty());
        check(!dom.dominates(entry, dead) && !dom.dominates(left, join));
        check(dom.children(entry).size() == 3);
        expectFailure(() -> IrVerifier.check(module), "does not dominate");
        var y = f.fresh(I32);
        join.insertPhi(new Phi(y, List.of(new Incoming(x, left), new Incoming(x, right), new Incoming(i32(0), dead))));
        join.setTerminator(new Ret(y));
        expectFailure(() -> IrVerifier.check(module), "does not dominate");
        join.replace(0, new Phi(y, List.of(new Incoming(x, left), new Incoming(i32(1), right), new Incoming(i32(0), dead))));
        IrVerifier.check(module);
        check(CfgEditor.removeUnreachableBlocks(f) && !CfgEditor.removeUnreachableBlocks(f));
        var tail = CfgEditor.splitBlock(left, 0, "tail");
        IrVerifier.check(module);
        check(!CfgEditor.mergeBlocks(tail, join) && CfgEditor.mergeBlocks(left, tail));
        IrVerifier.check(module);
        CfgEditor.redirectEdge(entry, right, left, Map.of());
        check(entry.terminator() instanceof Br && CfgEditor.removeUnreachableBlocks(f));
        check(CfgEditor.simplifyPhi(join, 0));
        check(((Ret) join.terminator()).value() == x);
        IrVerifier.check(module);
    }

    private static void loop() {
        var f = module.addFunction("loop", I32, List.of(I32), false);
        var entry = f.addBlock("entry");
        var header = f.addBlock("header");
        var latch = f.addBlock("latch");
        var exit = f.addBlock("exit");
        var i = f.fresh(I32);
        var next = f.fresh(I32);
        entry.setTerminator(new Br(header));
        header.insertPhi(new Phi(i, List.of(new Incoming(f.parameters().get(0), entry), new Incoming(next, latch))));
        header.setTerminator(new CondBr(i1(false), latch, exit));
        latch.insert(0, new Binary(next, Op.ADD, i, i32(1)));
        latch.setTerminator(new Br(header));
        exit.setTerminator(new Ret(i));
        IrVerifier.check(module);
        var dom = DominatorTree.ANALYSIS.analyze(f);
        check(dom.frontier(header).equals(Set.of(header)) && dom.frontier(latch).equals(Set.of(header)));
        var info = new LoopInfo(dom).loops().get(0);
        check(info.blocks().equals(Set.of(header, latch)) && info.latches().equals(Set.of(latch)));
        check(info.preheader().orElseThrow() == entry && info.exits().equals(Set.of(exit)));
        var target = module.addFunction("copy", I32, List.of(), false);
        expectFailure(() -> IrCloner.cloneBody(f, target, List.of(i1(true))), "type mismatch");
        check(target.blocks().isEmpty());
        var copy = IrCloner.cloneBody(f, target, List.of(i32(7)));
        var phi = (Phi) copy.blocks().get(header).body().get(0);
        check(phi.result() != i && phi.incoming().get(0).value().equals(i32(7)));
        check(phi.incoming().get(1).equals(new Incoming(copy.value(next), copy.blocks().get(latch))));
        IrVerifier.check(module);
        var region = IrCloner.cloneRegion(List.of(latch));
        var clone = region.blocks().get(latch);
        check(clone.body().get(0).result() != next && clone.successors().equals(List.of(header)));
        CfgEditor.replacePhiPredecessor(header, latch, clone);
        header.replace(0, IrRewriter.rewrite(header.body().get(0), region::value));
        header.setTerminator(new CondBr(i1(false), clone, exit));
        check(CfgEditor.removeUnreachableBlocks(f));
        IrVerifier.check(module);
    }

    private static void nestedLoops() {
        var f = module.addFunction("nested", I32, List.of(), false);
        var entry = f.addBlock("entry");
        var outer = f.addBlock("outer");
        var inner = f.addBlock("inner");
        var latch = f.addBlock("latch");
        var exit = f.addBlock("exit");
        entry.setTerminator(new Br(outer));
        outer.setTerminator(new CondBr(i1(false), inner, exit));
        inner.setTerminator(new CondBr(i1(false), inner, latch));
        latch.setTerminator(new Br(outer));
        exit.setTerminator(new Ret(i32(0)));
        var loops = LoopInfo.ANALYSIS.analyze(f).loops();
        check(loops.size() == 2 && loops.get(0).blocks().equals(Set.of(inner)));
        check(loops.get(0).preheader().isEmpty() && loops.get(0).exits().equals(Set.of(latch)));
        check(loops.get(1).blocks().equals(Set.of(outer, inner, latch)));
        check(loops.get(1).preheader().orElseThrow() == entry);
    }

    private static void unreachableLoopPredecessor() {
        var f = module.addFunction("loop_with_dead_edge", I32, List.of(), false);
        var entry = f.addBlock("entry");
        var header = f.addBlock("header");
        var dead = f.addBlock("dead");
        var exit = f.addBlock("exit");
        var i = f.fresh(I32);
        entry.setTerminator(new Br(header));
        dead.setTerminator(new Br(header));
        var phi = new Phi(i, List.of(new Incoming(i32(1), entry), new Incoming(i, header),
                new Incoming(i32(2), dead)));
        header.insertPhi(phi);
        header.setTerminator(new CondBr(i1(false), header, exit));
        exit.setTerminator(new Ret(i));
        IrVerifier.check(module);

        // Analysis considers reachable paths but must preserve every physical phi input.
        var loop = LoopInfo.ANALYSIS.analyze(f).loops().get(0);
        check(loop.preheader().orElseThrow() == entry);
        check(loop.blocks().equals(Set.of(header)) && loop.latches().equals(Set.of(header)));
        check(f.blocks().contains(dead) && header.body().get(0).equals(phi));
        IrVerifier.check(module);

        check(CfgEditor.removeUnreachableBlocks(f));
        var dom = DominatorTree.ANALYSIS.analyze(f);
        check(dom.cfg().predecessors(header).size() == 2);
        check(new LoopInfo(dom).loops().get(0).preheader().orElseThrow() == entry);
        check(((Phi) header.body().get(0)).incoming().equals(phi.incoming().subList(0, 2)));
        IrVerifier.check(module);
    }

    private static void redirect() {
        var f = module.addFunction("redirect", I32, List.of(), false);
        var entry = f.addBlock("entry");
        var other = f.addBlock("other");
        var join = f.addBlock("join");
        var x = f.fresh(I32);
        entry.setTerminator(new CondBr(i1(true), other, join));
        other.setTerminator(new Ret(i32(2)));
        join.insertPhi(new Phi(x, List.of(new Incoming(i32(1), entry))));
        join.setTerminator(new Ret(x));
        expectFailure(() -> CfgEditor.redirectEdge(entry, other, join, Map.of(x, i32(2))), "Conflicting");
        expectFailure(() -> CfgEditor.redirectEdge(entry, join, other, Map.of()), "empty phi");
        var tail = CfgEditor.splitBlock(other, 0, "tail");
        expectFailure(() -> CfgEditor.redirectEdge(other, tail, join, Map.of()), "Missing");
        IrVerifier.check(module);
        CfgEditor.redirectEdge(other, tail, join, Map.of(x, i32(2)));
        check(CfgEditor.removeUnreachableBlocks(f));
        IrVerifier.check(module);
    }

    private static void schedule() {
        int[] calls = new int[3];
        Pass stable = m -> ++calls[0] < 3;
        Pass follow = m -> ++calls[1] > 0;
        Pass always = m -> ++calls[2] > 0;
        check(new PassManager(Phase.once(m -> false), Phase.afterChange(follow),
                Phase.repeat(6, stable), Phase.afterChange(follow), Phase.repeat(2, always)).run(module));
        check(Arrays.equals(calls, new int[]{3, 1, 2}));
        check(new PassManager(List.of(always)).run(module) && calls[2] == 3);
        check(!new PassManager(List.of()).run(module));
        expectFailure(() -> Phase.repeat(0, always), "positive");
        var invalid = new IrModule();
        Pass broken = m -> {
            m.addFunction("unfinished", I32, List.of(), false);
            return true;
        };
        expectFailure(() -> new PassManager(List.of(broken)).run(invalid), "Invalid IR after");
    }
}
