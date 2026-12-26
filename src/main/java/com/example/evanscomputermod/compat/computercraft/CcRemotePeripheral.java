package com.example.evanscomputermod.compat.computercraft;

//? if <=1.21.1 {
import com.example.evanscomputermod.api.peripheral.IComputerAccess;
import com.example.evanscomputermod.api.peripheral.IPeripheral;
import com.example.evanscomputermod.api.peripheral.PeripheralException;
import com.example.evanscomputermod.api.peripheral.PeripheralResults;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * A peripheral on the network of a CC wired modem next to the computer, under
 * its name there ({@code monitor_0}). It goes through the modem's own methods
 * ({@code getTypeRemote}, {@code getMethodsRemote}, {@code callRemote}), so
 * it can do what a CC computer could: that includes the item and fluid
 * methods CC gives plain chests and tanks.
 */
final class CcRemotePeripheral implements IPeripheral {
    private final CcPeripheral modem;
    /** The modem's attachment, through which it is called. */
    private final IComputerAccess computer;
    private final String name;
    private List<String> types;
    private Set<String> methods;

    CcRemotePeripheral(CcPeripheral modem, IComputerAccess computer, String name) {
        this.modem = modem;
        this.computer = computer;
        this.name = name;
    }

    private List<String> ask(String method) {
        Object answer;
        try {
            answer = modem.callMethod(computer, method, new Object[]{name});
        } catch (PeripheralException e) {
            return List.of();
        }
        Collection<?> values = answer instanceof PeripheralResults many ? many.values()
                : answer instanceof Collection<?> c ? c
                : answer == null ? List.of() : List.of(answer);
        return values.stream().filter(String.class::isInstance).map(String.class::cast).toList();
    }

    private synchronized List<String> types() {
        if (types == null || types.isEmpty()) types = ask("getTypeRemote");
        return types;
    }

    @Override
    public String getType() {
        List<String> t = types();
        return t.isEmpty() ? "unknown" : t.get(0);
    }

    @Override
    public Set<String> getAdditionalTypes() {
        List<String> t = types();
        return t.size() < 2 ? Set.of() : new LinkedHashSet<>(t.subList(1, t.size()));
    }

    @Override
    public synchronized Set<String> getMethodNames() {
        if (methods == null || methods.isEmpty()) methods = new LinkedHashSet<>(ask("getMethodsRemote"));
        return methods;
    }

    /** CC puts the method on the right thread itself. */
    @Override
    public boolean runsOnMainThread(String method) {
        return false;
    }

    @Override
    @Nullable
    public Object callMethod(IComputerAccess ignored, String method, Object[] arguments) throws PeripheralException {
        Object[] all = new Object[arguments.length + 2];
        all[0] = name;
        all[1] = method;
        System.arraycopy(arguments, 0, all, 2, arguments.length);
        return modem.callMethod(computer, "callRemote", all);
    }

    @Override
    public boolean isSame(IPeripheral other) {
        return other instanceof CcRemotePeripheral r && r.modem == modem && r.name.equals(name);
    }
}
//?}
