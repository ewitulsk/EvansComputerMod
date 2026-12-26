package com.example.evanscomputermod.compat.computercraft;

//? if <=1.21.1 {
import com.example.evanscomputermod.api.peripheral.PeripheralException;
import com.example.evanscomputermod.api.peripheral.PeripheralResults;
import dan200.computercraft.api.lua.IDynamicLuaObject;
import dan200.computercraft.api.lua.ILuaFunction;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Array;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Values between our programs and ComputerCraft peripherals. CC has Lua's
 * types: every number is a double, a table is a map (a list has the keys
 * 1.0 to n), and binary data is a string with one char per byte.
 */
final class CcValues {
    private static final int MAX_DEPTH = 32;

    private CcValues() {
    }

    /** One of our values as CC hands arguments and event parameters to peripherals. */
    @Nullable
    static Object toCc(@Nullable Object v) {
        if (v instanceof Number n) return n.doubleValue();
        if (v instanceof byte[] b) return new String(b, StandardCharsets.ISO_8859_1);
        if (v instanceof List<?> list) {
            Map<Object, Object> table = new HashMap<>();
            for (int i = 0; i < list.size(); i++) {
                Object item = toCc(list.get(i));
                if (item != null) table.put((double) (i + 1), item);
            }
            return table;
        }
        if (v instanceof Map<?, ?> map) {
            Map<Object, Object> table = new HashMap<>();
            map.forEach((k, item) -> {
                Object key = toCc(k), value = toCc(item);
                if (key != null && value != null) table.put(key, value);
            });
            return table;
        }
        return v;
    }

    static List<Object> toCc(Object[] values) {
        List<Object> out = new ArrayList<>(values.length);
        for (Object v : values) out.add(toCc(v));
        return out;
    }

    /** What a CC method returned (none, one or several values), as one of our methods returns it. */
    @Nullable
    static Object results(Object @Nullable [] values) throws PeripheralException {
        if (values == null) return null;
        Object[] out = new Object[values.length];
        for (int i = 0; i < values.length; i++) out[i] = fromCc(values[i], 0);
        return PeripheralResults.of(out);
    }

    /**
     * A CC value as one of ours. Tables stay maps, with whole-number keys as
     * integers. What CC itself can't pass to Lua is null, as it is there.
     */
    @Nullable
    static Object fromCc(@Nullable Object v, int depth) throws PeripheralException {
        if (depth > MAX_DEPTH) throw new PeripheralException("the result is nested too deeply");
        if (v == null || v instanceof Boolean || v instanceof String || v instanceof byte[]) return v;
        if (v instanceof Number) return v;
        if (v instanceof ByteBuffer buffer) {
            ByteBuffer b = buffer.duplicate();
            byte[] bytes = new byte[b.remaining()];
            b.get(bytes);
            return bytes;
        }
        if (v instanceof Map<?, ?> map) {
            Map<Object, Object> out = new LinkedHashMap<>();
            for (var e : map.entrySet()) {
                Object key = fromCc(e.getKey(), depth + 1);
                if (key instanceof Double d && d == Math.rint(d) && Math.abs(d) < Integer.MAX_VALUE) key = d.intValue();
                if (key != null) out.put(key, fromCc(e.getValue(), depth + 1));
            }
            return out;
        }
        if (v instanceof Collection<?> items) {
            List<Object> out = new ArrayList<>(items.size());
            for (Object item : items) out.add(fromCc(item, depth + 1));
            return out;
        }
        if (v.getClass().isArray()) {
            List<Object> out = new ArrayList<>();
            for (int i = 0; i < Array.getLength(v); i++) out.add(fromCc(Array.get(v, i), depth + 1));
            return out;
        }
        if (v instanceof ILuaFunction || v instanceof IDynamicLuaObject || !CcMethods.of(v.getClass()).names().isEmpty()) {
            throw new PeripheralException("the result is a ComputerCraft object with methods of its own ("
                    + v.getClass().getSimpleName() + "), which ECM computers can't use yet");
        }
        return null;
    }

    /** The arguments of an event a peripheral queued; what can't be passed on is null. */
    static Object[] event(Object @Nullable [] arguments) {
        if (arguments == null) return new Object[0];
        Object[] out = new Object[arguments.length];
        for (int i = 0; i < out.length; i++) {
            try {
                out[i] = fromCc(arguments[i], 0);
            } catch (PeripheralException e) {
                out[i] = null;
            }
        }
        return out;
    }
}
//?}
