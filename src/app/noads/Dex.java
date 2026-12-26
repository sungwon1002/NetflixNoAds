package app.noads;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Just enough of a dex reader to find obfuscated classes by the names and types of their fields. */
final class Dex {
    private static final int IGET_OBJECT = 0x54;
    private final byte[] data;
    private final ByteBuffer in;
    private final int strings, stringsAt, typesAt, fields, fieldsAt, methodsAt, classes, classesAt;
    private int pos;

    Dex(byte[] data) {
        this.data = data;
        in = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        strings = in.getInt(56);
        stringsAt = in.getInt(60);
        typesAt = in.getInt(68);
        fields = in.getInt(80);
        fieldsAt = in.getInt(84);
        methodsAt = in.getInt(92);
        classes = in.getInt(96);
        classesAt = in.getInt(100);
    }

    /** Classes that have a field with each of these names. */
    List<String> classesWithFields(String... names) {
        Set<String> wanted = new HashSet<>(Arrays.asList(names));
        Set<Integer> ids = new HashSet<>();
        for (int i = 0; i < strings; i++) if (wanted.contains(string(i))) ids.add(i);
        List<String> found = new ArrayList<>();
        if (ids.size() < wanted.size()) return found;
        Map<Integer, Set<Integer>> perClass = new HashMap<>();
        for (int i = 0; i < fields; i++) {
            int name = in.getInt(fieldsAt + 8 * i + 4);
            if (!ids.contains(name)) continue;
            int owner = fieldOwner(i);
            if (!perClass.containsKey(owner)) perClass.put(owner, new HashSet<Integer>());
            perClass.get(owner).add(name);
        }
        for (Map.Entry<Integer, Set<Integer>> entry : perClass.entrySet()) {
            if (entry.getValue().size() == wanted.size()) found.add(type(entry.getKey()));
        }
        return found;
    }

    /** Obfuscated subclasses whose only field has this type. */
    List<String> eventsCarrying(String fieldType) {
        Map<Integer, Integer> count = new HashMap<>();
        Set<Integer> carriers = new HashSet<>();
        for (int i = 0; i < fields; i++) {
            int owner = fieldOwner(i);
            Integer old = count.get(owner);
            count.put(owner, old == null ? 1 : old + 1);
            if (type(in.getShort(fieldsAt + 8 * i + 2) & 0xffff).equals(fieldType)) carriers.add(owner);
        }
        List<String> found = new ArrayList<>();
        for (int i = 0; i < classes; i++) {
            int at = classesAt + 32 * i;
            int id = in.getInt(at), parent = in.getInt(at + 8);
            if (!carriers.contains(id) || count.get(id) != 1 || parent == -1) continue;
            if (!type(parent).equals("Ljava/lang/Object;") && !type(id).startsWith("Lcom/")) found.add(type(id));
        }
        return found;
    }

    /** "class#method" for every method outside the owner that reads its field of this type. */
    List<String> readers(String owner, String fieldType) {
        List<String> found = new ArrayList<>();
        int field = -1;
        for (int i = 0; i < fields; i++) {
            if (type(in.getShort(fieldsAt + 8 * i + 2) & 0xffff).equals(fieldType) && type(fieldOwner(i)).equals(owner)) field = i;
        }
        if (field < 0) return found;
        for (int i = 0; i < classes; i++) {
            int at = classesAt + 32 * i;
            String name = type(in.getInt(at));
            pos = in.getInt(at + 24);
            if (pos == 0 || name.equals(owner)) continue;
            int skip = uleb() + uleb(), direct = uleb(), virtual = uleb();
            for (int f = 0; f < skip; f++) { uleb(); uleb(); }
            for (int count : new int[] {direct, virtual}) {
                int method = 0;
                for (int m = 0; m < count; m++) {
                    method += uleb();
                    uleb();
                    int code = uleb();
                    if (code != 0 && reads(code, field)) found.add(name + "#" + string(in.getInt(methodsAt + 8 * method + 4)));
                }
            }
        }
        return found;
    }

    private boolean reads(int code, int field) {
        int units = in.getInt(code + 12);
        for (int i = 0; i + 1 < units; i++) {
            int at = code + 16 + 2 * i;
            if ((data[at] & 0xff) == IGET_OBJECT && (in.getShort(at + 2) & 0xffff) == field) return true;
        }
        return false;
    }

    private int fieldOwner(int i) { return in.getShort(fieldsAt + 8 * i) & 0xffff; }

    private String type(int i) { return string(in.getInt(typesAt + 4 * i)); }

    private String string(int i) {
        pos = in.getInt(stringsAt + 4 * i);
        uleb();
        int end = pos;
        while (data[end] != 0) end++;
        return new String(data, pos, end - pos, StandardCharsets.UTF_8);
    }

    private int uleb() {
        int value = 0;
        for (int shift = 0; ; shift += 7) {
            int next = data[pos++];
            value |= (next & 127) << shift;
            if (next >= 0) return value;
        }
    }
}
