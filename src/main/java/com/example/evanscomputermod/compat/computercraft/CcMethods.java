package com.example.evanscomputermod.compat.computercraft;

//? if <=1.21.1 {
import com.example.evanscomputermod.EvansComputerMod;
import com.example.evanscomputermod.api.peripheral.PeripheralMethods;
import dan200.computercraft.api.lua.Coerced;
import dan200.computercraft.api.lua.IArguments;
import dan200.computercraft.api.lua.ILuaContext;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.lua.LuaTable;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.peripheral.IComputerAccess;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/** The {@link LuaFunction} methods of a class, found by reflection once per class, and how to call them. */
final class CcMethods {

    /** Reads one Java argument of a call. */
    private interface Reader {
        Object read(IArguments arguments, ILuaContext context, @Nullable IComputerAccess computer) throws LuaException;
    }

    record Entry(PeripheralMethods.Info info, Method method, Reader[] readers) {

        /** Whether the method may wait for something before it returns. */
        boolean mayYield() {
            return method.getReturnType() == MethodResult.class;
        }

        MethodResult call(Object target, IArguments arguments, ILuaContext context, @Nullable IComputerAccess computer)
                throws LuaException {
            Object[] values = new Object[readers.length];
            for (int i = 0; i < values.length; i++) values[i] = readers[i].read(arguments, context, computer);
            Object result;
            try {
                result = method.invoke(target, values);
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof LuaException le) throw le;
                if (e.getCause() instanceof RuntimeException re) throw re;
                if (e.getCause() instanceof Error error) throw error;
                throw new IllegalStateException(e.getCause());
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
            if (method.getReturnType() == void.class) return MethodResult.of();
            if (result instanceof MethodResult r) return r;
            if (result instanceof Object[] many) return MethodResult.of(many);
            return MethodResult.of(result);
        }
    }

    private static final ClassValue<CcMethods> CACHE = new ClassValue<>() {
        @Override
        protected CcMethods computeValue(Class<?> type) {
            return new CcMethods(type);
        }
    };

    private final Map<String, Entry> entries;

    static CcMethods of(Class<?> type) {
        return CACHE.get(type);
    }

    private CcMethods(Class<?> type) {
        Map<String, Entry> found = new TreeMap<>();
        for (Method method : type.getMethods()) {
            LuaFunction annotation = method.getAnnotation(LuaFunction.class);
            if (annotation == null || method.isBridge() || Modifier.isStatic(method.getModifiers())) continue;
            List<PeripheralMethods.Param> params = new ArrayList<>();
            Reader[] readers = readers(method, params);
            if (readers == null) continue;
            method.trySetAccessible(); // public methods of classes that aren't
            String[] names = annotation.value().length > 0 ? annotation.value() : new String[]{method.getName()};
            for (String name : names) {
                found.put(name, new Entry(new PeripheralMethods.Info(name, "", List.copyOf(params),
                        described(method.getReturnType()), annotation.mainThread()), method, readers));
            }
        }
        entries = Collections.unmodifiableMap(found);
    }

    Set<String> names() {
        return entries.keySet();
    }

    @Nullable
    Entry get(String name) {
        return entries.get(name);
    }

    Collection<PeripheralMethods.Info> infos() {
        return entries.values().stream().map(Entry::info).toList();
    }

    /** One reader per Java parameter, with the program's parameters added to {@code params}; null if one can't be read. */
    @Nullable
    private static Reader[] readers(Method method, List<PeripheralMethods.Param> params) {
        Type[] types = method.getGenericParameterTypes();
        Reader[] out = new Reader[types.length];
        int next = 0;
        for (int i = 0; i < types.length; i++) {
            Class<?> raw = raw(types[i]);
            if (raw == ILuaContext.class) out[i] = (a, context, c) -> context;
            else if (raw == IComputerAccess.class) out[i] = (a, c, computer) -> computer;
            else if (raw == IArguments.class) {
                out[i] = (arguments, c, computer) -> arguments;
                params.add(new PeripheralMethods.Param("args", Object.class, true));
            } else {
                boolean optional = raw == Optional.class;
                Type of = optional ? argument(types[i]) : types[i];
                Reader reader = reader(of, next, optional);
                if (reader == null) {
                    EvansComputerMod.LOGGER.warn("ComputerCraft method {} has a parameter ECM can't pass: {}", method, types[i]);
                    return null;
                }
                out[i] = reader;
                Class<?> shown = raw(of);
                String name = method.getParameters()[i].isNamePresent()
                        ? method.getParameters()[i].getName() : "arg" + (next + 1);
                params.add(new PeripheralMethods.Param(name,
                        described(shown == Coerced.class ? raw(argument(of)) : shown), optional));
                next++;
            }
        }
        return out;
    }

