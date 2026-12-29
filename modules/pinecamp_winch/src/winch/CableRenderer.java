package winch;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** One world-space recovery line, submitted by WinchClient at AFTER_ENTITIES. */
@net.neoforged.fml.common.EventBusSubscriber(modid=suite.VetturaSuite.ID,value=net.neoforged.api.distmarker.Dist.CLIENT)
public final class CableRenderer {
    @net.neoforged.bus.api.SubscribeEvent public static void onRender(RenderLevelStageEvent event) {
        WinchClient.draw(event);
        reeving(event);
    }
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    private static final int[] WIRE = {0x333b44, 0x59636b, 0xc0cdd1, 0x404a53,
                                       0x28313b, 0x49535d, 0x94a6b1, 0x39414b};
    private static final int DARK = 0x31383f, SILVER = 0xc9d4d9, ORANGE = 0xff741d;
    private static final double RADIUS = .025;

    private final VertexConsumer out;
    private final Matrix4f pose;
    private final Matrix3f normals;
    private final Vector3f normal = new Vector3f();
    private final Vector3f edge = new Vector3f();
    private final Vector3f[] first = ring(), second = ring();
    private final Vec3 span, side;
    private final double length, drop;
    private final int[] lights;

    private CableRenderer(VertexConsumer out, Matrix4f pose, Matrix3f normals, Vec3 span,
                          double drop, int[] lights) {
        this.out = out;
        this.pose = pose;
        this.normals = normals;
        this.span = span;
        this.length = span.length();
        this.drop = drop;
        this.lights = lights;
        // A single horizontal axis keeps the strands aligned around the bend.
        this.side = span.horizontalDistance() < 1.e-4 ? new Vec3(1, 0, 0)
                : new Vec3(span.z, 0, -span.x).normalize();
    }

    public static void draw(RenderLevelStageEvent event, Vec3 start, Vec3 end, boolean active, boolean held) {
        var mc = Minecraft.getInstance();
        ClientLevel world = mc.level;
        if (world == null || start == null || end == null) return;
        Vec3 span = end.subtract(start);
        double length = span.length();
        if (!Double.isFinite(length) || length < .04) return;
        // Do all world-coordinate subtraction in doubles, before converting to the GPU pose.
        Vec3 offset = start.subtract(event.getCamera().getPosition());
        var frame = event.getPoseStack().last();
        Matrix4f pose = new Matrix4f(frame.pose()).translate((float)offset.x, (float)offset.y, (float)offset.z);
        double drop = sag(world, start, span, active, held);
        Vec3 center = start.add(span.scale(.5)).add(0, -drop, 0);
        double clearance = center.y - floor(world, center);
        double time = (double)world.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        // Use local sky and block light, including for lines running out of a garage.
        int[] light = new int[1 + Math.min(48, (int)Math.ceil(length))];
        for (int i = 0; i < light.length; i++) {
            double t = i / (light.length - 1.0);
            Vec3 p = start.add(span.scale(t)).add(0, .04 - 4*t*(1-t)*drop, 0);
            light[i] = LevelRenderer.getLightColor(world, BlockPos.containing(p));
        }
        // The normal entity pass supplies depth, fog, lightmap and shader-pack attributes.
        var buffers = mc.renderBuffers().bufferSource();
        var layer = RenderType.entityCutoutNoCull(WHITE, false);
        var cable = new CableRenderer(buffers.getBuffer(layer), pose, frame.normal(), span, drop, light);
        cable.emit(active, time, clearance);
        buffers.endBatch(layer);
    }

