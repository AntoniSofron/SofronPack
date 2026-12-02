package pl.sofron.terralab.mill.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.*;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.*;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.*;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import pl.sofron.terralab.mill.*;

public final class MillRenderer implements BlockEntityRenderer<MillRotor, MillRenderer.State> {
    private static final RenderType WOOD = surface("stripped_spruce_log");
    private static final RenderType CLOTH = surface("white_wool");
    private final ModelPart axle = box(-2,-2,-24,4,4,16);
    private final ModelPart shaft = box(-2,-8,-2,4,16,4);
    private final ModelPart hub = box(-5,-5,-4,10,10,8);
    private final ModelPart spar = box(-1,5,-1,2,48,2);
    private final ModelPart sail = box(1,13,0,9,39,1);

    private static RenderType surface(String texture) {
        return RenderTypes.entitySolid(Identifier.withDefaultNamespace("textures/block/"+texture+".png"));
    }
    private static ModelPart box(int x,int y,int z,int w,int h,int d) {
        var mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("part", CubeListBuilder.create().texOffs(0,0).addBox(x,y,z,w,h,d), PartPose.ZERO);
        return LayerDefinition.create(mesh,64,64).bakeRoot();
    }
    public static final class State extends BlockEntityRenderState {
        Direction front;
        float angle;
    }
    @Override public State createRenderState() { return new State(); }
    @Override public boolean shouldRenderOffScreen() { return true; }
    @Override public void extractRenderState(MillRotor rotor, State state, float partial, Vec3 camera,
            ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(rotor,state,partial,camera,overlay);
        var block = rotor.getBlockState();
        state.front = block.is(MillContent.SAILS) ? block.getValue(BlockStateProperties.HORIZONTAL_FACING) : null;
        state.angle = ((rotor.getLevel().getGameTime() % 160) + partial) * (360f / 160);
        if (state.front == null && !MillLogic.powered(d -> {
            var p = rotor.getBlockPos().above(d);
            var above = rotor.getLevel().getBlockState(p);
            if (above.is(MillContent.SAILS)) return MillLogic.Part.SAILS;
            return above.is(MillContent.SHAFT) ? MillLogic.Part.SHAFT : MillLogic.Part.OTHER;
        }) && !rotor.getLevel().getBlockState(rotor.getBlockPos().above()).is(MillContent.SAILS)) state.angle = 0;
    }
    @Override public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        pose.pushPose();
        pose.translate(.5,.5,.5);
        if (s.front == null) {
            pose.mulPose(Axis.YP.rotationDegrees(s.angle));
            draw(out,pose,s,shaft,WOOD);
        } else {
            pose.mulPose(Axis.YP.rotationDegrees(switch(s.front) {
                case EAST -> -90; case WEST -> 90; case SOUTH -> 180; default -> 0;
            }));
            pose.mulPose(Axis.ZP.rotationDegrees(s.angle));
            draw(out,pose,s,axle,WOOD);
            pose.translate(0,0,-1.75);
            draw(out,pose,s,hub,WOOD);
            for (int i=0;i<4;i++) {
                draw(out,pose,s,spar,WOOD);
                draw(out,pose,s,sail,CLOTH);
                pose.mulPose(Axis.ZP.rotationDegrees(90));
            }
        }
        pose.popPose();
    }
    private static void draw(SubmitNodeCollector out, PoseStack pose, State state, ModelPart part, RenderType type) {
        out.submitModelPart(part,pose,type,state.lightCoords,OverlayTexture.NO_OVERLAY,null);
    }
}
