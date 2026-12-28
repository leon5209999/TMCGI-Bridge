package dev.leon.tmcgiue;

import dev.leon.tmcgiue.core.BridgeConnection;
import dev.leon.tmcgiue.core.BridgeProtocol;
import dev.leon.tmcgiue.core.SceneQueryStore;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/** Platform: hands what the renderer sends (core.BridgeConnection reads it) to the parts of the mod that act on it. */
final class RendererMessages implements BridgeConnection.Receiver {
    @Override
    public void received(int type, ByteBuffer buffer) {
        if (type == BridgeProtocol.STATUS && buffer.remaining() >= 4) {
            TmcgiSettings.onStatus(buffer.getInt());
        } else if (type == BridgeProtocol.FRAME_RATES && buffer.remaining() >= 8) {
            FrameRateHud.onFrameRates(buffer.getFloat(), buffer.getFloat());
        } else if (type == BridgeProtocol.FRAME_MEMORY && buffer.remaining() >= 12) {
            long size = buffer.getLong();
            byte[] name = new byte[Math.min(buffer.getInt(), buffer.remaining())];
            buffer.get(name);
            FrameShare.announce(new String(name, StandardCharsets.UTF_8), size);
        } else if (type == BridgeProtocol.PERF_STATE && buffer.remaining() >= 6) {
            int step = buffer.get() & 0xFF;
            int flags = buffer.get() & 0xFF;
            byte[] text = new byte[Math.max(0, Math.min(buffer.getInt(), buffer.remaining()))];
            buffer.get(text);
            PerfRecording.onState(step, flags, new String(text, StandardCharsets.UTF_8));
        } else if (type == BridgeProtocol.CAPABILITIES) {
            TmcgiSettings.onCapabilities(TmcgiSettings.readCapabilities(buffer));
            SceneQueryStore.INSTANCE.capabilities(buffer);
        } else if (type == BridgeProtocol.SCENE_RESULT) {
            SceneQueryStore.INSTANCE.received(buffer);
        } else if (type == BridgeProtocol.LUTS) {
            TmcgiSettings.onLuts(buffer);
        } else if (type == BridgeProtocol.LOOK_REQUEST) {
            LodManager.onLookRequest(buffer);
        } else if (type == BridgeProtocol.BIOME_REQUEST) {
            LodManager.onBiomeRequest(buffer);
        } else if (type == BridgeProtocol.GEN_REQUEST) {
            ChunkPreloader.onRequest(buffer);
        } else if (type == BridgeProtocol.PRESENTED && buffer.remaining() >= 8) {
            LatencyProbe.presented(buffer.getInt(), buffer.getFloat(), System.nanoTime());
        } else if (type == BridgeProtocol.POSE_TAKEN && buffer.remaining() >= 4) {
            TmcgiUeBridgeClient.onPoseTaken(buffer.getInt());
        } else if (type == BridgeProtocol.RENDERER_HELLO) {
            VersionNotice.onRendererHello(buffer);
        } else if (type == BridgeProtocol.VIEW_MEMORY) {
            ExtraViews.onMemory(buffer);
        } else if (type >= UeInput.KEY && type <= UeInput.PREEDIT) {
            UeInput.queue(type, buffer);
        }
    }

    @Override
    public byte[] connected() {
        // The renderer is told the settings first; it answers with what it can do.
        TmcgiSettings.onConnected();
        return TmcgiSettings.frame();
    }
}
