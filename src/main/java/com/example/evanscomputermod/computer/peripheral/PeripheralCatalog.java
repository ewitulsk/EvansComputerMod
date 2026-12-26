package com.example.evanscomputermod.computer.peripheral;

import com.example.evanscomputermod.api.peripheral.IPeripheral;
import com.example.evanscomputermod.api.peripheral.PeripheralMethods;
import com.example.evanscomputermod.api.peripheral.PeripheralTypes;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Every registered peripheral type with its methods, as programs see them:
 * the Visual Programmer turns this into one block per method (the type's
 * category), and its Package step infers {@code peripherals:<type>}
 * permissions from it. Programs read it with
 * {@code periph_methods("@catalog")} ({@code ecm_host_abi::peripheral::catalog}).
 *
 * <p>Encoded value (sorted by type, methods by name):
 * {@code [[type, description, [[method, description, [[param, port_type, default], ...], return_port_type], ...]], ...]}
 * where port types are the Visual Programmer's {@code string}, {@code number}
 * and {@code boolean}, and the return type is {@code ""} for void methods.
 *
 * <p>For a computer it also has the types attached to it that nobody
 * registered (another mod's peripherals), as far as they describe their
 * methods ({@link IPeripheral#describeMethods}).
 */
public final class PeripheralCatalog {

    /** The reserved {@code periph_methods} name that returns the catalog. */
    public static final String NAME = "@catalog";

    /** The reserved name that returns every attached peripheral with all its types: {@code [[name, [type, ...]], ...]}. */
    public static final String TYPES = "@types";

    /**
     * The reserved prefix that returns one attached peripheral's signatures
     * ({@code "@describe:left"}): {@code [[type, ...], [[method, description,
     * [[param, type, optional], ...], return_type], ...]]}, with the types of
     * {@link PeripheralMethods#typeName(Class)}.
     */
    public static final String DESCRIBE = "@describe:";

    private PeripheralCatalog() {
    }

    /** The catalog as a value for {@link PeripheralValues#ok}: the registered types, and those of {@code attached}. */
    public static List<Object> describe(Collection<IPeripheral> attached) {
        Map<String, String> descriptions = new TreeMap<>();
        Map<String, Map<String, PeripheralMethods.Info>> types = new TreeMap<>();
        for (PeripheralTypes.Type type : PeripheralTypes.all()) {
            descriptions.put(type.name(), type.description());
            add(types, type.name(), type.methods().infos());
        }
        for (IPeripheral p : attached) {
            Collection<PeripheralMethods.Info> infos = p.describeMethods();
            if (infos != null) add(types, p.getType(), infos);
        }
        List<Object> out = new ArrayList<>();
        types.forEach((type, infos) -> {
            List<Object> methods = new ArrayList<>();
            for (PeripheralMethods.Info m : infos.values()) {
                List<Object> params = new ArrayList<>();
                for (PeripheralMethods.Param p : m.params()) {
                    params.add(List.of(p.name(), portType(p.type()), defaultFor(p.type())));
                }
                methods.add(List.of(m.name(), m.description(), params, returns(m) ? portType(m.returnType()) : ""));
            }
            out.add(List.of(type, descriptions.getOrDefault(type, ""), methods));
        });
        return out;
    }

    private static void add(Map<String, Map<String, PeripheralMethods.Info>> types, String type,
                            Collection<PeripheralMethods.Info> infos) {
        Map<String, PeripheralMethods.Info> methods = types.computeIfAbsent(type, t -> new TreeMap<>());
        for (PeripheralMethods.Info m : infos) methods.putIfAbsent(m.name(), m);
    }

    private static boolean returns(PeripheralMethods.Info m) {
        return m.returnType() != void.class && m.returnType() != Void.class;
    }

    /** The method part of {@link #DESCRIBE}, by name; a method nothing describes takes {@code args} and returns {@code any}. */
    static List<Object> signatures(IPeripheral peripheral) {
        Map<String, List<Object>> out = new TreeMap<>();
        Collection<PeripheralMethods.Info> infos = peripheral.describeMethods();
        if (infos != null) {
            for (PeripheralMethods.Info m : infos) {
                List<Object> params = new ArrayList<>();
                for (PeripheralMethods.Param p : m.params()) {
                    params.add(List.of(p.name(), PeripheralMethods.typeName(p.type()), p.optional()));
                }
                out.put(m.name(), List.of(m.name(), m.description(), params,
                        returns(m) ? PeripheralMethods.typeName(m.returnType()) : ""));
            }
        }
        for (String name : peripheral.getMethodNames()) {
            out.putIfAbsent(name, List.of(name, "", List.of(List.of("args", "any", true)), "any"));
        }
        return new ArrayList<>(out.values());
    }

    /** The registered types only. */
    public static List<Object> describe() {
        return describe(List.of());
    }

    /** Encoded result frame of {@link #describe()}. */
    public static byte[] encoded() {
        return encoded(List.of());
    }

    /** Encoded result frame of {@link #describe(Collection)}. */
    public static byte[] encoded(Collection<IPeripheral> attached) {
        return PeripheralValues.ok(describe(attached));
    }

    /** The Visual Programmer port type of a Java parameter / return type. */
    public static String portType(Class<?> type) {
        if (type == int.class || type == Integer.class || type == long.class || type == Long.class
                || type == float.class || type == Float.class || type == double.class || type == Double.class) {
            return "number";
        }
        if (type == boolean.class || type == Boolean.class) return "boolean";
        return "string";
    }

    /** The default value shown for an unconnected port of this type. */
    public static String defaultFor(Class<?> type) {
        if (type == int.class || type == Integer.class || type == long.class || type == Long.class) return "0";
        if (type == float.class || type == Float.class || type == double.class || type == Double.class) return "0.0";
        if (type == boolean.class || type == Boolean.class) return "False";
        return "";
    }
}
