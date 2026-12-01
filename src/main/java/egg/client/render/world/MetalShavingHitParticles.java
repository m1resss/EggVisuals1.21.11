package egg.client.render.world;

import egg.client.util.ColorUtil;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public final class MetalShavingHitParticles {
    private static final int SEGMENTS = 12;
    private static final int LIMIT = 150;
    private static final Vector3f LIGHT = new Vector3f(-0.45f, 0.8f, -0.4f).normalize();

    private final List<Shaving> particles = new ArrayList<>();
    private final Quaternionf rotation = new Quaternionf();
    private final Vector3f normal = new Vector3f();
    private ClientWorld world;

    public void spawn(ClientWorld currentWorld, Vec3d origin, Vec3d look, boolean critical, int count,
                      float speed, float size, float lifetime, int tint, Random random) {
        useWorld(currentWorld);
        if (world == null) return;
        Vec3d away = new Vec3d(-look.x, 0, -look.z).normalize();
        if (away.lengthSquared() < 0.01) away = new Vec3d(0, 0, -1);
        Vec3d right = new Vec3d(-away.z, 0, away.x);
        double spread = Math.toRadians(critical ? 72 : 43);
        for (int i = 0; i < count; i++) {
            double across = (i + random.nextDouble(0.12, 0.88)) / count * 2 - 1;
            double angle = across * spread;
            double force = speed * random.nextDouble(0.28, 0.5) * (critical ? 1.15 : 1);
            Vec3d velocity = away.multiply(Math.cos(angle) * force * 0.50)
                    .add(right.multiply(Math.sin(angle) * force))
                    .add(0, random.nextDouble(0.18, 0.42) * force + 0.25, 0);
            Vec3d position = origin.add(away.multiply(0.12)).add(right.multiply(across * 0.15))
                    .add(0, random.nextDouble(-0.12, 0.07), 0);
            particles.add(new Shaving(position, velocity, size * random.nextFloat(0.70f, 1.22f),
                    lifetime * random.nextFloat(0.34f, 0.48f), tint,
                    random.nextFloat() * (float) Math.TAU, random.nextFloat(0.58f, 0.86f) * (float) Math.TAU,
                    random.nextFloat(7f, 13f) * (i % 2 == 0 ? 1f : -1f)));
        }
        if (particles.size() > LIMIT) particles.subList(0, particles.size() - LIMIT).clear();
    }

    public void render(ClientWorld currentWorld, VertexConsumerProvider consumers, Vec3d camera, float dt) {
        useWorld(currentWorld);
        if (particles.isEmpty()) return;
        VertexConsumer vertices = consumers.getBuffer(RenderLayers.debugQuads());
        double drag = Math.exp(-2.2 * dt);
        for (Iterator<Shaving> iterator = particles.iterator(); iterator.hasNext();) {
            Shaving particle = iterator.next();
            particle.age += dt;
            if (particle.age >= particle.life) {
                iterator.remove();
                continue;
            }
            particle.velocity = particle.velocity.add(0, -4.8 * dt, 0).multiply(drag);
            particle.position = particle.position.add(particle.velocity.multiply(dt));
            curl(vertices, particle, particle.position.subtract(camera));
        }
    }

    private void curl(VertexConsumer vertices, Shaving particle, Vec3d center) {
        float spin = particle.spin * particle.age;
        rotation.rotationYXZ(particle.phase + spin, -0.55f + spin * 0.48f, particle.phase - spin * 0.62f);
        float alpha = Math.clamp((1f - particle.age / particle.life) * 2.4f, 0f, 1f);
        Vector3f left = new Vector3f(), right = new Vector3f();
        Vector3f nextLeft = new Vector3f(), nextRight = new Vector3f();
        edge(particle, 0, left, right);
        for (int i = 0; i < SEGMENTS; i++) {
            float t = (i + 1f) / SEGMENTS;
            edge(particle, t, nextLeft, nextRight);
            float angle = particle.turn * (t - 0.5f / SEGMENTS);
            float light = Math.abs(normal.set((float) Math.cos(angle), 0.18f, (float) Math.sin(angle))
                    .normalize().rotate(rotation).dot(LIGHT));
            int metal = ColorUtil.lerp(0xFF282C33, particle.tint, 0.56f + light * 0.38f);
            int color = ColorUtil.withAlpha(ColorUtil.lerp(metal, 0xFFF6FAFF, light * light * light * 0.84f),
                    Math.round(242f * alpha));
            vertex(vertices, center, left, color);
            vertex(vertices, center, right, color);
            vertex(vertices, center, nextRight, color);
            vertex(vertices, center, nextLeft, color);
            left.set(nextLeft);
            right.set(nextRight);
        }
    }

    private void edge(Shaving particle, float t, Vector3f left, Vector3f right) {
        float angle = t * particle.turn;
        float radius = particle.size * (0.25f + 0.16f * t);
        float width = particle.size * (0.025f + 0.105f * (float) Math.sin(Math.PI * t));
        float x = radius * (float) Math.cos(angle);
        float z = radius * (float) Math.sin(angle);
        float y = (t - 0.5f) * particle.size * 0.65f;
        left.set(x, y - width, z).rotate(rotation);
        right.set(x, y + width, z).rotate(rotation);
    }

    private static void vertex(VertexConsumer vertices, Vec3d center, Vector3f point, int color) {
        vertices.vertex((float) center.x + point.x, (float) center.y + point.y, (float) center.z + point.z).color(color);
    }

    private void useWorld(ClientWorld currentWorld) {
        if (world != currentWorld) {
            particles.clear();
            world = currentWorld;
        }
    }

    public void clear() {
        useWorld(null);
    }

    private static final class Shaving {
        Vec3d position;
        Vec3d velocity;
        float age;
        final float size;
        final float life;
        final int tint;
        final float phase;
        final float turn;
        final float spin;

        Shaving(Vec3d position, Vec3d velocity, float size, float life, int tint, float phase, float turn, float spin) {
            this.position = position;
            this.velocity = velocity;
            this.size = size;
            this.life = life;
            this.tint = tint;
            this.phase = phase;
            this.turn = turn;
            this.spin = spin;
        }
    }
}
