package impl;

import java.util.List;
import java.util.StringJoiner;

import generated.Splc;

final class ExpressionEmitter {
    record Value(Type type, String operand) {
    }

    record Address(Type type, String pointer) {
    }

    private final IRGenerateContext ctx;

    ExpressionEmitter(IRGenerateContext ctx) {
        this.ctx = ctx;
    }


    Value value(Splc.ExpressionContext expression) {

        if (expression instanceof Splc.NumberExprContext number) {
            return new Value(IntType.INSTANCE, number.getText());
        }

        if(expression instanceof Splc.CallExprContext call) {

            String tempname = ctx.fresh(call.Identifier().getText());
            FuncInfo funcInfo = ctx.resolveFunction(call.Identifier().getText());
            String funcName = funcInfo.name();
            Type returnType = funcInfo.returnType();
            List<Type> params = funcInfo.parameterTypes();
            StringJoiner args = new StringJoiner(", ");
            if (call.argumentList() != null) {
                int numArgs = call.argumentList().expression().size();
                for (int i = 0; i < numArgs; i++) {
                    Splc.ExpressionContext argExpr = call.argumentList().expression(i);
                    Value argValue = value(argExpr);
                    Type argType = params.get(i);
                    String argOperand = argValue.operand();
                    args.add((argType instanceof ArrayType ? "ptr" : argType.llvm()) + " " + argOperand);
                }
            }
            ctx.emit(tempname + " = call " + returnType.llvm() + " @" + funcName + "(" + args + ")");

            return new Value(returnType, tempname);
        }

        if (expression instanceof Splc.VariableExprContext variable) {
            String name = variable.Identifier().getText();
            VarBinding binding = ctx.currentScope().resolve(name);
            if (binding == null) {
                throw new RuntimeException("Undefined variable: " + name);
            }
            Type type = binding.type();
            String operand = binding.address();
            if (type instanceof ArrayType) {
                return new Value(type, operand);
            } else {
                String tempname = ctx.fresh(name);
                ctx.emit(tempname + " = load " + type.llvm() + ", ptr " + operand);
                return new Value(type, tempname);
            }

        }

        if (expression instanceof Splc.ParenExprContext paren) {
            return value(paren.expression());
        }

        if (expression instanceof Splc.IndexExprContext || expression instanceof Splc.MemberExprContext) {
            Address source = address(expression);
            Type type = source.type();
            if (type instanceof ArrayType) {
                return new Value(type, source.pointer());
            }
            String tempname = ctx.fresh("load");
            ctx.emit(tempname + " = load " + type.llvm() + ", ptr " + source.pointer());
            return new Value(type, tempname);
        }

        if (expression instanceof Splc.PowExprContext pow) {
            Value leftValue = value(pow.expression(0));
            Value rightValue = value(pow.expression(1));

            String tempname = ctx.fresh("pow");
            ctx.emit(tempname + " = call i32 @__spl_pow(i32 " + leftValue.operand() + ", i32 " + rightValue.operand() + ")");
            return new Value(IntType.INSTANCE, tempname);

        }

        if (expression instanceof Splc.UnaryExprContext unary) {
            Value operandValue = value(unary.expression());

            String tempname = ctx.fresh("unary");

            switch (unary.op.getText()) {
                case "+":
                    return operandValue;

                case "-":
                    ctx.emit(tempname + " = sub i32 0, "
                            + operandValue.operand());
                    break;

                case "!":
                    String cmp = ctx.fresh("cmp");

                    ctx.emit(cmp + " = icmp eq i32 "
                            + operandValue.operand() + ", 0");

                    ctx.emit(tempname + " = zext i1 " + cmp + " to i32");
                    break;

                default:
                    throw new IllegalArgumentException("Unknown unary operator");
            }

            return new Value(IntType.INSTANCE, tempname);
        }

        if (expression instanceof Splc.MulDivModExprContext mulDivMod) {
            Value leftValue = value(mulDivMod.expression(0));
            Value rightValue = value(mulDivMod.expression(1));

            String op = switch (mulDivMod.getChild(1).getText()) {
                case "*" -> "mul";
                case "/" -> "sdiv";
                case "%" -> "srem";
                default -> throw new IllegalArgumentException("Unknown operator");
            };

            String tempname = ctx.fresh("muldivmod");

            ctx.emit(tempname + " = " + op
                    + " " + leftValue.type().llvm()
                    + " " + leftValue.operand()
                    + ", " + rightValue.operand());

            return new Value(leftValue.type(), tempname);
        }

        if (expression instanceof Splc.AddSubExprContext addSub) {
            Value leftValue = value(addSub.expression(0));
            Value rightValue = value(addSub.expression(1));

            String op = switch (addSub.op.getText()) {
                case "+" -> "add";
                case "-" -> "sub";
                default -> throw new IllegalArgumentException("Unknown operator");
            };

            String tempname = ctx.fresh("addsub");

            ctx.emit(tempname + " = " + op
                    + " " + leftValue.type().llvm()
                    + " " + leftValue.operand()
                    + ", " + rightValue.operand());

            return new Value(leftValue.type(), tempname);
        }

        if (expression instanceof Splc.RelationExprContext relation) {
            Value leftValue = value(relation.expression(0));
            Value rightValue = value(relation.expression(1));

            String op = switch (relation.op.getText()) {
                case "<"  -> "slt";
                case "<=" -> "sle";
                case ">"  -> "sgt";
                case ">=" -> "sge";
                default -> throw new IllegalArgumentException("Unknown operator");
            };

            String cmp = ctx.fresh("cmp");
            String tempname = ctx.fresh("relation");

            ctx.emit(cmp + " = icmp " + op
                    + " " + leftValue.type().llvm()
                    + " " + leftValue.operand()
                    + ", " + rightValue.operand());

            ctx.emit(tempname + " = zext i1 " + cmp + " to i32");

            return new Value(IntType.INSTANCE, tempname);
        }

        if (expression instanceof Splc.EqNeqExprContext equality) {
            Value leftValue = value(equality.expression(0));
            Value rightValue = value(equality.expression(1));
            String cmp = ctx.fresh("cmp");
            String op = equality.EQ() != null ? "eq" : "ne";
            ctx.emit(cmp + " = icmp " + op + " i32 " + leftValue.operand() + ", " + rightValue.operand());
            String tempname = ctx.fresh("equality");
            ctx.emit(tempname + " = zext i1 " + cmp + " to i32");
            return new Value(IntType.INSTANCE, tempname);
        }

        if (expression instanceof Splc.AssignExprContext assign) {
            Address target = address(assign.expression(0));
            Value result = value(assign.expression(1));
            ctx.emit("store " + target.type().llvm() + " " + result.operand() + ", ptr " + target.pointer());
            return result;
        }

        if (expression instanceof Splc.AndExprContext || expression instanceof Splc.OrExprContext) {
            String yes = ctx.freshLabel("logic.true");
            String no = ctx.freshLabel("logic.false");
            String end = ctx.freshLabel("logic.end");
            condition(expression, yes, no);
            ctx.startBasicBlock(yes);
            ctx.emitTerminator("br label %" + end);
            ctx.startBasicBlock(no);
            ctx.emitTerminator("br label %" + end);
            ctx.startBasicBlock(end);
            String result = ctx.fresh("logic");
            ctx.emit(result + " = phi i32 [ 1, %" + yes + " ], [ 0, %" + no + " ]");
            return new Value(IntType.INSTANCE, result);
        }
        throw new IllegalArgumentException("Unsupported expression: " + expression.getText());
    }

