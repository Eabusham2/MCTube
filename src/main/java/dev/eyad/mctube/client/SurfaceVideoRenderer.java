package dev.eyad.mctube.client;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.eyad.mctube.core.Visibility;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryUtil;

/** A second view of the same browser, attached to real block surfaces at real world depth. */
public final class SurfaceVideoRenderer implements AutoCloseable {
    private static final double OFFSET = 0.003;
    private static final double REACH = 8;
    private static final RenderPipeline PIPELINE = RenderPipelines.register(RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("mctube", "pipeline/surface_video"))
            .withVertexShader(Identifier.fromNamespaceAndPath("mctube", "core/surface_video"))
            .withFragmentShader("core/position_tex_color")
            .withSampler("Sampler0")
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER)
            .withVertexFormat(DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS)
            .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthWrite(true).withCull(false).build());

    private record Placement(Vec3 point, Vec3 normal, double yaw) {}
    private record Plane(Vec3 center, Vec3 right, Vec3 up, Vec3 normal, double width, double height,
                         double fullWidth, boolean tilted) {
        Vec3 point(double u, double v) {
            return center.add(right.scale(u * fullWidth - width / 2)).add(up.scale((0.5 - v) * height));
        }
    }
    private record Vertex(Vec3 point, double u, double v) {}
    private record Sample(double u, double v, Vertex vertex, Vec3 normal) {}
    private record Triangle(Vertex a, Vertex b, Vertex c) {}

    private final MCTubeClient mod;
    private final ByteBufferBuilder allocator = new ByteBufferBuilder(32768);
    private final List<Triangle> triangles = new ArrayList<>();
    private final Matrix4f view = new Matrix4f();
    private MappableRingBuffer vertices;
    private int vertexCapacity;
    private Vec3 eye = Vec3.ZERO;
    private boolean drawable;
    private double visibleFraction;
    private long lastFrameNanos;
    private long lastMeshNanos;
    private long lastSampleNanos;
    private Plane lastPlane;
    private Vec3 lastProjector;
    private ClientLevel lastLevel;

    public SurfaceVideoRenderer(MCTubeClient mod) { this.mod = mod; }
    public boolean drawable() { return drawable; }
    public double visibleFraction() {
        return lastLevel != Minecraft.getInstance().level || System.nanoTime() - lastFrameNanos > 500_000_000L
                ? 0 : visibleFraction;
    }

    public boolean hasPlacementTarget(Camera camera) {
        return Minecraft.getInstance().level != null
                && valid(trace(camera.position(), camera.position().add(look(camera).scale(REACH)), camera));
    }

    /** Locks to the block face under the crosshair, or the current floor placement when looking at sky. */
    public boolean capturePlacement(Camera camera) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) return false;
        BlockHitResult hit = trace(camera.position(), camera.position().add(look(camera).scale(REACH)), camera);
        Placement placement = valid(hit) ? placement(hit, camera.yRot()) : floorPlacement(camera);
        if (placement == null) return false;
        Vec3 p = placement.point, n = placement.normal;
        mod.config().captureSurface(p.x, p.y, p.z, n.x, n.y, n.z, placement.yaw,
                client.level.dimension().identifier().toString());
        lastMeshNanos = 0;
        return true;
    }

    public void unlock() {
        mod.config().surfaceFollowView = true;
        lastMeshNanos = 0;
    }

    /** Also works while this screen or the player is off, allowing B/H to target its placement. */
    public boolean targeted(Camera camera) {
        if (Minecraft.getInstance().level == null) return false;
        Vec3 origin = camera.position(), direction = look(camera);
        if (drawable && lastLevel == Minecraft.getInstance().level) {
            for (Triangle triangle : triangles) {
                Vec3 point = intersection(origin, direction, triangle);
                if (point != null && origin.distanceToSqr(point) <= REACH * REACH && clear(origin, point, camera, List.of())) return true;
            }
            return false;
        }
        Placement placement = resolvePlacement(camera);
        if (placement == null) return false;
        Plane plane = plane(placement, camera);
        double denominator = direction.dot(plane.normal);
        if (Math.abs(denominator) < 1e-8) return false;
        double distance = plane.center.subtract(origin).dot(plane.normal) / denominator;
        if (distance <= 0 || distance > REACH) return false;
        Vec3 point = origin.add(direction.scale(distance)), relative = point.subtract(plane.center);
        double x = relative.dot(plane.right), y = relative.dot(plane.up);
        return x >= -plane.width / 2 && x <= plane.fullWidth - plane.width / 2 &&
                Math.abs(y) <= plane.height / 2 && clear(origin, point.add(plane.normal.scale(OFFSET)), camera, List.of());
    }

    public void prepare(Camera camera, Matrix4f view, Matrix4f projection) {
        Minecraft client = Minecraft.getInstance();
        ModConfig config = mod.config();
        if (lastLevel != client.level) {
            lastLevel = client.level;
            triangles.clear();
            lastMeshNanos = lastSampleNanos = 0;
            lastPlane = null;
            lastProjector = null;
            visibleFraction = 0;
        }
        lastFrameNanos = System.nanoTime();
        drawable = config.screenOn && config.surfaceScreenOn && client.level != null && mod.surface() != null &&
                mod.surface().browser() != null && mod.surface().browser().getTextureView() != null;
        if (!drawable) { visibleFraction = 0; triangles.clear(); lastMeshNanos = 0; return; }
        Placement placement = resolvePlacement(camera);
        if (placement == null) {
            drawable = false;
            visibleFraction = 0;
            triangles.clear();
            lastMeshNanos = lastSampleNanos = 0;
            return;
        }
        eye = camera.position();
        this.view.set(view);
        Plane plane = plane(placement, camera);
        // A locked projection is anchored in the world too: walking must not slide its UVs around a corner.
        Vec3 projector;
        if (!config.surfaceFollowView && !plane.tilted) {
            projector = placement.point.add(placement.normal.scale(placement.normal.y > 0.5 ? 1.62 : 2));
            if (placement.normal.y > 0.5) projector = projector.subtract(plane.up.scale(config.surfaceDistance));
            // Keep the fixed projector in air even when a wall is locked inside a narrow room.
            Vec3 start = placement.point.add(placement.normal.scale(OFFSET * 2));
            BlockHitResult obstruction = trace(start, projector, camera);
            if (obstruction.getType() == HitResult.Type.BLOCK) {
                Vec3 delta = projector.subtract(start);
                double distance = Math.max(0.001, start.distanceTo(obstruction.getLocation()) - 0.02);
                projector = start.add(delta.normalize().scale(distance));
            }
        } else {
            projector = eye.subtract(plane.center).dot(plane.normal) > 0.02 ? eye
                    : plane.center.add(plane.normal.scale(2));
        }
        boolean moved = lastPlane == null || lastPlane.center.distanceToSqr(plane.center) > 0.0004 ||
                lastPlane.normal.dot(plane.normal) < 0.9998 || lastPlane.right.dot(plane.right) < 0.9998 ||
                lastPlane.width != plane.width || lastPlane.fullWidth != plane.fullWidth || lastPlane.tilted != plane.tilted ||
                lastProjector == null || lastProjector.distanceToSqr(projector) > 0.0004;
        if (lastMeshNanos == 0 || plane.tilted || (moved && lastFrameNanos - lastMeshNanos >= 33_000_000L) ||
                lastFrameNanos - lastMeshNanos >= 250_000_000L) {
            triangles.clear();
            if (plane.tilted) {
                Vertex a = new Vertex(plane.point(0, 0), 0, 0), b = new Vertex(plane.point(1, 0), 1, 0);
                Vertex c = new Vertex(plane.point(1, 1), 1, 1), d = new Vertex(plane.point(0, 1), 0, 1);
                triangles.add(new Triangle(a, b, c)); triangles.add(new Triangle(a, c, d));
            } else buildSurface(plane, projector, camera);
            lastMeshNanos = lastFrameNanos;
            lastPlane = plane;
            lastProjector = projector;
        }
        drawable = !triangles.isEmpty();
        if (!drawable) { visibleFraction = 0; return; }
        if (lastFrameNanos - lastSampleNanos >= 100_000_000L) {
            lastSampleNanos = lastFrameNanos;
            sampleVisibility(camera, new Matrix4f(projection).mul(view), plane);
        }
    }

    private Placement resolvePlacement(Camera camera) {
        ModConfig config = mod.config();
        if (config.surfaceFollowView || !config.hasSurfaceAnchor()) return floorPlacement(camera);
        if (!Minecraft.getInstance().level.dimension().identifier().toString().equals(config.surfaceDimension)) return null;
        return new Placement(new Vec3(config.surfaceX, config.surfaceY, config.surfaceZ),
                new Vec3(config.surfaceNormalX, config.surfaceNormalY, config.surfaceNormalZ).normalize(), config.surfaceYaw);
    }

    private Placement floorPlacement(Camera camera) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null || client.player == null) return null;
        float tick = client.getDeltaTracker().getGameTimeDeltaPartialTick(!client.level.tickRateManager().isEntityFrozen(client.player));
        Vec3 feet = client.player.getPosition(tick);
        double yaw = Math.toRadians(camera.yRot()), distance = mod.config().surfaceDistance;
        Vec3 point = feet.add(-Math.sin(yaw) * distance, 0, Math.cos(yaw) * distance);
        BlockHitResult hit = trace(point.add(0, 1.25, 0), point.add(0, -6, 0), camera);
        return valid(hit) && hit.getDirection().getStepY() > 0 ? placement(hit, camera.yRot()) : null;
    }

    private static Placement placement(BlockHitResult hit, double yaw) {
        var n = hit.getDirection();
        return new Placement(hit.getLocation(), new Vec3(n.getStepX(), n.getStepY(), n.getStepZ()), yaw);
    }

    private Plane plane(Placement placement, Camera camera) {
        ModConfig config = mod.config();
        Minecraft client = Minecraft.getInstance();
        AABB bounds = client.player == null ? null : client.player.getBoundingBox();
        double playerWidth = bounds == null ? 0.6 : Math.max(bounds.maxX - bounds.minX, bounds.maxZ - bounds.minZ);
        double width = playerWidth * config.surfaceWidthMultiplier, height = width * 9 / 16;
        double fullWidth = width * (config.showChat ? 1.0 + (double)BrowserSurface.CHAT_WIDTH / BrowserSurface.VIDEO_WIDTH : 1);
        Vec3 normal = placement.normal;
        boolean tilted = config.surfaceFacingViewer && normal.y > 0.5;
        double yaw = Math.toRadians(placement.yaw);
        Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
        if (tilted) {
            normal = camera.position().subtract(placement.point).normalize();
            Vec3 horizontal = new Vec3(0, 1, 0).cross(normal);
            if (horizontal.lengthSqr() > 1e-8) right = horizontal.normalize();
        }
        right = right.subtract(normal.scale(right.dot(normal)));
        if (right.lengthSqr() < 1e-8) right = new Vec3(0, 1, 0).cross(normal);
        if (right.lengthSqr() < 1e-8) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 up = normal.cross(right).normalize();
        Vec3 center = placement.point.add(placement.normal.scale(OFFSET));
        // Tilting pivots around the bottom edge, so half the picture never enters the ground.
        if (tilted) center = center.add(up.scale(height / 2));
        return new Plane(center, right, up, normal, width, height, fullWidth, tilted);
    }

    private void buildSurface(Plane plane, Vec3 projector, Camera camera) {
        int columns = Math.clamp((int)Math.ceil(plane.fullWidth / 0.06), 12, 48);
        int rows = Math.clamp((int)Math.ceil(plane.height / 0.06), 8, 32);
        Sample[][] grid = new Sample[rows + 1][columns + 1];
        for (int y = 0; y <= rows; y++) for (int x = 0; x <= columns; x++) {
            grid[y][x] = surfaceSample((double)x / columns, (double)y / rows, plane, projector, camera);
        }
        for (int y = 0; y < rows; y++) for (int x = 0; x < columns; x++) {
            Sample a = grid[y][x], b = grid[y][x + 1], c = grid[y + 1][x + 1], d = grid[y + 1][x];
            Sample center = surfaceSample((x + 0.5) / columns, (y + 0.5) / rows, plane, projector, camera);
            if (sameFace(a, b) && sameFace(a, c) && sameFace(a, d) && sameFace(a, center)) {
                triangles.add(new Triangle(a.vertex, b.vertex, c.vertex));
                triangles.add(new Triangle(a.vertex, c.vertex, d.vertex));
            } else {
                clipFan(center, a, b, plane, projector, camera);
                clipFan(center, b, c, plane, projector, camera);
                clipFan(center, c, d, plane, projector, camera);
                clipFan(center, d, a, plane, projector, camera);
            }
        }
    }

    private Sample surfaceSample(double u, double v, Plane plane, Vec3 projector, Camera camera) {
        Vec3 target = plane.point(u, v), ray = target.subtract(projector);
        if (ray.lengthSqr() < 1e-8) return new Sample(u, v, null, null);
        double wrap = Math.max(0.75, plane.width);
        BlockHitResult hit = trace(projector, target.add(ray.normalize().scale(wrap)), camera);
        if (!valid(hit) || hit.getLocation().distanceToSqr(target) > wrap * wrap) return new Sample(u, v, null, null);
        var face = hit.getDirection();
        Vec3 normal = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
        return new Sample(u, v, new Vertex(hit.getLocation().add(normal.scale(OFFSET)), u, v), normal);
    }

    private static boolean sameFace(Sample a, Sample b) {
        return a.vertex != null && b.vertex != null && a.normal.dot(b.normal) > 0.9999 &&
                Math.abs(a.vertex.point.subtract(b.vertex.point).dot(a.normal)) < 0.0001;
    }

    /** Clip each small UV triangle to its hit faces; never bridge a hole or slope across a block corner. */
    private void clipFan(Sample a, Sample b, Sample c, Plane plane, Vec3 projector, Camera camera) {
        List<Sample> input = List.of(a, b, c);
        List<Sample> faces = new ArrayList<>(3);
        for (Sample point : input) if (point.vertex != null && faces.stream().noneMatch(face -> sameFace(face, point))) faces.add(point);
        for (Sample face : faces) {
            List<Vertex> polygon = new ArrayList<>(4);
            Sample previous = c;
            for (Sample current : input) {
                boolean before = sameFace(previous, face), inside = sameFace(current, face);
                if (before != inside) {
                    Sample in = before ? previous : current, out = before ? current : previous;
                    for (int step = 0; step < 9; step++) {
                        Sample middle = surfaceSample((in.u + out.u) / 2, (in.v + out.v) / 2, plane, projector, camera);
                        if (sameFace(middle, face)) in = middle; else out = middle;
                    }
                    polygon.add(in.vertex);
                }
                if (inside) polygon.add(current.vertex);
                previous = current;
            }
            for (int i = 1; i + 1 < polygon.size(); i++) {
                triangles.add(new Triangle(polygon.getFirst(), polygon.get(i), polygon.get(i + 1)));
            }
        }
    }

    private void sampleVisibility(Camera camera, Matrix4f projectionView, Plane plane) {
        Minecraft client = Minecraft.getInstance();
        List<AABB> entities = new ArrayList<>();
        var renderer = client.getEntityRenderDispatcher();
        var tickRate = client.level.tickRateManager();
        for (Entity entity : client.level.getEntities(camera.entity(),
                new AABB(eye, plane.center).inflate(plane.fullWidth + 1))) {
            if (TerrainVisibility.isViewer(entity, camera.entity())) continue;
            if (entity.isSpectator() || (client.player != null && entity.isInvisibleTo(client.player))) continue;
            if (!entity.shouldRender(eye.x, eye.y, eye.z) || renderer.getRenderer(entity) instanceof NoopRenderer<?>) continue;
            if (!client.level.isOutsideBuildHeight(entity.blockPosition())
                    && !client.levelRenderer.isSectionCompiledAndVisible(entity.blockPosition())) continue;
            float tick = client.getDeltaTracker().getGameTimeDeltaPartialTick(!tickRate.isEntityFrozen(entity));
            Vec3 offset = entity.getPosition(tick).subtract(entity.position());
            entities.add(entity.getBoundingBox().move(offset));
        }
        int visible = 0;
        for (int y = 0; y < 12; y++) for (int x = 0; x < 20; x++) {
            // Only the video contributes to the threshold, never the optional chat extension.
            double u = (x + 0.5) / 20 * plane.width / plane.fullWidth, v = (y + 0.5) / 12;
            Vec3 point = meshPoint(u, v);
            if (point == null) continue;
            Vec3 relative = point.subtract(eye);
            Vector4f clip = projectionView.transform(new Vector4f((float)relative.x, (float)relative.y, (float)relative.z, 1));
            if (Visibility.inFrustum(new Visibility.ClipPoint(clip.x, clip.y, clip.z, clip.w)) && clear(eye, point, camera, entities)) visible++;
        }
        visibleFraction = visible / 240.0;
    }

    private Vec3 meshPoint(double u, double v) {
        for (Triangle triangle : triangles) {
            Vertex a = triangle.a, b = triangle.b, c = triangle.c;
            double denominator = (b.v - c.v) * (a.u - c.u) + (c.u - b.u) * (a.v - c.v);
            if (Math.abs(denominator) < 1e-12) continue;
            double wa = ((b.v - c.v) * (u - c.u) + (c.u - b.u) * (v - c.v)) / denominator;
            double wb = ((c.v - a.v) * (u - c.u) + (a.u - c.u) * (v - c.v)) / denominator;
            double wc = 1 - wa - wb;
            if (wa >= -1e-7 && wb >= -1e-7 && wc >= -1e-7) return a.point.scale(wa).add(b.point.scale(wb)).add(c.point.scale(wc));
        }
        return null;
    }

    private static boolean clear(Vec3 origin, Vec3 point, Camera camera, List<AABB> entities) {
        Vec3 delta = point.subtract(origin);
        if (delta.lengthSqr() < 0.0001) return true;
        // Stop just before the picture; blocks behind it must not count as occluders.
        Vec3 end = point.subtract(delta.normalize().scale(OFFSET * 2));
        if (trace(origin, end, camera, true).getType() != HitResult.Type.MISS) return false;
        for (AABB bounds : entities) if (bounds.contains(origin) || bounds.clip(origin, end).isPresent()) return false;
        return true;
    }

    private static BlockHitResult trace(Vec3 start, Vec3 end, Camera camera) {
        return trace(start, end, camera, false);
    }

    private static BlockHitResult trace(Vec3 start, Vec3 end, Camera camera, boolean occlusion) {
        Minecraft client = Minecraft.getInstance();
        return client.level.clip(new ClipContext(start, end, ClipContext.Block.VISUAL,
                occlusion ? ClipContext.Fluid.ANY : ClipContext.Fluid.NONE, camera.entity()) {
            @Override public VoxelShape getBlockShape(BlockState state, BlockGetter level, BlockPos pos) {
                if (state.isAir() || state.is(Blocks.BARRIER)
                        || (occlusion && !client.levelRenderer.isSectionCompiledAndVisible(pos))) return Shapes.empty();
                return super.getBlockShape(state, level, pos);
            }
            @Override public VoxelShape getFluidShape(FluidState state, BlockGetter level, BlockPos pos) {
                // Match the sky's visibility rule: lava obscures the picture; transparent water does not.
                return occlusion && state.is(FluidTags.LAVA) && client.levelRenderer.isSectionCompiledAndVisible(pos)
                        ? super.getFluidShape(state, level, pos) : Shapes.empty();
            }
        });
    }

    private static boolean valid(BlockHitResult hit) { return hit.getType() == HitResult.Type.BLOCK && !hit.isInside(); }

    private static Vec3 look(Camera camera) {
        double yaw = Math.toRadians(camera.yRot()), pitch = Math.toRadians(camera.xRot());
        return new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
    }

    private static Vec3 intersection(Vec3 origin, Vec3 direction, Triangle triangle) {
        Vec3 edge1 = triangle.b.point.subtract(triangle.a.point), edge2 = triangle.c.point.subtract(triangle.a.point);
        Vec3 cross = direction.cross(edge2);
        double determinant = edge1.dot(cross);
        if (Math.abs(determinant) < 1e-10) return null;
        Vec3 relative = origin.subtract(triangle.a.point);
        double u = relative.dot(cross) / determinant;
        if (u < 0 || u > 1) return null;
        Vec3 q = relative.cross(edge1);
        double v = direction.dot(q) / determinant, distance = edge2.dot(q) / determinant;
        return v >= 0 && u + v <= 1 && distance > 0 ? origin.add(direction.scale(distance)) : null;
    }

    public void draw() {
        if (!drawable || mod.surface() == null || mod.surface().browser() == null || mod.surface().browser().getTextureView() == null) return;
        BufferBuilder buffer = new BufferBuilder(allocator, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (Triangle triangle : triangles) {
            add(buffer, triangle.a); add(buffer, triangle.b); add(buffer, triangle.c); add(buffer, triangle.c);
        }
        try (MeshData mesh = buffer.buildOrThrow()) {
            int size = mesh.vertexBuffer().remaining();
            if (vertices == null || size > vertexCapacity) {
                if (vertices != null) vertices.close();
                vertexCapacity = Math.max(size, 32768);
                vertices = new MappableRingBuffer(() -> "MCTube surface video", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_MAP_WRITE, vertexCapacity);
            }
            try (GpuBuffer.MappedView mapped = RenderSystem.getDevice().createCommandEncoder()
                    .mapBuffer(vertices.currentBuffer().slice(0, size), false, true)) {
                MemoryUtil.memCopy(mesh.vertexBuffer(), mapped.data());
            }
            Minecraft client = Minecraft.getInstance();
            int count = triangles.size() * 6;
            var index = RenderSystem.getSequentialBuffer(VertexFormat.Mode.QUADS);
            GpuBuffer indices = index.getBuffer(count);
            var transform = RenderSystem.getDynamicUniforms().writeTransform(view, new Vector4f(1, 1, 1, 1), new Vector3f(), new Matrix4f());
            try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                    () -> "MCTube surface screen", client.getMainRenderTarget().getColorTextureView(), OptionalInt.empty(),
                    client.getMainRenderTarget().getDepthTextureView(), OptionalDouble.empty())) {
                pass.setPipeline(PIPELINE);
                RenderSystem.bindDefaultUniforms(pass);
                pass.setUniform("DynamicTransforms", transform);
                pass.bindTexture("Sampler0", mod.surface().browser().getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                pass.setVertexBuffer(0, vertices.currentBuffer());
                pass.setIndexBuffer(indices, index.type());
                pass.drawIndexed(0, 0, count, 1);
            }
            vertices.rotate();
        }
    }

    private void add(BufferBuilder buffer, Vertex vertex) {
        Vec3 p = vertex.point.subtract(eye);
        buffer.addVertex((float)p.x, (float)p.y, (float)p.z).setUv((float)vertex.u, (float)vertex.v).setColor(255, 255, 255, 255);
    }

    @Override public void close() {
        drawable = false;
        triangles.clear();
        allocator.close();
        if (vertices != null) { vertices.close(); vertices = null; }
    }
}
