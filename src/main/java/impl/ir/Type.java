package impl.ir;

import java.util.List;

public sealed interface Type {
    enum Scalar implements Type { I1, I32, I64, PTR }
    Type I1 = Scalar.I1, I32 = Scalar.I32, I64 = Scalar.I64, PTR = Scalar.PTR;

    record Array(Type element, int length) implements Type {}
    record Field(String name, Type type) {}
    record Struct(String name, List<Field> fields) implements Type {
        public Struct { fields = List.copyOf(fields); }
        public int fieldIndex(String field) {
            for (int i = 0; i < fields.size(); i++)
                if (fields.get(i).name().equals(field)) return i;
            throw new IllegalArgumentException("No such field: " + field);
        }
    }

    static Type parameter(Type source) {
        return source instanceof Array ? PTR : source;
    }
}
