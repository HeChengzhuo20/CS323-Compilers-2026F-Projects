package impl.ir;

public sealed interface IrValue {
    Type type();

    // Locals use object identity. Two functions can both have a local named v0.
    final class Local implements IrValue {
        private final Type type;
        private final String name;
        Local(Type type, String name) { this.type = type; this.name = name; }
        public Type type() { return type; }
        public String name() { return name; }
    }

    record IntConstant(Type type, long value) implements IrValue {
        public IntConstant {
            if (type == Type.I32) value = (int) value;
            else if (type == Type.I1) {
                if (value != 0 && value != 1) throw new IllegalArgumentException("Expected boolean");
            } else if (type != Type.I64) throw new IllegalArgumentException("Expected integer type");
        }
    }
    record Zero(Type type) implements IrValue {}
    record Global(String name, Type storageType) implements IrValue {
        public Type type() { return Type.PTR; }
    }

    /** SPL decimal tokens are unsigned text. As in LLVM i32, keep the low 32 bits. */
    static IntConstant decimalI32(String digits) {
        if (digits.isEmpty()) throw new IllegalArgumentException("Empty integer literal");
        int value = 0;
        for (int i = 0; i < digits.length(); i++) {
            int digit = digits.charAt(i) - '0';
            if (digit < 0 || digit > 9) throw new IllegalArgumentException("Invalid decimal digit");
            value = value * 10 + digit;
        }
        return i32(value);
    }

    static IntConstant i1(boolean b) { return new IntConstant(Type.I1, b ? 1 : 0); }
    static IntConstant i32(int n) { return new IntConstant(Type.I32, n); }
    static IntConstant i64(long n) { return new IntConstant(Type.I64, n); }
    static IrValue zero(Type type) { return type == Type.I32 ? i32(0) : new Zero(type); }
}
