package dev.leon.tmcgiue.core;

import com.sun.jna.Function;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.WString;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The renderer's shared memory, mapped read only by its name. Java has no call for this, so it goes to the system through JNA, which every Minecraft version
 * ships (java.lang.foreign needs Java 22, older Minecraft versions run on Java 17): OpenFileMappingW and MapViewOfFile on Windows, shm_open and mmap elsewhere.
 */
public final class SharedMemory {
    private static final boolean WINDOWS = Platform.current() == Platform.WINDOWS;

    private final Pointer address;
    private final long size;
    public final ByteBuffer buffer;

    private SharedMemory(Pointer address, long size) {
        this.address = address;
        this.size = size;
        buffer = address.getByteBuffer(0, size).asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN);
    }

    /** Maps it. An exception with the system's error when that fails. */
    public static SharedMemory open(String name, long size) {
        return WINDOWS ? openWindows(name, size) : openPosix(name, size);
    }

    private static Function kernel32(String function) {
        return NativeLibrary.getInstance("kernel32").getFunction(function);
    }

    private static Function libc(String function) {
        return NativeLibrary.getInstance(com.sun.jna.Platform.C_LIBRARY_NAME).getFunction(function);
    }

    private static SharedMemory openWindows(String name, long size) {
        final int fileMapRead = 4;
        Pointer mapping = kernel32("OpenFileMappingW").invokePointer(new Object[] {fileMapRead, 0, new WString(name)});
        if (mapping == null) {
            throw new IllegalStateException("OpenFileMappingW: error " + Native.getLastError());
        }
        Pointer view = kernel32("MapViewOfFile").invokePointer(new Object[] {mapping, fileMapRead, 0, 0, size});
        int mapError = Native.getLastError();
        // The view keeps it alive.
        kernel32("CloseHandle").invokeInt(new Object[] {mapping});
        if (view == null) {
            throw new IllegalStateException("MapViewOfFile: error " + mapError);
        }
        return new SharedMemory(view, size);
    }

    private static SharedMemory openPosix(String name, long size) {
        final int readOnly = 0;
        final int protRead = 1;
        final int mapShared = 1;
        int fd = libc("shm_open").invokeInt(new Object[] {name, readOnly});
        if (fd < 0) {
            throw new IllegalStateException("shm_open: error " + Native.getLastError());
        }
        Pointer view = libc("mmap").invokePointer(new Object[] {Pointer.NULL, size, protRead, mapShared, fd, 0L});
        int mapError = Native.getLastError();
        libc("close").invokeInt(new Object[] {fd});
        if (view == null || Pointer.nativeValue(view) == -1L) {
            throw new IllegalStateException("mmap: error " + mapError);
        }
        return new SharedMemory(view, size);
    }

    /** Lets go of the mapping. The buffer must not be used after this. */
    public void close() {
        try {
            if (WINDOWS) {
                kernel32("UnmapViewOfFile").invokeInt(new Object[] {address});
            } else {
                libc("munmap").invokeInt(new Object[] {address, size});
            }
        } catch (RuntimeException | LinkageError e) {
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
        try {
            libc("shm_unlink").invokeInt(new Object[] {name});
        } catch (RuntimeException | LinkageError e) {
            Log.LOGGER.info("The renderer's shared memory name could not be removed", e);
        }
    }
}
