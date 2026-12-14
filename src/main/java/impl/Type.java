package impl;

import java.util.ArrayList;
import java.util.List;

interface Type {
    String llvm();
}

final class IntType implements Type {
    static final IntType INSTANCE = new IntType();

    private IntType() {
    }

    @Override
    public String llvm() {
        return "i32";
    }
}

final class ArrayType implements Type {
    private final Type element;
    private final int length;

    ArrayType(Type element, int length) {
        this.element = element;
        this.length = length;
    }

    Type element() {
        return element;
    }

    int length() {
        return length;
    }

    @Override
    public String llvm() {
        return "[" + length + " x " + element.llvm() + "]";
    }
}

final class StructType implements Type {
    record Field(String name, Type type) {
    }

    private final String name;
    private final List<Field> fields = new ArrayList<>();

    StructType(String name) {
        this.name = name;
    }

    String name() {
        return name;
    }

    void addField(String fieldName, Type type) {
        fields.add(new Field(fieldName, type));
    }

    List<Field> fields() {
        return fields;
    }

    int fieldIndex(String name) {
        for (int i = 0; i < fields.size(); i++) {
            if (fields.get(i).name().equals(name)) {
                return i;
            }
        }
        return -1;
    }

    Type fieldType(String name) {
        for (Field field : fields) {
            if (field.name().equals(name)) {
                return field.type();
            }
        }
        return null;
    }

    @Override
    public String llvm() {
        return "%struct." + name;
    }

    String definition() {
        StringBuilder text = new StringBuilder("%struct.")
                .append(name)
                .append(" = type { ");
        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                text.append(", ");
            }
            text.append(fields.get(i).type().llvm());
        }
        return text.append(" }").toString();
    }
}