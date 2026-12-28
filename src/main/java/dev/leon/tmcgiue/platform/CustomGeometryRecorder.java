package dev.leon.tmcgiue.platform;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.leon.tmcgiue.core.MeshBuilder;
import dev.leon.tmcgiue.core.MeshCache;
import dev.leon.tmcgiue.core.NeutralMesh;
import dev.leon.tmcgiue.core.Strips;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;

/**
 * Runs the drawing code that a mod gave to submitCustomGeometry against a recording VertexConsumer and returns what it drew as a
 * NeutralMesh. Mods that draw their own vertices this way (and anything that goes through a VertexConsumer) are seen without their
 * code being known.
 *
 * PORTING SHEET: SubmitNodeCollector.CustomGeometryRenderer.render(PoseStack.Pose, VertexConsumer), RenderType.primitiveTopology()
 * (QUADS and TRIANGLES are taken, LINES where the caller asks for them, points and strips are not), the pose of the stack at the call.
 */
public final class CustomGeometryRecorder {
    private final MeshBuilder builder = new MeshBuilder(MeshCache.MAX_VERTICES);
    private final RecordingVertexConsumer consumer = new RecordingVertexConsumer(builder);

    /** The mesh, in the space of the stack's pose; null when nothing usable was drawn. lines: take line segments too (NeutralMesh.Kind.LINES). */
    public NeutralMesh capture(PoseStack stack, RenderType renderType, SubmitNodeCollector.CustomGeometryRenderer renderer, boolean lines) {
        String topology = renderType.primitiveTopology().name();
        if (lines && topology.equals("LINES")) {
            builder.beginVertices();
            renderer.render(stack.last(), consumer);
            return Strips.lines(builder.build(), false);
        }
        boolean triangles = topology.equals("TRIANGLES");
        if (!triangles && !topology.equals("QUADS")) {
            return null;
        }
        builder.begin(triangles);
        renderer.render(stack.last(), consumer);
        return builder.build();
    }

    /** True when the last capture was dropped for having more than MeshCache.MAX_VERTICES vertices. */
    public boolean overflowed() {
        return builder.overflowed();
    }
}
