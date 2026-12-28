package dev.leon.tmcgiue;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockStateModel;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.List;

/** 1.21.11 PORT: a collector that takes nothing, to be extended by one that takes some of the calls (26.2: a proxy, see EntityCapture.Recorder). */
class NoSubmits implements SubmitNodeCollector {
    @Override
    public OrderedSubmitNodeCollector order(int order) {
        return this;
    }

    @Override
    public void submitShadow(PoseStack stack, float radius, List<EntityRenderState.ShadowPiece> pieces) {
    }

    @Override
    public void submitNameTag(PoseStack stack, Vec3 attachment, int offset, Component name, boolean seeThrough, int light, double distanceSquared, CameraRenderState camera) {
    }

    @Override
    public void submitText(PoseStack stack, float x, float y, FormattedCharSequence text, boolean shadow, Font.DisplayMode mode, int light, int color, int background, int outline) {
    }

    @Override
    public void submitFlame(PoseStack stack, EntityRenderState state, Quaternionf rotation) {
    }

    @Override
    public void submitLeash(PoseStack stack, EntityRenderState.LeashState leash) {
    }

    @Override
    public <S> void submitModel(Model<? super S> model, S state, PoseStack stack, RenderType renderType, int light, int overlay, int color, TextureAtlasSprite sprite, int outline,
                                ModelFeatureRenderer.CrumblingOverlay crumbling) {
    }

    @Override
    public void submitModelPart(ModelPart part, PoseStack stack, RenderType renderType, int light, int overlay, TextureAtlasSprite sprite, boolean sheeted, boolean foil, int color,
                                ModelFeatureRenderer.CrumblingOverlay crumbling, int outline) {
    }

    @Override
    public void submitBlock(PoseStack stack, BlockState state, int light, int overlay, int outline) {
    }

    @Override
    public void submitMovingBlock(PoseStack stack, MovingBlockRenderState moving) {
    }

    @Override
    public void submitBlockModel(PoseStack stack, RenderType renderType, BlockStateModel model, float r, float g, float b, int light, int overlay, int outline) {
    }

    @Override
    public void submitItem(PoseStack stack, ItemDisplayContext context, int light, int overlay, int outline, int[] tints, List<BakedQuad> quads, RenderType renderType,
                           ItemStackRenderState.FoilType foil) {
    }

    @Override
    public void submitCustomGeometry(PoseStack stack, RenderType renderType, CustomGeometryRenderer renderer) {
    }

    @Override
    public void submitParticleGroup(ParticleGroupRenderer renderer) {
    }
}
