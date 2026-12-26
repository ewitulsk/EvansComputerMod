package com.example.evanscomputermod.api.peripheral;

import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Several values returned by one {@link IPeripheral#callMethod}: Lua programs
 * get them as separate results ({@code local w, h = monitor.getSize()}),
 * Python as a tuple, Rust as {@code Reply::Many}. Return a plain value for
 * one result and {@code null} for none; {@link #of} does that by count.
 */
public record PeripheralResults(List<Object> values) {

    /** {@code null} for no values, the value itself for one, a {@code PeripheralResults} for more. */
    @Nullable
    public static Object of(@Nullable Object... values) {
        if (values == null || values.length == 0) return null;
        if (values.length == 1) return values[0];
        return new PeripheralResults(Collections.unmodifiableList(Arrays.asList(values.clone())));
    }
}
