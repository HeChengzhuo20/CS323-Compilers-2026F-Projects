package impl.build;

import generated.Splc;
import impl.ir.*;
import impl.ir.IrInstruction.*;
import static impl.ir.IrValue.i32;
import java.util.ArrayList;
import java.util.List;

final class ExpressionEmitter {
    record Address(Type type, IrValue pointer) {}
    private final CodegenContext ctx;
    ExpressionEmitter(CodegenContext ctx) { this.ctx = ctx; }

    IrValue value(Splc.ExpressionContext e) {
        var b = ctx.builder();
        if (e instanceof Splc.NumberExprContext n)
            return IrValue.decimalI32(n.getText());
        if (e instanceof Splc.ParenExprContext p) return value(p.expression());
        if (e instanceof Splc.CallExprContext c) return call(c);
        if (e instanceof Splc.VariableExprContext || e instanceof Splc.IndexExprContext
                || e instanceof Splc.MemberExprContext) {
            var a = address(e);
            return a.type() instanceof Type.Array ? a.pointer() : b.load(a.type(), a.pointer());
        }
        if (e instanceof Splc.AssignExprContext a) {
            var dst = address(a.expression(0));
            var rhs = value(a.expression(1));
            b.store(rhs, dst.pointer());
            return rhs;
        }
        if (e instanceof Splc.UnaryExprContext u) {
            var v = value(u.expression());
            return switch (u.op.getText()) {
                case "+" -> v;
                case "-" -> b.binary(Op.SUB, i32(0), v);
                case "!" -> b.cast(CastOp.ZEXT, b.icmp(Pred.EQ, v, i32(0)), Type.I32);
                default -> throw new IllegalArgumentException(u.getText());
            };
        }
        if (e instanceof Splc.PowExprContext p)
            return b.call(ctx.pow, List.of(value(p.expression(0)), value(p.expression(1))));
        if (e instanceof Splc.AddSubExprContext a)
            return b.binary(a.PLUS() != null ? Op.ADD : Op.SUB, value(a.expression(0)), value(a.expression(1)));
        if (e instanceof Splc.MulDivModExprContext m) {
            var op = m.MUL() != null ? Op.MUL : m.DIV() != null ? Op.SDIV : Op.SREM;
            return b.binary(op, value(m.expression(0)), value(m.expression(1)));
        }
        if (e instanceof Splc.RelationExprContext || e instanceof Splc.EqNeqExprContext)
            return b.cast(CastOp.ZEXT, comparison(e), Type.I32);
        if (e instanceof Splc.AndExprContext || e instanceof Splc.OrExprContext) return logicalValue(e);
        throw new IllegalArgumentException(e.getText());
    }

    private IrValue call(Splc.CallExprContext c) {
        var callee = ctx.symbols.function(c.Identifier().getText()).target();
        var args = new ArrayList<IrValue>();
        if (c.argumentList() != null) {
            for (var arg : c.argumentList().expression()) args.add(value(arg));
        }
        return ctx.builder().call(callee, args);
    }

    // Route all true/false exits through two explicit predecessors of the value phi.
    private IrValue logicalValue(Splc.ExpressionContext e) {
        var b = ctx.builder();
        var yes = b.newBlock("logic.true");
        var no = b.newBlock("logic.false");
        var end = b.newBlock("logic.end");
        condition(e, yes, no);
        b.start(yes);
        b.br(end);
        b.start(no);
        b.br(end);
        b.start(end);
        return b.phi(Type.I32, new Incoming(i32(1), yes), new Incoming(i32(0), no));
    }

    private IrValue comparison(Splc.ExpressionContext e) {
        if (e instanceof Splc.EqNeqExprContext eq)
            return ctx.builder().icmp(eq.EQ() != null ? Pred.EQ : Pred.NE,
                    value(eq.expression(0)), value(eq.expression(1)));
        var r = (Splc.RelationExprContext) e;
        var pred = switch (r.op.getText()) {
            case "<" -> Pred.SLT;
            case "<=" -> Pred.SLE;
            case ">" -> Pred.SGT;
            case ">=" -> Pred.SGE;
            default -> throw new IllegalArgumentException(r.getText());
        };
        return ctx.builder().icmp(pred, value(r.expression(0)), value(r.expression(1)));
    }

    Address address(Splc.ExpressionContext e) {
        var b = ctx.builder();
        if (e instanceof Splc.ParenExprContext p) return address(p.expression());
        if (e instanceof Splc.VariableExprContext v) {
            var x = ctx.symbols.resolve(v.Identifier().getText());
            return new Address(x.type(), x.address());
        }
        if (e instanceof Splc.IndexExprContext i) {
            var base = address(i.expression(0));
            if (!(base.type() instanceof Type.Array array))
                throw new IllegalArgumentException("Expected an array for indexing");
            var index = value(i.expression(1));
            return new Address(array.element(), b.gep(array, base.pointer(), i32(0), index));
        }
        if (e instanceof Splc.MemberExprContext m) {
            var base = address(m.expression());
            if (!(base.type() instanceof Type.Struct struct))
                throw new IllegalArgumentException("Expected a struct for field access");
            int field = struct.fieldIndex(m.Identifier().getText());
            return new Address(struct.fields().get(field).type(),
                    b.gep(struct, base.pointer(), i32(0), i32(field)));
        }
        // A struct returned by a call or an assignment can be read through a temporary.
        var aggregate = value(e);
        if (!(aggregate.type() instanceof Type.Struct)) throw new IllegalArgumentException(e.getText());
        var slot = b.allocaInEntry(aggregate.type());
        b.store(aggregate, slot);
        return new Address(aggregate.type(), slot);
    }

    void condition(Splc.ExpressionContext e, IrBasicBlock yes, IrBasicBlock no) {
        var b = ctx.builder();
        if (e instanceof Splc.AndExprContext a) {
            var rhs = b.newBlock("and.rhs");
            condition(a.expression(0), rhs, no);
            b.start(rhs);
            condition(a.expression(1), yes, no);
        } else if (e instanceof Splc.OrExprContext o) {
            var rhs = b.newBlock("or.rhs");
            condition(o.expression(0), yes, rhs);
            b.start(rhs);
            condition(o.expression(1), yes, no);
        } else if (e instanceof Splc.ParenExprContext p) {
            condition(p.expression(), yes, no);
        } else if (e instanceof Splc.UnaryExprContext u && u.NOT() != null) {
            condition(u.expression(), no, yes);
        } else if (e instanceof Splc.RelationExprContext || e instanceof Splc.EqNeqExprContext) {
            b.condBr(comparison(e), yes, no);
        } else {
            b.condBr(b.icmp(Pred.NE, value(e), i32(0)), yes, no);
        }
    }
}
