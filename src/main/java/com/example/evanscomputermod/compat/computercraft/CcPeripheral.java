package com.example.evanscomputermod.compat.computercraft;

//? if <=1.21.1 {
import com.example.evanscomputermod.api.peripheral.IComputerAccess;
import com.example.evanscomputermod.api.peripheral.IPeripheral;
import com.example.evanscomputermod.api.peripheral.PeripheralException;
import com.example.evanscomputermod.api.peripheral.PeripheralMethods;
import dan200.computercraft.api.lua.IArguments;
import dan200.computercraft.api.lua.LuaException;
import dan200.computercraft.api.lua.MethodResult;
import dan200.computercraft.api.lua.ObjectArguments;
import dan200.computercraft.api.peripheral.IDynamicPeripheral;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A ComputerCraft peripheral as one of ours: CC's method names, types and
 * events, with each method on the thread CC would run it on.
 */
final class CcPeripheral implements IPeripheral {
    /** The additional type of CC's wired modems, which bring the peripherals on their network. */
    private static final String HUB = "peripheral_hub";

    private final dan200.computercraft.api.peripheral.IPeripheral target;
    private final CcMethods methods;
    /** The methods an {@link IDynamicPeripheral} names, by index; null for the others. */
    @Nullable private final String[] dynamic;
    private final Set<String> names;
    private final boolean hub;
    /** One handle per attachment (see {@link CcComputer}). */
    private final Map<IComputerAccess, CcComputer> computers = new ConcurrentHashMap<>();

    CcPeripheral(dan200.computercraft.api.peripheral.IPeripheral target) {
        this.target = target;
        this.methods = CcMethods.of(target.getClass());
        this.dynamic = target instanceof IDynamicPeripheral d ? d.getMethodNames() : null;
        Set<String> all = new LinkedHashSet<>(methods.names());
        if (dynamic != null) all.addAll(java.util.List.of(dynamic));
        this.names = java.util.Collections.unmodifiableSet(all);
        this.hub = target.getAdditionalTypes().contains(HUB);
    }

    dan200.computercraft.api.peripheral.IPeripheral target() {
        return target;
    }

    boolean isHub() {
        return hub;
    }

    @Override
    public String getType() {
        return target.getType();
    }

    @Override
    public Set<String> getAdditionalTypes() {
        return target.getAdditionalTypes();
    }

    @Override
    public Set<String> getMethodNames() {
        return names;
    }

    @Override
    public Collection<PeripheralMethods.Info> describeMethods() {
        return methods.infos();
    }

    @Override
    public boolean runsOnMainThread(String method) {
        CcMethods.Entry e = methods.get(method);
        return e != null && e.info().mainThread();
    }

    @Override
    @Nullable
    public Object callMethod(IComputerAccess computer, String method, Object[] arguments) throws PeripheralException {
        CcComputer handle = computers.get(computer);
        if (handle == null) throw new PeripheralException("peripheral '" + computer.getAttachmentName() + "' was detached");
        IArguments args = new ObjectArguments(CcValues.toCc(arguments));
        CcMethods.Entry entry = methods.get(method);
        int index = entry == null ? java.util.Arrays.asList(dynamic == null ? new String[0] : dynamic).indexOf(method) : -1;
        if (entry == null && index < 0) throw new PeripheralException(getType() + " has no method '" + method + "'");
        // Also without a MethodResult a method may put work on the server thread; only events need the listener.
        try (CcCall call = new CcCall(computer, entry == null || entry.mayYield())) {
            return CcValues.results(call.run(
                    context -> entry != null ? entry.call(target, args, context, handle) : dynamicCall(handle, context, index, args),
                    () -> computers.get(computer) == handle));
        } catch (LuaException e) {
            throw new PeripheralException(e.getMessage() == null ? "error" : e.getMessage());
        } catch (LinkageError e) {
            CcCompat.incompatible(e);
            throw new PeripheralException("CC:Tweaked " + CcCompat.version() + " doesn't work with this version of EvansComputerMod");
        }
    }

    private MethodResult dynamicCall(CcComputer computer, dan200.computercraft.api.lua.ILuaContext context, int index, IArguments args) throws LuaException {
        return ((IDynamicPeripheral) target).callMethod(computer, context, index, args);
    }

    @Override
    public void attach(IComputerAccess computer) {
        CcComputer handle = new CcComputer(computer, this);
        computers.put(computer, handle);
        try {
            target.attach(handle);
        } catch (LinkageError e) {
            CcCompat.incompatible(e);
        }
    }

    @Override
    public void detach(IComputerAccess computer) {
        CcComputer handle = computers.remove(computer);
        if (handle == null) return;
        try {
            target.detach(handle);
        } catch (LinkageError e) {
            CcCompat.incompatible(e);
        }
    }

    @Override
    public boolean isSame(IPeripheral other) {
        return other instanceof CcPeripheral cc && (cc.target == target || target.equals(cc.target));
    }
}
//?}
