package dev.leon.tmcgiue.core;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * The renderer's shared memory, mapped read only by its name. Java has no call for this, so it goes to the system through java.lang.foreign:
 * OpenFileMappingW and MapViewOfFile on Windows, shm_open and mmap elsewhere.
 */
public final class SharedMemory {
    private static final Linker LINKER = Linker.nativeLinker();
    private static final boolean WINDOWS = Platform.current() == Platform.WINDOWS;
    private static final String ERROR_NAME = WINDOWS ? "GetLastError" : "errno";

    private final MemorySegment address;
    private final long size;
    public final ByteBuffer buffer;

    private SharedMemory(MemorySegment address, long size) {
        this.address = address;
        this.size = size;
        buffer = address.reinterpret(size).asByteBuffer().asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN);
    }

    /** Maps it. An exception with the system's error when that fails. */
    public static SharedMemory open(String name, long size) throws Throwable {
        return WINDOWS ? openWindows(name, size) : openPosix(name, size);
    }

    private static MethodHandle kernel32(String function, FunctionDescriptor descriptor, Linker.Option... options) {
        return LINKER.downcallHandle(SymbolLookup.libraryLookup("kernel32", Arena.global()).findOrThrow(function), descriptor, options);
    }

    private static MethodHandle libc(String function, FunctionDescriptor descriptor, Linker.Option... options) {
        return LINKER.downcallHandle(LINKER.defaultLookup().findOrThrow(function), descriptor, options);
    }

    private static int lastError(MemorySegment state) {
        StructLayout layout = Linker.Option.captureStateLayout();
        VarHandle error = layout.varHandle(MemoryLayout.PathElement.groupElement(ERROR_NAME));
        return (int) error.get(state, 0L);
    }

    private static SharedMemory openWindows(String name, long size) throws Throwable {
        final int fileMapRead = 4;
        Linker.Option capture = Linker.Option.captureCallState(ERROR_NAME);
        MethodHandle openMapping = kernel32("OpenFileMappingW", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS), capture);
        MethodHandle mapView = kernel32("MapViewOfFile",
            FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG), capture);
        MethodHandle closeHandle = kernel32("CloseHandle", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment state = arena.allocate(Linker.Option.captureStateLayout());
            MemorySegment mapping = (MemorySegment) openMapping.invoke(state, fileMapRead, 0, arena.allocateFrom(name, StandardCharsets.UTF_16LE));
            if (mapping.address() == 0) {
                throw new IllegalStateException("OpenFileMappingW: error " + lastError(state));
            }
            MemorySegment view = (MemorySegment) mapView.invoke(state, mapping, fileMapRead, 0, 0, size);
            int mapError = lastError(state);
            // The view keeps it alive.
            int ignored = (int) closeHandle.invoke(mapping);
            if (view.address() == 0) {
                throw new IllegalStateException("MapViewOfFile: error " + mapError);
            }
            return new SharedMemory(view, size);
        }
    }

    private static SharedMemory openPosix(String name, long size) throws Throwable {
        final int readOnly = 0;
        final int protRead = 1;
        final int mapShared = 1;
        Linker.Option capture = Linker.Option.captureCallState(ERROR_NAME);
        MethodHandle shmOpen = libc("shm_open", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT), capture);
        MethodHandle mmap = libc("mmap", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG), capture);
        MethodHandle close = libc("close", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment state = arena.allocate(Linker.Option.captureStateLayout());
            int fd = (int) shmOpen.invoke(state, arena.allocateFrom(name), readOnly);
            if (fd < 0) {
                throw new IllegalStateException("shm_open: error " + lastError(state));
            }
            MemorySegment view = (MemorySegment) mmap.invoke(state, MemorySegment.NULL, size, protRead, mapShared, fd, 0L);
            int mapError = lastError(state);
            int ignored = (int) close.invoke(fd);
            if (view.address() == -1L) {
                throw new IllegalStateException("mmap: error " + mapError);
            }
            return new SharedMemory(view, size);
        }
    }

    /** Lets go of the mapping. The buffer must not be used after this. */
    public void close() {
        try {
            if (WINDOWS) {
                int ignored = (int) kernel32("UnmapViewOfFile", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS)).invoke(address);
            } else {
                int ignored = (int) libc("munmap", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG)).invoke(address, size);
            }
        } catch (Throwable e) {
            Log.LOGGER.warn("The renderer's shared memory could not be unmapped", e);
        }
    }

    /**
     * Removes the name, for a renderer that could not do it itself (killed, crashed): on macOS and Linux shared memory otherwise stays until the system restarts. What is mapped stays
     * usable. Windows removes it with the last handle.
     */
    public static void unlink(String name) {
        if (WINDOWS || name == null || name.isEmpty()) {
            return;
        }
        try (Arena arena = Arena.ofConfined()) {
            int ignored = (int) libc("shm_unlink", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS)).invoke(arena.allocateFrom(name));
        } catch (Throwable e) {
            Log.LOGGER.info("The renderer's shared memory name could not be removed", e);
        }
    }
}
