package dev.eyad.mctube.mixin;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import dev.eyad.mctube.client.MCTubeClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.state.LevelRenderState;
import net.minecraft.util.profiling.ProfilerFiller;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Shadow @Final private LevelTargetBundle targets;

    // Sampling needs the section list and entity view scale for the current world frame.
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/renderer/LevelRenderer;extractVisibleEntities(Lnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/culling/Frustum;Lnet/minecraft/client/DeltaTracker;Lnet/minecraft/client/renderer/state/LevelRenderState;)V"))
    private void mctube$prepare(GraphicsResourceAllocator allocator, DeltaTracker ticks, boolean outline,
                                 Camera camera, Matrix4f view, Matrix4f projection, Matrix4f cullProjection,
                                 GpuBufferSlice fog, Vector4f fogColor, boolean sky, CallbackInfo ci) {
        if (MCTubeClient.get() != null) {
            MCTubeClient.get().renderer().prepare(camera, view, projection);
            MCTubeClient.get().surfaceRenderer().prepare(camera, view, projection);
        }
    }

    @Inject(method = "addMainPass", at = @At("HEAD"))
    private void mctube$skyPass(FrameGraphBuilder graph, Frustum frustum, Matrix4f view, GpuBufferSlice fog,
                                 boolean outline, LevelRenderState state, DeltaTracker ticks,
                                 ProfilerFiller profiler, CallbackInfo ci) {
        MCTubeClient mod = MCTubeClient.get();
        if (mod == null || !mod.renderer().drawable() || mod.renderer().onTop()) return;
        var pass = graph.addPass("mctube_sky");
        targets.main = pass.readsAndWrites(targets.main);
        pass.executes(() -> mod.renderer().draw());
    }

    // Surface screens use real scene depth after terrain/entities; the sky pass stays unchanged.
    @Inject(method = "addMainPass", at = @At("TAIL"))
    private void mctube$surfacePass(FrameGraphBuilder graph, Frustum frustum, Matrix4f view, GpuBufferSlice fog,
                                     boolean outline, LevelRenderState state, DeltaTracker ticks,
                                     ProfilerFiller profiler, CallbackInfo ci) {
        MCTubeClient mod = MCTubeClient.get();
        if (mod == null || !mod.surfaceRenderer().drawable()) return;
        var pass = graph.addPass("mctube_surface");
        targets.main = pass.readsAndWrites(targets.main);
        pass.executes(() -> mod.surfaceRenderer().draw());
    }

    // Dynamic mode and Topmost draw the sky screen after the world, weather and transparency.
    @Inject(method = "addLateDebugPass", at = @At("HEAD"))
    private void mctube$onTopPass(FrameGraphBuilder graph, CameraRenderState camera, GpuBufferSlice fog,
                                   Matrix4f view, CallbackInfo ci) {
        MCTubeClient mod = MCTubeClient.get();
        if (mod == null || !mod.renderer().onTop()) return;
        var pass = graph.addPass("mctube_sky_on_top");
        targets.main = pass.readsAndWrites(targets.main);
        pass.executes(() -> mod.renderer().draw());
    }
}
