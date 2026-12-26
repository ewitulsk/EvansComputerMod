package com.example.evanscomputermod.api.peripheral;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A peripheral's handle on one computer it is attached to. One peripheral can
 * be attached to several computers at once (a block between two terminals),
 * each through its own {@code IComputerAccess}.
 */
public interface IComputerAccess {

    /** The name this computer knows the peripheral by, e.g. {@code "left"} or {@code "right_bay_2"}. */
    String getAttachmentName();

    /** The computer's persistent id. */
    UUID getComputerId();

    /**
     * Queue an event for programs on this computer waiting in
     * {@code peripheral.pull_event()}. Programs receive the tuple
     * {@code (event, attachment_name, *arguments)}. Safe to call from any
     * thread; dropped if the computer is not running. Arguments use the same
     * value mapping as {@link IPeripheral#callMethod} results.
     */
    void queueEvent(String event, Object... arguments);

    /**
     * Queue an event exactly as given, without putting the attachment name in
     * front: programs receive {@code (event, *arguments)}. For peripherals
     * whose events carry their own layout.
     */
    default void queueRawEvent(String event, Object... arguments) {
        queueEvent(event, arguments);
    }

    /** The peripherals attached to the same computer now, by attachment name. */
    default Map<String, IPeripheral> getAvailablePeripherals() {
        return Map.of();
    }

    /**
     * Attach a further peripheral to this computer as {@code name}, brought by
     * this one (a modem publishes the peripherals on its network). It stays
     * until {@link #withdraw}, or until this peripheral is detached. A name
     * that is already taken keeps its first owner. Any thread; takes effect on
     * the server thread.
     */
    default void publish(String name, IPeripheral peripheral) {
    }

    /** Take a peripheral brought with {@link #publish} away again. */
    default void withdraw(String name) {
    }

    /**
     * Listen to this computer's peripheral events from inside a method call,
     * without taking them from the program. Null while the computer is off.
     */
    @Nullable
    default EventListener listen() {
        return null;
    }

    /** See {@link #listen}. Close it when done. */
    interface EventListener extends AutoCloseable {
        /**
         * The next event named {@code filter} (any if null) as
         * {@code [event, arguments...]}, or null after {@code timeoutMs}.
         */
        @Nullable
        List<Object> await(@Nullable String filter, long timeoutMs) throws InterruptedException;

        @Override
        void close();
    }
}