    /** The parameter types {@code @LuaFunction} allows: what {@link IArguments} can read. */
    @Nullable
    private static Reader reader(Type type, int i, boolean optional) {
        Class<?> raw = raw(type);
        if (raw == Coerced.class) {
            Class<?> of = raw(argument(type));
            if (of == String.class) return coerced(i, optional, a -> a.getStringCoerced(i));
            if (of == ByteBuffer.class) return coerced(i, optional, a -> a.getBytesCoerced(i));
            return null;
        }
        if (raw == Object.class) return optional ? (a, c, p) -> Optional.ofNullable(a.get(i)) : (a, c, p) -> a.get(i);
        if (raw == int.class || raw == Integer.class) return optional ? (a, c, p) -> a.optInt(i) : (a, c, p) -> a.getInt(i);
        if (raw == long.class || raw == Long.class) return optional ? (a, c, p) -> a.optLong(i) : (a, c, p) -> a.getLong(i);
        if (raw == double.class || raw == Double.class) return optional ? (a, c, p) -> a.optDouble(i) : (a, c, p) -> a.getDouble(i);
        if (raw == boolean.class || raw == Boolean.class) return optional ? (a, c, p) -> a.optBoolean(i) : (a, c, p) -> a.getBoolean(i);
        if (raw == String.class) return optional ? (a, c, p) -> a.optString(i) : (a, c, p) -> a.getString(i);
        if (raw == ByteBuffer.class) return optional ? (a, c, p) -> a.optBytes(i) : (a, c, p) -> a.getBytes(i);
        if (raw == Map.class) return optional ? (a, c, p) -> a.optTable(i) : (a, c, p) -> a.getTable(i);
        if (raw == LuaTable.class) {
            return optional ? (a, c, p) -> a.get(i) == null ? Optional.empty() : Optional.of(a.getTableUnsafe(i))
                    : (a, c, p) -> a.getTableUnsafe(i);
        }
        if (raw.isEnum()) return enumReader(raw, i, optional);
        return null;
    }

    private interface Coerce {
        Object read(IArguments arguments) throws LuaException;
    }

    private static Reader coerced(int i, boolean optional, Coerce read) {
        return optional ? (a, c, p) -> a.get(i) == null ? Optional.empty() : Optional.of(new Coerced<>(read.read(a)))
                : (a, c, p) -> new Coerced<>(read.read(a));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Reader enumReader(Class<?> type, int i, boolean optional) {
        Class e = type;
        return optional ? (a, c, p) -> a.optEnum(i, e) : (a, c, p) -> a.getEnum(i, e);
    }

    private static Class<?> raw(Type type) {
        if (type instanceof Class<?> c) return c;
        if (type instanceof ParameterizedType p) return (Class<?>) p.getRawType();
        return Object.class;
    }

    private static Type argument(Type type) {
        return type instanceof ParameterizedType p && p.getActualTypeArguments().length == 1
                ? p.getActualTypeArguments()[0] : Object.class;
    }

    /** A Java type of CC's as one {@link PeripheralMethods#typeName(Class)} knows. */
    private static Class<?> described(Class<?> type) {
        if (type == ByteBuffer.class) return byte[].class;
        if (type.isEnum()) return String.class;
        if (type == MethodResult.class || type == Object[].class) return Object.class;
        return type;
    }
}
//?}