    Address address(Splc.ExpressionContext expression) {
        if (expression instanceof Splc.ParenExprContext paren) {
            return address(paren.expression());
        }
        if (expression instanceof Splc.VariableExprContext variable) {
            VarBinding binding = ctx.currentScope().resolve(variable.Identifier().getText());
            return new Address(binding.type(), binding.address());
        }
        if (expression instanceof Splc.IndexExprContext index) {
            Address arrayAddress = address(index.expression(0));
            Value indexValue = value(index.expression(1));
            if (!(arrayAddress.type() instanceof ArrayType arrayType)) {
                throw new IllegalArgumentException("Expected an array type for indexing");
            }
            String tempname = ctx.fresh("index");
            ctx.emit(tempname + " = getelementptr " + arrayType.llvm() + ", ptr "
                    + arrayAddress.pointer() + ", i32 0, i32 " + indexValue.operand());
            return new Address(arrayType.element(), tempname);
        }
        if (expression instanceof Splc.MemberExprContext member) {
            Address structAddress = address(member.expression());
            if (!(structAddress.type() instanceof StructType structType)) {
                throw new IllegalArgumentException("Expected a struct type for member access");
            }
            String memberName = member.Identifier().getText();
            String tempname = ctx.fresh("member");
            ctx.emit(tempname + " = getelementptr " + structType.llvm() + ", ptr "
                    + structAddress.pointer() + ", i32 0, i32 " + structType.fieldIndex(memberName));
            return new Address(structType.fieldType(memberName), tempname);
        }
        // A struct-valued call or assignment can be the base of a field read.
        Value aggregate = value(expression);
        if (!(aggregate.type() instanceof StructType)) {
            throw new IllegalArgumentException("Expected an address: " + expression.getText());
        }
        String slot = ctx.fresh("struct.tmp");
        ctx.emitAlloca(slot + " = alloca " + aggregate.type().llvm());
        ctx.emit("store " + aggregate.type().llvm() + " " + aggregate.operand() + ", ptr " + slot);
        return new Address(aggregate.type(), slot);
    }

    Void condition(Splc.ExpressionContext expression, String trueLabel, String falseLabel) {
        if (expression instanceof Splc.AndExprContext andExpr) {
            String rhs = ctx.freshLabel("and.rhs");
            condition(andExpr.expression(0), rhs, falseLabel);
            ctx.startBasicBlock(rhs);
            condition(andExpr.expression(1), trueLabel, falseLabel);
        } else if (expression instanceof Splc.OrExprContext orExpr) {
            String rhs = ctx.freshLabel("or.rhs");
            condition(orExpr.expression(0), trueLabel, rhs);
            ctx.startBasicBlock(rhs);
            condition(orExpr.expression(1), trueLabel, falseLabel);
        } else if (expression instanceof Splc.ParenExprContext paren) {
            condition(paren.expression(), trueLabel, falseLabel);
        } else if (expression instanceof Splc.UnaryExprContext unary && unary.NOT() != null) {
            condition(unary.expression(), falseLabel, trueLabel);
        } else {
            Value operand = value(expression);
            String cmp = ctx.fresh("cmp");
            ctx.emit(cmp + " = icmp ne i32 " + operand.operand() + ", 0");
            ctx.emitTerminator("br i1 " + cmp + ", label %" + trueLabel + ", label %" + falseLabel);
        }
        return null;
    }
}