    /** Twin falls pay out with the hanging block, including while no line
     * is attached to a target. Tension here is vertical, not a winch catenary. */
    private static void reeving(RenderLevelStageEvent e) {
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES)return;
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null)return;
        Vec3 view=e.getCamera().getPosition();
        float f=e.getPartialTick().getGameTimeDeltaPartialTick(false);
        for(var ent:mc.level.entitiesForRendering()){
            if(!(ent instanceof com.antaurora.vettura.vehicle.PickupTruckEntity crane)
               || crane.isRemoved() || crane.isInvisible() || crane.vehicleType()==null
               || !Hooks.ATLAS.equals(crane.vehicleType().id))continue;
            if(!mc.getEntityRenderDispatcher().shouldRender(crane,e.getFrustum(),view.x,view.y,view.z))continue;
            double drop=2.35*Hooks.drop(crane,"hook",f);
            if(drop<.003)continue;
            var stack=e.getPoseStack().last();
            var buffers=mc.renderBuffers().bufferSource();
            var type=RenderType.entityCutoutNoCull(WHITE,false);
            for(int s=-1;s<=1;s+=2) {
                var a=crane.framePoint(-6.35,.088*s,4.284,f);
                var b=crane.framePoint(-6.35,.088*s,4.284-drop,f);
                var dir=b.subtract(a);
                var o=a.subtract(view);
                int light=LevelRenderer.getLightColor(mc.level,BlockPos.containing(a.lerp(b,.5)));
                var pose=new Matrix4f(stack.pose()).translate((float)o.x,(float)o.y,(float)o.z);
                var line=new CableRenderer(buffers.getBuffer(type),pose,stack.normal(),dir,0,new int[]{light,light});
                line.rod(Vec3.ZERO,dir,.018,DARK,light);
            }
            buffers.endBatch(type);
        }
    }

    private static double floor(ClientLevel world, Vec3 p) {
        BlockPos pos = BlockPos.containing(p);
        if (!world.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return Double.NEGATIVE_INFINITY;
        for (int i = 0; i < 2; i++, pos = pos.below()) {
            var state = world.getBlockState(pos);
            if (state.isAir()) continue;
            var shape = state.getCollisionShape(world, pos);
            // The two transverse coordinates for the Y axis are Z and X.
            double y = pos.getY() + shape.max(Direction.Axis.Y, p.z - pos.getZ(), p.x - pos.getX());
            if (Double.isFinite(y)) return y;
        }
        return Double.NEGATIVE_INFINITY;
    }

    private static double sag(ClientLevel world, Vec3 start, Vec3 span, boolean active, boolean held) {
        double horizontal = span.horizontalDistance();
        double drop = active ? Math.min(.024, .003*horizontal)
                : Math.min(held ? .48 : .38, horizontal*(held ? .075 : .043));
        // Limit the whole parabola rather than snapping individual vertices to block edges.
        int probes = Math.min(96, (int)Math.ceil(horizontal * 4));
        for (int i = 1; i < probes && drop > 0; i++) {
            double t = (double)i / probes;
            Vec3 p = start.add(span.scale(t));
            double room = p.y - floor(world, p) - RADIUS - .008;
            drop = Math.min(drop, Math.max(0, room / (4*t*(1-t))));
        }
        return drop;
    }

    private Vec3 at(double t) {
        return span.scale(t).add(0, -4*t*(1-t)*drop, 0);
    }

    private Vec3 tangent(double t) {
        return span.add(0, (8*t-4)*drop, 0).normalize();
    }

    private void emit(boolean active, double time, double clearance) {
        double size = Math.min(1, length / 1.46);
        double inset = .156*size/length;
        int segments = Math.max(4, Math.min(384, (int)Math.ceil(length*12)));
        double phase = active ? time*.19 : 0;
        double turns = Math.min(length*5.65, segments*.52);
        Vector3f[] a = first, b = second;
        int lastLight = lights[0];
        for (int i = 0; i <= segments; i++) {
            double t = inset + (1-2*inset)*i/segments;
            Vec3 up = tangent(t).cross(side);
            circle(b, at(t), side, up, RADIUS*Math.min(1, size*1.45), phase + t*turns);
            int light = lights[(int)Math.round(t*(lights.length-1))];
            if (i > 0) walls(a, b, 0, lastLight, light);
            Vector3f[] temp = a; a = b; b = temp;
            lastLight = light;
        }
        fitting(Vec3.ZERO, tangent(0), size, lights[0]);
        fitting(span, tangent(1).scale(-1), size, lights[lights.length-1]);
        if (length > .65) marker(size, time, clearance);
    }

    private void fitting(Vec3 end, Vec3 inward, double size, int light) {
        Vec3 along = inward.scale(size);
        Vec3 up = inward.cross(side).scale((inward.dot(span) < 0 ? -1 : 1)*size);
        // Crimped thimble, high-visibility sleeve and two retaining collars.
        rod(end.add(along.scale(.127)), end.add(along.scale(.215)), .048*size, SILVER, light);
        rod(end.add(along.scale(.209)), end.add(along.scale(.412)), .045*size, ORANGE, light);
        for (double s : new double[]{.201, .39})
            rod(end.add(along.scale(s)), end.add(along.scale(s+.027)), .051*size, DARK, light);
        rod(end.add(along.scale(.343)), end.add(along.scale(.361)), .047*size, SILVER, light);
        // Curved forged hook with a contrasting spring gate. The outside of the bend
        // touches the anchor, leaving the eye and sleeve on the visible side.
        Vec3 neck = end.add(along.scale(.143));
        Vec3 low = end.add(along.scale(.079)).add(up.scale(-.066));
        Vec3 heel = end.add(along.scale(.029)).add(up.scale(-.052));
        Vec3 tip = end.add(along.scale(.013)).add(up.scale(.012));
        Vec3 crown = end.add(along.scale(.041)).add(up.scale(.064));
        Vec3 gate = end.add(along.scale(.085)).add(up.scale(.055));
        // Shared cross sections at the bends keep the hook solid from every angle.
        Vec3[] path = {neck, low, heel, tip, crown, gate};
        Vector3f[] a = first, b = second;
        for (int i = 0; i < path.length; i++) {
            Vec3 dir = path[Math.min(5, i+1)].subtract(path[Math.max(0, i-1)]).normalize();
            circle(b, path[i], side, dir.cross(side), (.029-.0016*i)*size, Math.PI/8);
            if (i > 0) walls(a, b, i == 1 ? 0xe55b13 : i == 5 ? 0xff9134 : ORANGE, light, light);
            Vector3f[] temp = a; a = b; b = temp;
        }
        for (int i = 1; i <= 5; i += 2)
            quad(a[0], a[i], a[i+1], a[i+2], 0xff9134, light, light);
        rod(gate, neck.add(up.scale(-.012)), .009*size, SILVER, light);
    }

    private void marker(double size, double time, double clearance) {
        Vec3 center = at(.5), axis = span.normalize();
        Vec3 half = axis.scale(.176*size);
        Vec3 down = axis.cross(side).scale(-Math.min(.29*size, Math.max(.045, clearance-.018)));
        Vec3 fold = side.scale((.045 + .018*Math.sin(.18*time))*size);
        int light = lights[lights.length/2];
        rod(center.subtract(half), center.add(half), .034*Math.min(1, size*1.45), 0xee471e, light);
        // A folded fluorescent pennant with a reflective band. Offset the bottom
        // corner to keep the flag visible when looking directly along the line.
        Vec3 tip = center.add(down).add(fold.scale(1.55)).add(axis.scale(.036*size));
        for (int s : new int[]{-1, 1}) {
            Vec3 outer = center.add(half.scale(s)), ridge = center.add(fold.scale(.38));
            Vec3 bottom = tip.add(half.scale(s*.11));
            Vec3 p = outer.lerp(bottom, .43), q = ridge.lerp(tip, .43);
            Vec3 r = outer.lerp(bottom, .57), u = ridge.lerp(tip, .57);
            cloth(outer, ridge, q, p, s < 0 ? 0xff451d : 0xe52a12, light);
            cloth(p, q, u, r, 0xffdc86, light);
            cloth(r, u, tip, bottom, s < 0 ? 0xff8622 : 0xff6718, light);
        }
    }

    private static Vector3f[] ring() {
        Vector3f[] r = new Vector3f[8];
        for (int i = 0; i < r.length; i++) r[i] = new Vector3f();
        return r;
    }

    private static void circle(Vector3f[] ring, Vec3 center, Vec3 x, Vec3 y, double radius, double phase) {
        double a = radius*Math.cos(phase), b = radius*Math.sin(phase);
        for (Vector3f v : ring) {
            v.set((float)(center.x+a*x.x+b*y.x), (float)(center.y+a*x.y+b*y.y),
                  (float)(center.z+a*x.z+b*y.z));
            double tmp = (a-b)*.7071067811865476;
            b = (a+b)*.7071067811865476;
            a = tmp;
        }
    }

    private void rod(Vec3 a, Vec3 b, double radius, int color, int light) {
        Vec3 axis = b.subtract(a).normalize();
        Vec3 y = axis.cross(side).normalize();
        circle(first, a, side, y, radius, Math.PI/8);
        circle(second, b, side, y, radius, Math.PI/8);
        walls(first, second, color, light, light);
        for (int i = 1; i <= 5; i += 2) {
            quad(first[0], first[i+2], first[i+1], first[i], color, light, light);
            quad(second[0], second[i], second[i+1], second[i+2], color, light, light);
        }
    }

    private void walls(Vector3f[] a, Vector3f[] b, int color, int la, int lb) {
        for (int i = 0; i < 8; i++) {
            int j = (i+1)&7;
            quad(a[i], a[j], b[j], b[i], color == 0 ? WIRE[i] : color, la, lb);
        }
    }

    private void cloth(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int color, int light) {
        quad(a.toVector3f(), b.toVector3f(), c.toVector3f(), d.toVector3f(), color, light, light);
    }

    private void quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, int color, int la, int lb) {
        normal.set(b).sub(a).cross(edge.set(d).sub(a));
        if (normal.lengthSquared() < 1.e-17f) return;
        normals.transform(normal).normalize();
        vertex(a, color, la, 0, 0);
        vertex(b, color, la, 1, 0);
        vertex(c, color, lb, 1, 1);
        vertex(d, color, lb, 0, 1);
    }

    private void vertex(Vector3f p, int color, int light, float u, float v) {
        out.addVertex(pose, p.x, p.y, p.z).setColor(color >> 16, (color >> 8)&255, color&255, 255)
                .setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(normal.x, normal.y, normal.z);
    }
}
