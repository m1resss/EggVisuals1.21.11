package egg.client.render.world;

import com.mojang.blaze3d.vertex.VertexFormat.DrawMode;
import egg.client.render.shader.MeshDrawUtil;
import egg.client.render.shader.Pipelines;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.BufferAllocator;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.component.type.DyedColorComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public final class LegoKillRenderer {
    private static final float MORPH_END_SEC = 0.84f;
    private static final float BREAK_AT_SEC = 2.35f;
    private static final float FADE_START_SEC = 3.85f;
    private static final float TOTAL_SEC = 4.35f;
    private static final int MAX_EFFECTS = 6;
    private static final int MAX_DEBRIS = 180;

    private static final int[] LEGO_TORSO_PALETTE = {
            0xFFD42424,
            0xFF1F6EE0,
            0xFF28A446,
            0xFFE8781C,
            0xFF2B2D36,
            0xFF009FC8,
            0xFF7D34B8
    };

    private static final int[] LEGO_LEG_PALETTE = {
            0xFF1B4596,
            0xFF242730,
            0xFF563922,
            0xFF3E444D,
            0xFF1D625C
    };

    private static final int[] LEGO_BRICK_PALETTE = {
            0xFFF7CE28,
            0xFFDF2929,
            0xFF1E75E6,
            0xFF2EAA48,
            0xFFF4811F,
            0xFFEBEFF5,
            0xFF252730
    };

    private final KillModelPass modelPass;
    private final List<LegoEffect> effects = new ArrayList<>();
    private final List<BrickPiece> debris = new ArrayList<>();
    private final Random random = new Random();
    private BufferAllocator allocator;
    private ClientWorld lastWorld;
    private long lastFrameNanos;

    public LegoKillRenderer(KillModelPass modelPass) {
        this.modelPass = modelPass;
    }

    public boolean spawn(MinecraftClient client, Entity entity, Vec3d position, double height, double width,
                         EntityRenderState model, boolean playSound) {
        if (client == null || client.world == null || client.player == null) return false;
        ClientWorld world = client.world;
        if (lastWorld != world) {
            clear();
            lastWorld = world;
        }

        Vec3d origin = snapToFloor(client, world, position);
        float h = (float) MathHelper.clamp(height, 1.0, 2.6);
        float yaw = model instanceof LivingEntityRenderState living ? living.bodyYaw : (entity != null ? entity.getYaw() : 0.0f);
        LegoPalette palette = extractPalette(client, entity, model, origin);

        if (effects.size() >= MAX_EFFECTS) {
            effects.removeFirst();
        }
        effects.add(new LegoEffect(world, origin, h, yaw, model, palette, System.nanoTime()));

        if (playSound) {
            world.playSoundClient(origin.x, origin.y + h * 0.4, origin.z,
                    SoundEvents.BLOCK_BAMBOO_WOOD_PLACE, SoundCategory.PLAYERS, 0.55f, 1.55f, false);
        }
        return true;
    }

    public void render(MatrixStack matrices, Camera camera, float tickDelta, Vec3d camPos, boolean playSound) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null) {
            clear();
            return;
        }
        if (lastWorld != client.world) {
            clear();
            lastWorld = client.world;
        }

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Math.min((now - lastFrameNanos) / 1_000_000_000.0f, 0.05f);
        lastFrameNanos = now;

        Iterator<LegoEffect> it = effects.iterator();
        while (it.hasNext()) {
            LegoEffect effect = it.next();
            if (effect.world != client.world) {
                it.remove();
                continue;
            }
            float age = (now - effect.startedNanos) / 1_000_000_000.0f;
            if (!effect.torsoClicked && age >= 0.46f) {
                effect.torsoClicked = true;
                if (playSound) {
                    client.world.playSoundClient(effect.position.x, effect.position.y + effect.height * 0.55f, effect.position.z,
                            SoundEvents.BLOCK_BONE_BLOCK_PLACE, SoundCategory.PLAYERS, 0.45f, 1.65f, false);
                }
            }
            if (!effect.headClicked && age >= 0.78f) {
                effect.headClicked = true;
                if (playSound) {
                    client.world.playSoundClient(effect.position.x, effect.position.y + effect.height * 0.85f, effect.position.z,
                            SoundEvents.BLOCK_BAMBOO_WOOD_PLACE, SoundCategory.PLAYERS, 0.55f, 1.82f, false);
                }
            }
            if (!effect.shattered && age >= BREAK_AT_SEC) {
                effect.shattered = true;
                shatterFigure(client, effect, playSound);
                it.remove();
            }
        }

        if (effects.isEmpty() && debris.isEmpty()) {
            return;
        }

        for (LegoEffect effect : effects) {
            float age = (now - effect.startedNanos) / 1_000_000_000.0f;
            if (age < MORPH_END_SEC + 0.08f && effect.model != null) {
                float t = MathHelper.clamp(age / MORPH_END_SEC, 0.0f, 1.0f);
                float front = MathHelper.lerp(smooth(t), -0.08f, 1.24f);
                float opacity = smooth(MathHelper.clamp(age / 0.04f, 0.0f, 1.0f));
                modelPass.render(client, effect.model, effect.position, effect.height, matrices, camera, camPos,
                        Pipelines.LEGO_MORPH, front, t, age, opacity, effect.palette.torsoColor);
            }
        }

        updateDebris(client, dt, playSound);

        if (allocator == null) {
            allocator = new BufferAllocator(131072);
        }
        try {
            BufferBuilder mesh = new BufferBuilder(allocator, DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR_NORMAL);
            for (LegoEffect effect : effects) {
                float age = (now - effect.startedNanos) / 1_000_000_000.0f;
                emitAssembledFigure(mesh, effect, age, camPos);
            }
            for (BrickPiece piece : debris) {
                float fade = 1.0f - smooth(MathHelper.clamp((piece.age - (FADE_START_SEC - BREAK_AT_SEC))
                        / (TOTAL_SEC - FADE_START_SEC), 0.0f, 1.0f));
                if (fade <= 0.01f) continue;
                emitDebrisPiece(mesh, piece, fade, camPos);
            }
            var built = mesh.endNullable();
            if (built != null) {
                MeshDrawUtil.drawLabeled(Pipelines.LEGO_FIGURE, built, "Egg lego kill figure");
            }
        } finally {
            allocator.reset();
        }
    }

    private void emitAssembledFigure(BufferBuilder mesh, LegoEffect effect, float age, Vec3d camPos) {
        float tMorph = MathHelper.clamp(age / MORPH_END_SEC, 0.0f, 1.0f);
        float front = MathHelper.lerp(smooth(tMorph), -0.08f, 1.24f);
        float figureScale = figureScaleFor(effect.height);
        float settle = smooth(MathHelper.clamp((age - 0.65f) / 0.55f, 0.0f, 1.0f));

        Vector3f basePos = new Vector3f(
                (float) (effect.position.x - camPos.x),
                (float) (effect.position.y - camPos.y),
                (float) (effect.position.z - camPos.z)
        );
        float yawRad = (float) Math.toRadians(-effect.yaw);
        Quaternionf rootRot = new Quaternionf().rotationY(yawRad);

        float baseAnim = partAppear(front, -0.04f, 0.20f);
        if (baseAnim > 0.01f) {
            float s = figureScale * popScale(baseAnim);
            emitBaseplate(mesh, basePos, rootRot, s, effect.palette.plateColor, effect.palette.studAccentColor, baseAnim);
        }

        float legsAnim = partAppear(front, 0.04f, 0.42f);
        if (legsAnim > 0.01f) {
            float s = figureScale * popScale(legsAnim);
            emitPelvis(mesh, basePos, rootRot, s, effect.palette.beltColor, legsAnim);
            emitLeg(mesh, basePos, rootRot, s, -0.112f, effect.palette.legColor, legsAnim);
            emitLeg(mesh, basePos, rootRot, s, 0.112f, effect.palette.legColor, legsAnim);
        }

        float torsoAnim = partAppear(front, 0.34f, 0.68f);
        if (torsoAnim > 0.01f) {
            float s = figureScale * popScale(torsoAnim);
            emitTorso(mesh, basePos, rootRot, s, effect.palette.torsoColor, effect.palette.skinColor, torsoAnim);
        }

        float armsAnim = partAppear(front, 0.42f, 0.75f);
        if (armsAnim > 0.01f) {
            float s = figureScale * popScale(armsAnim);
            float armPosePitch = settle * 0.14f;
            emitArmAndHand(mesh, basePos, rootRot, s, -1.0f, armPosePitch, effect.palette.sleeveColor, effect.palette.handColor, armsAnim);
            emitArmAndHand(mesh, basePos, rootRot, s, 1.0f, armPosePitch * 0.7f, effect.palette.sleeveColor, effect.palette.handColor, armsAnim);
        }

        float headAnim = partAppear(front, 0.65f, 0.98f);
        if (headAnim > 0.01f) {
            float s = figureScale * popScale(headAnim);
            float headTurn = settle * (float) Math.toRadians(5.0f);
            emitHeadAndStud(mesh, basePos, rootRot, s, headTurn, effect.palette.skinColor, effect.palette.helmetColor, headAnim);
        }
    }

    private void emitDebrisPiece(BufferBuilder mesh, BrickPiece piece, float fade, Vec3d camPos) {
        Vector3f pos = new Vector3f(
                (float) (piece.x - camPos.x),
                (float) (piece.y - camPos.y),
                (float) (piece.z - camPos.z)
        );
        Quaternionf rot = new Quaternionf().rotationXYZ(piece.pitch, piece.yaw, piece.roll);
        float scale = piece.scale * MathHelper.clamp(fade * 1.4f, 0.0f, 1.0f);
        switch (piece.kind) {
            case HEAD -> emitHeadLocal(mesh, pos, rot, scale, piece.color, piece.secondaryColor, fade);
            case TORSO -> emitTorsoLocal(mesh, pos, rot, scale, piece.color, piece.secondaryColor, fade);
            case LEG -> emitLegLocal(mesh, pos, rot, scale, piece.color, fade);
            case ARM -> emitArmLocal(mesh, pos, rot, scale, piece.side, piece.color, piece.secondaryColor, fade);
            case STUD -> emitStudBrick(mesh, pos, rot, scale, piece.color, fade);
            case BRICK_1X2 -> emitBrick2x1(mesh, pos, rot, scale, piece.color, fade);
        }
    }

    private void emitBaseplate(BufferBuilder mesh, Vector3f origin, Quaternionf rot, float s, int plateColor, int studColor, float alpha) {
        emitChamferedBox(mesh, origin, rot, 0.0f, 0.028f * s, 0.0f, 0.34f * s, 0.028f * s, 0.24f * s, 0.010f * s, plateColor, alpha, 0.88f);
        float[] sx = {-0.205f, 0.0f, 0.205f};
        float[] sz = {-0.145f, 0.145f};
        for (float px : sx) {
            for (float pz : sz) {
                emitStud(mesh, origin, rot, px * s, 0.056f * s, pz * s, 0.056f * s, 0.028f * s, studColor, alpha);
            }
        }
    }

    private void emitPelvis(BufferBuilder mesh, Vector3f origin, Quaternionf rot, float s, int beltColor, float alpha) {
        emitChamferedBox(mesh, origin, rot, 0.0f, 0.625f * s, 0.0f, 0.212f * s, 0.042f * s, 0.108f * s, 0.010f * s, beltColor, alpha, 0.85f);
        emitChamferedBox(mesh, origin, rot, 0.0f, 0.545f * s, 0.0f, 0.018f * s, 0.060f * s, 0.082f * s, 0.004f * s, beltColor, alpha, 0.72f);
    }

    private void emitLeg(BufferBuilder mesh, Vector3f origin, Quaternionf rot, float s, float cx, int legColor, float alpha) {
        emitCylinderX(mesh, origin, rot, (cx - 0.092f) * s, (cx + 0.092f) * s, 0.545f * s, 0.0f, 0.098f * s, 12, legColor, alpha);
        emitChamferedBox(mesh, origin, rot, cx * s, 0.365f * s, 0.0f, 0.092f * s, 0.185f * s, 0.098f * s, 0.008f * s, legColor, alpha, 0.92f);
        emitChamferedBox(mesh, origin, rot, cx * s, 0.126f * s, 0.028f * s, 0.092f * s, 0.058f * s, 0.128f * s, 0.009f * s, legColor, alpha, 0.90f);
    }

    private void emitLegLocal(BufferBuilder mesh, Vector3f pos, Quaternionf rot, float s, int legColor, float alpha) {
        emitCylinderX(mesh, pos, rot, -0.092f * s, 0.092f * s, 0.20f * s, 0.0f, 0.098f * s, 12, legColor, alpha);
        emitChamferedBox(mesh, pos, rot, 0.0f, 0.02f * s, 0.0f, 0.092f * s, 0.185f * s, 0.098f * s, 0.008f * s, legColor, alpha, 0.92f);
        emitChamferedBox(mesh, pos, rot, 0.0f, -0.215f * s, 0.028f * s, 0.092f * s, 0.058f * s, 0.128f * s, 0.009f * s, legColor, alpha, 0.90f);
    }

    private void emitTorso(BufferBuilder mesh, Vector3f origin, Quaternionf rot, float s, int torsoColor, int neckColor, float alpha) {
        emitTrapezoidTorso(mesh, origin, rot, 0.665f * s, 1.155f * s, 0.214f * s, 0.164f * s, 0.112f * s, 0.102f * s, torsoColor, alpha);
        emitCylinderY(mesh, origin, rot, 0.0f, 1.155f * s, 1.242f * s, 0.0f, 0.068f * s, 0.064f * s, 12, neckColor, alpha, false, 0.78f);
    }

    private void emitTorsoLocal(BufferBuilder mesh, Vector3f pos, Quaternionf rot, float s, int torsoColor, int neckColor, float alpha) {
        emitTrapezoidTorso(mesh, pos, rot, -0.24f * s, 0.25f * s, 0.214f * s, 0.164f * s, 0.112f * s, 0.102f * s, torsoColor, alpha);
        emitCylinderY(mesh, pos, rot, 0.0f, 0.25f * s, 0.335f * s, 0.0f, 0.068f * s, 0.064f * s, 12, neckColor, alpha, false, 0.78f);
    }

    private void emitArmAndHand(BufferBuilder mesh, Vector3f origin, Quaternionf rootRot, float s, float side,
                                float extraPitch, int sleeveColor, int handColor, float alpha) {
        Vector3f shoulder = rotateVec(rootRot, side * 0.174f * s, 1.090f * s, 0.0f).add(origin);
        Quaternionf armRot = new Quaternionf(rootRot).rotateX(extraPitch).rotateZ(side * 0.17f);
        emitArmLocal(mesh, shoulder, armRot, s, side, sleeveColor, handColor, alpha);
    }

    private void emitArmLocal(BufferBuilder mesh, Vector3f shoulderPos, Quaternionf armRot, float s, float side,
                              int sleeveColor, int handColor, float alpha) {
        Vector3f upperStart = new Vector3f(0.0f, 0.0f, 0.0f);
        Vector3f elbow = new Vector3f(side * 0.056f * s, -0.210f * s, 0.032f * s);
        Vector3f wrist = new Vector3f(side * 0.062f * s, -0.388f * s, 0.098f * s);
        Vector3f wristTip = new Vector3f(side * 0.062f * s, -0.432f * s, 0.118f * s);
        Vector3f handCenter = new Vector3f(side * 0.062f * s, -0.482f * s, 0.136f * s);

        emitTaperedTube(mesh, shoulderPos, armRot, upperStart, elbow, 0.056f * s, 0.053f * s, 10, sleeveColor, alpha, true, true);
        emitTaperedTube(mesh, shoulderPos, armRot, elbow, wrist, 0.052f * s, 0.047f * s, 10, sleeveColor, alpha, false, true);
        emitTaperedTube(mesh, shoulderPos, armRot, wrist, wristTip, 0.028f * s, 0.026f * s, 8, handColor, alpha, false, false);

        Quaternionf handRot = new Quaternionf(armRot).rotateX(0.32f).rotateY(side * -0.18f);
        Vector3f worldHandCenter = new Vector3f(handCenter).rotate(armRot).add(shoulderPos);
        emitCClawHand(mesh, worldHandCenter, handRot, 0.056f * s, 0.030f * s, 0.050f * s, 10, handColor, alpha);
    }

    private void emitHeadAndStud(BufferBuilder mesh, Vector3f origin, Quaternionf rootRot, float s, float headTurn,
                                 int skinColor, int helmetColor, float alpha) {
        Vector3f headBase = rotateVec(rootRot, 0.0f, 1.222f * s, 0.0f).add(origin);
        Quaternionf headRot = new Quaternionf(rootRot).rotateY(headTurn);
        emitHeadLocal(mesh, headBase, headRot, s, skinColor, helmetColor, alpha);
    }

    private void emitHeadLocal(BufferBuilder mesh, Vector3f pos, Quaternionf rot, float s, int skinColor, int helmetColor, float alpha) {
        int segs = 24;
        float r = 0.162f * s;
        float rNeck = 0.094f * s;
        float rCrown = 0.104f * s;
        float rStud = 0.076f * s;

        emitCylinderY(mesh, pos, rot, 0.0f, 0.0f, 0.032f * s, 0.0f, rNeck, r, segs, skinColor, alpha, false, 0.85f);
        emitCylinderY(mesh, pos, rot, 0.0f, 0.032f * s, 0.252f * s, 0.0f, r, r, segs, skinColor, alpha, true, 1.0f);
        emitCylinderY(mesh, pos, rot, 0.0f, 0.252f * s, 0.294f * s, 0.0f, r, rCrown, segs, skinColor, alpha, false, 0.96f);
        emitDiscY(mesh, pos, rot, 0.294f * s, rStud * 0.92f, rCrown, segs, skinColor, alpha, false);
        emitStud(mesh, pos, rot, 0.0f, 0.294f * s, 0.0f, rStud, 0.048f * s, skinColor, alpha);

        if ((helmetColor & 0xFF000000) != 0 && helmetColor != skinColor) {
            emitCylinderY(mesh, pos, rot, 0.0f, 0.214f * s, 0.280f * s, 0.0f, r * 1.035f, rCrown * 1.02f, segs, helmetColor, alpha, false, 0.95f);
            emitDiscY(mesh, pos, rot, 0.214f * s, r, r * 1.035f, segs, helmetColor, alpha, true);
            emitDiscY(mesh, pos, rot, 0.280f * s, rCrown, rCrown * 1.02f, segs, helmetColor, alpha, false);
        }
    }

    private void emitStudBrick(BufferBuilder mesh, Vector3f pos, Quaternionf rot, float s, int color, float alpha) {
        emitCylinderY(mesh, pos, rot, 0.0f, -0.045f * s, 0.045f * s, 0.0f, 0.085f * s, 0.085f * s, 14, color, alpha, false, 0.92f);
        emitDiscY(mesh, pos, rot, -0.045f * s, 0.002f * s, 0.085f * s, 14, color, alpha, true);
        emitDiscY(mesh, pos, rot, 0.045f * s, 0.002f * s, 0.085f * s, 14, color, alpha, false);
        emitStud(mesh, pos, rot, 0.0f, 0.045f * s, 0.0f, 0.056f * s, 0.032f * s, color, alpha);
    }

    private void emitBrick2x1(BufferBuilder mesh, Vector3f pos, Quaternionf rot, float s, int color, float alpha) {
        float hw = 0.145f * s;
        float hh = 0.072f * s;
        float hd = 0.078f * s;
        emitChamferedBox(mesh, pos, rot, 0.0f, 0.0f, 0.0f, hw, hh, hd, 0.008f * s, color, alpha, 0.95f);
        emitStud(mesh, pos, rot, -0.072f * s, hh, 0.0f, 0.048f * s, 0.028f * s, color, alpha);
        emitStud(mesh, pos, rot, 0.072f * s, hh, 0.0f, 0.048f * s, 0.028f * s, color, alpha);
    }

    private void emitStud(BufferBuilder mesh, Vector3f origin, Quaternionf rot, float cx, float baseY, float cz,
                          float radius, float height, int color, float alpha) {
        int segs = 16;
        float bevel = Math.min(height * 0.24f, radius * 0.14f);
        emitCylinderY(mesh, origin, rot, cx, baseY, baseY + height - bevel, cz, radius, radius, segs, color, alpha, false, 0.94f);
        emitCylinderY(mesh, origin, rot, cx, baseY + height - bevel, baseY + height, cz, radius, radius - bevel * 0.85f, segs, color, alpha, false, 1.0f);

        float topY = baseY + height;
        float rTop = radius - bevel * 0.85f;
        float rInner = 0.0f;
        Vector3f upN = rotateVec(rot, 0.0f, 1.0f, 0.0f);
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (i * Math.PI * 2.0 / segs);
            float a1 = (float) ((i + 1) * Math.PI * 2.0 / segs);
            float c0 = MathHelper.cos(a0);
            float s0 = MathHelper.sin(a0);
            float c1 = MathHelper.cos(a1);
            float s1 = MathHelper.sin(a1);

            Vector3f p0 = rotateVec(rot, cx + c0 * rInner, topY, cz + s0 * rInner).add(origin);
            Vector3f p1 = rotateVec(rot, cx + c0 * rTop, topY, cz + s0 * rTop).add(origin);
            Vector3f p2 = rotateVec(rot, cx + c1 * rTop, topY, cz + s1 * rTop).add(origin);
            Vector3f p3 = rotateVec(rot, cx + c1 * rInner, topY, cz + s1 * rInner).add(origin);

            addQuad(mesh, p0, p1, p2, p3,
                    2.5f, 2.5f,
                    2.5f + c0 * 0.49f, 2.5f + s0 * 0.49f,
                    2.5f + c1 * 0.49f, 2.5f + s1 * 0.49f,
                    2.5f, 2.5f,
                    upN, upN, upN, upN, color, alpha);
        }
    }

    private void emitTrapezoidTorso(BufferBuilder mesh, Vector3f origin, Quaternionf rot, float yBot, float yTop,
                                     float hwBot, float hwTop, float hdBot, float hdTop, int color, float alpha) {
        float bevel = 0.014f * ((hwBot / 0.214f));
        float[] pBot = new float[16];
        float[] pTop = new float[16];
        fillOctagon(pBot, hwBot, hdBot, bevel);
        fillOctagon(pTop, hwTop, hdTop, bevel * 0.85f);

        for (int i = 0; i < 8; i++) {
            int next = (i + 1) & 7;
            float x0b = pBot[i * 2], z0b = pBot[i * 2 + 1];
            float x1b = pBot[next * 2], z1b = pBot[next * 2 + 1];
            float x0t = pTop[i * 2], z0t = pTop[i * 2 + 1];
            float x1t = pTop[next * 2], z1t = pTop[next * 2 + 1];

            Vector3f v0 = rotateVec(rot, x0b, yBot, z0b).add(origin);
            Vector3f v1 = rotateVec(rot, x1b, yBot, z1b).add(origin);
            Vector3f v2 = rotateVec(rot, x1t, yTop, z1t).add(origin);
            Vector3f v3 = rotateVec(rot, x0t, yTop, z0t).add(origin);

            Vector3f n = computeQuadNormal(v0, v1, v2, v3,
                    rotateVec(rot, (x0b + x1b) * 0.5f, 0.0f, (z0b + z1b) * 0.5f));

            if (i == 0) {
                addQuad(mesh, v0, v1, v2, v3,
                        4.05f, 4.02f, 4.95f, 4.02f, 4.92f, 4.98f, 4.08f, 4.98f,
                        n, n, n, n, color, alpha);
            } else {
                addQuad(mesh, v0, v1, v2, v3,
                        -1.0f, 0.90f, -1.0f, 0.90f, -1.0f, 0.95f, -1.0f, 0.95f,
                        n, n, n, n, color, alpha);
            }
        }

        Vector3f topCenter = rotateVec(rot, 0.0f, yTop, 0.0f).add(origin);
        Vector3f botCenter = rotateVec(rot, 0.0f, yBot, 0.0f).add(origin);
        Vector3f upN = rotateVec(rot, 0.0f, 1.0f, 0.0f);
        Vector3f downN = rotateVec(rot, 0.0f, -1.0f, 0.0f);

        for (int i = 0; i < 8; i += 2) {
            int i1 = (i + 1) & 7;
            int i2 = (i + 2) & 7;
            Vector3f t0 = rotateVec(rot, pTop[i * 2], yTop, pTop[i * 2 + 1]).add(origin);
            Vector3f t1 = rotateVec(rot, pTop[i1 * 2], yTop, pTop[i1 * 2 + 1]).add(origin);
            Vector3f t2 = rotateVec(rot, pTop[i2 * 2], yTop, pTop[i2 * 2 + 1]).add(origin);
            addQuad(mesh, topCenter, t0, t1, t2, -1.0f, 0.90f, -1.0f, 0.94f, -1.0f, 0.94f, -1.0f, 0.94f, upN, upN, upN, upN, color, alpha);

            Vector3f b0 = rotateVec(rot, pBot[i * 2], yBot, pBot[i * 2 + 1]).add(origin);
            Vector3f b1 = rotateVec(rot, pBot[i1 * 2], yBot, pBot[i1 * 2 + 1]).add(origin);
            Vector3f b2 = rotateVec(rot, pBot[i2 * 2], yBot, pBot[i2 * 2 + 1]).add(origin);
            addQuad(mesh, botCenter, b2, b1, b0, -1.0f, 0.65f, -1.0f, 0.70f, -1.0f, 0.70f, -1.0f, 0.70f, downN, downN, downN, downN, color, alpha);
        }
    }

    private static void fillOctagon(float[] out, float hw, float hd, float b) {
        out[0] = -hw + b; out[1] = hd;
        out[2] = hw - b;  out[3] = hd;
        out[4] = hw;      out[5] = hd - b;
        out[6] = hw;      out[7] = -hd + b;
        out[8] = hw - b;  out[9] = -hd;
        out[10] = -hw + b; out[11] = -hd;
        out[12] = -hw;    out[13] = -hd + b;
        out[14] = -hw;    out[15] = hd - b;
    }

    private void emitChamferedBox(BufferBuilder mesh, Vector3f origin, Quaternionf rot,
                                  float cx, float cy, float cz, float hw, float hh, float hd, float b,
                                  int color, float alpha, float ao) {
        float x0 = cx - hw, x1 = cx + hw;
        float y0 = cy - hh, y1 = cy + hh;
        float z0 = cz - hd, z1 = cz + hd;
        float ix0 = x0 + b, ix1 = x1 - b;
        float iy0 = y0 + b, iy1 = y1 - b;
        float iz0 = z0 + b, iz1 = z1 - b;

        emitBoxFace(mesh, origin, rot, ix0, iy0, z1, ix1, iy0, z1, ix1, iy1, z1, ix0, iy1, z1, 0, 0, 1, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, ix1, iy0, z0, ix0, iy0, z0, ix0, iy1, z0, ix1, iy1, z0, 0, 0, -1, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, x1, iy0, iz1, x1, iy0, iz0, x1, iy1, iz0, x1, iy1, iz1, 1, 0, 0, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, x0, iy0, iz0, x0, iy0, iz1, x0, iy1, iz1, x0, iy1, iz0, -1, 0, 0, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, ix0, y1, iz1, ix1, y1, iz1, ix1, y1, iz0, ix0, y1, iz0, 0, 1, 0, color, alpha, Math.min(1.0f, ao + 0.05f));
        emitBoxFace(mesh, origin, rot, ix0, y0, iz0, ix1, y0, iz0, ix1, y0, iz1, ix0, y0, iz1, 0, -1, 0, color, alpha, ao * 0.80f);

        float sq = 0.70710677f;
        emitBoxFace(mesh, origin, rot, ix0, y1, iz1, ix0, iy1, z1, ix1, iy1, z1, ix1, y1, iz1, 0, sq, sq, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, ix1, y1, iz0, ix1, iy1, z0, ix0, iy1, z0, ix0, y1, iz0, 0, sq, -sq, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, ix1, y1, iz1, x1, iy1, iz1, x1, iy1, iz0, ix1, y1, iz0, sq, sq, 0, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, ix0, y1, iz0, x0, iy1, iz0, x0, iy1, iz1, ix0, y1, iz1, -sq, sq, 0, color, alpha, ao);

        emitBoxFace(mesh, origin, rot, ix0, iy0, z1, ix0, y0, iz1, ix1, y0, iz1, ix1, iy0, z1, 0, -sq, sq, color, alpha, ao * 0.85f);
        emitBoxFace(mesh, origin, rot, ix1, iy0, z0, ix1, y0, iz0, ix0, y0, iz0, ix0, iy0, z0, 0, -sq, -sq, color, alpha, ao * 0.85f);
        emitBoxFace(mesh, origin, rot, x1, iy0, iz1, ix1, y0, iz1, ix1, y0, iz0, x1, iy0, iz0, sq, -sq, 0, color, alpha, ao * 0.85f);
        emitBoxFace(mesh, origin, rot, x0, iy0, iz0, ix0, y0, iz0, ix0, y0, iz1, x0, iy0, iz1, -sq, -sq, 0, color, alpha, ao * 0.85f);

        emitBoxFace(mesh, origin, rot, ix1, iy0, z1, x1, iy0, iz1, x1, iy1, iz1, ix1, iy1, z1, sq, 0, sq, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, x0, iy0, iz1, ix0, iy0, z1, ix0, iy1, z1, x0, iy1, iz1, -sq, 0, sq, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, x1, iy0, iz0, ix1, iy0, z0, ix1, iy1, z0, x1, iy1, iz0, sq, 0, -sq, color, alpha, ao);
        emitBoxFace(mesh, origin, rot, ix0, iy0, z0, x0, iy0, iz0, x0, iy1, iz0, ix0, iy1, z0, -sq, 0, -sq, color, alpha, ao);
    }

    private void emitBoxFace(BufferBuilder mesh, Vector3f origin, Quaternionf rot,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float nx, float ny, float nz, int color, float alpha, float ao) {
        Vector3f p0 = rotateVec(rot, x0, y0, z0).add(origin);
        Vector3f p1 = rotateVec(rot, x1, y1, z1).add(origin);
        Vector3f p2 = rotateVec(rot, x2, y2, z2).add(origin);
        Vector3f p3 = rotateVec(rot, x3, y3, z3).add(origin);
        Vector3f n = rotateVec(rot, nx, ny, nz).normalize();
        addQuad(mesh, p0, p1, p2, p3, -1.0f, ao, -1.0f, ao, -1.0f, ao, -1.0f, ao, n, n, n, n, color, alpha);
    }

    private void emitCylinderX(BufferBuilder mesh, Vector3f origin, Quaternionf rot,
                               float x0, float x1, float cy, float cz, float radius, int segs,
                               int color, float alpha) {
        Vector3f leftN = rotateVec(rot, -1.0f, 0.0f, 0.0f);
        Vector3f rightN = rotateVec(rot, 1.0f, 0.0f, 0.0f);
        Vector3f leftCenter = rotateVec(rot, x0, cy, cz).add(origin);
        Vector3f rightCenter = rotateVec(rot, x1, cy, cz).add(origin);

        for (int i = 0; i < segs; i++) {
            float a0 = (float) (i * Math.PI * 2.0 / segs);
            float a1 = (float) ((i + 1) * Math.PI * 2.0 / segs);
            float y0 = MathHelper.cos(a0) * radius;
            float z0 = MathHelper.sin(a0) * radius;
            float y1 = MathHelper.cos(a1) * radius;
            float z1 = MathHelper.sin(a1) * radius;

            Vector3f n0 = rotateVec(rot, 0.0f, MathHelper.cos(a0), MathHelper.sin(a0));
            Vector3f n1 = rotateVec(rot, 0.0f, MathHelper.cos(a1), MathHelper.sin(a1));

            Vector3f p00 = rotateVec(rot, x0, cy + y0, cz + z0).add(origin);
            Vector3f p01 = rotateVec(rot, x0, cy + y1, cz + z1).add(origin);
            Vector3f p11 = rotateVec(rot, x1, cy + y1, cz + z1).add(origin);
            Vector3f p10 = rotateVec(rot, x1, cy + y0, cz + z0).add(origin);

            addQuad(mesh, p00, p10, p11, p01, -1.0f, 0.92f, -1.0f, 0.92f, -1.0f, 0.92f, -1.0f, 0.92f, n0, n0, n1, n1, color, alpha);

            if ((i & 1) == 0) {
                float a2 = (float) ((i + 2) * Math.PI * 2.0 / segs);
                Vector3f l2 = rotateVec(rot, x0, cy + MathHelper.cos(a2) * radius, cz + MathHelper.sin(a2) * radius).add(origin);
                addQuad(mesh, leftCenter, p01, p00, l2, -1.0f, 0.88f, -1.0f, 0.88f, -1.0f, 0.88f, -1.0f, 0.88f, leftN, leftN, leftN, leftN, color, alpha);

                Vector3f r2 = rotateVec(rot, x1, cy + MathHelper.cos(a2) * radius, cz + MathHelper.sin(a2) * radius).add(origin);
                addQuad(mesh, rightCenter, p10, p11, r2, -1.0f, 0.88f, -1.0f, 0.88f, -1.0f, 0.88f, -1.0f, 0.88f, rightN, rightN, rightN, rightN, color, alpha);
            }
        }
    }

    private void emitCylinderY(BufferBuilder mesh, Vector3f origin, Quaternionf rot,
                               float cx, float y0, float y1, float cz, float r0, float r1, int segs,
                               int color, float alpha, boolean headFaceUV, float ao) {
        float slopeY = (r0 - r1) / Math.max(0.001f, y1 - y0);
        for (int i = 0; i < segs; i++) {
            float frac0 = (float) i / segs;
            float frac1 = (float) (i + 1) / segs;
            float a0 = (frac0 - 0.5f) * MathHelper.TAU;
            float a1 = (frac1 - 0.5f) * MathHelper.TAU;

            float sx0 = MathHelper.sin(a0);
            float sz0 = MathHelper.cos(a0);
            float sx1 = MathHelper.sin(a1);
            float sz1 = MathHelper.cos(a1);

            Vector3f n0 = rotateVec(rot, sx0, slopeY, sz0).normalize();
            Vector3f n1 = rotateVec(rot, sx1, slopeY, sz1).normalize();

            Vector3f p00 = rotateVec(rot, cx + sx0 * r0, y0, cz + sz0 * r0).add(origin);
            Vector3f p01 = rotateVec(rot, cx + sx1 * r0, y0, cz + sz1 * r0).add(origin);
            Vector3f p11 = rotateVec(rot, cx + sx1 * r1, y1, cz + sz1 * r1).add(origin);
            Vector3f p10 = rotateVec(rot, cx + sx0 * r1, y1, cz + sz0 * r1).add(origin);

            if (headFaceUV) {
                addQuad(mesh, p00, p01, p11, p10,
                        frac0, 0.0f, frac1, 0.0f, frac1, 1.0f, frac0, 1.0f,
                        n0, n1, n1, n0, color, alpha);
            } else {
                addQuad(mesh, p00, p01, p11, p10,
                        -1.0f, ao, -1.0f, ao, -1.0f, ao, -1.0f, ao,
                        n0, n1, n1, n0, color, alpha);
            }
        }
    }

    private void emitDiscY(BufferBuilder mesh, Vector3f origin, Quaternionf rot,
                           float y, float rIn, float rOut, int segs, int color, float alpha, boolean flipDown) {
        Vector3f n = rotateVec(rot, 0.0f, flipDown ? -1.0f : 1.0f, 0.0f);
        for (int i = 0; i < segs; i++) {
            float a0 = (float) (i * Math.PI * 2.0 / segs);
            float a1 = (float) ((i + 1) * Math.PI * 2.0 / segs);
            float c0 = MathHelper.cos(a0), s0 = MathHelper.sin(a0);
            float c1 = MathHelper.cos(a1), s1 = MathHelper.sin(a1);

            Vector3f p0 = rotateVec(rot, c0 * rIn, y, s0 * rIn).add(origin);
            Vector3f p1 = rotateVec(rot, c0 * rOut, y, s0 * rOut).add(origin);
            Vector3f p2 = rotateVec(rot, c1 * rOut, y, s1 * rOut).add(origin);
            Vector3f p3 = rotateVec(rot, c1 * rIn, y, s1 * rIn).add(origin);
            addQuad(mesh, p0, p1, p2, p3, -1.0f, 0.92f, -1.0f, 0.95f, -1.0f, 0.95f, -1.0f, 0.92f, n, n, n, n, color, alpha);
        }
    }

    private void emitTaperedTube(BufferBuilder mesh, Vector3f base, Quaternionf rot,
                                 Vector3f a, Vector3f b, float ra, float rb, int segs,
                                 int color, float alpha, boolean capStart, boolean capEnd) {
        Vector3f axis = new Vector3f(b).sub(a);
        float len = axis.length();
        if (len < 1.0e-4f) return;
        axis.div(len);

        Vector3f ref = Math.abs(axis.y) < 0.92f ? new Vector3f(0.0f, 1.0f, 0.0f) : new Vector3f(1.0f, 0.0f, 0.0f);
        Vector3f uAxis = new Vector3f(axis).cross(ref).normalize();
        Vector3f vAxis = new Vector3f(axis).cross(uAxis).normalize();

        Vector3f wa = new Vector3f(a).rotate(rot).add(base);
        Vector3f wb = new Vector3f(b).rotate(rot).add(base);
        Vector3f wAxis = new Vector3f(axis).rotate(rot).normalize();
        Vector3f wU = new Vector3f(uAxis).rotate(rot).normalize();
        Vector3f wV = new Vector3f(vAxis).rotate(rot).normalize();

        for (int i = 0; i < segs; i++) {
            float t0 = (float) (i * Math.PI * 2.0 / segs);
            float t1 = (float) ((i + 1) * Math.PI * 2.0 / segs);
            float c0 = MathHelper.cos(t0), s0 = MathHelper.sin(t0);
            float c1 = MathHelper.cos(t1), s1 = MathHelper.sin(t1);

            Vector3f dir0 = new Vector3f(wU).mul(c0).add(new Vector3f(wV).mul(s0)).normalize();
            Vector3f dir1 = new Vector3f(wU).mul(c1).add(new Vector3f(wV).mul(s1)).normalize();

            Vector3f p00 = new Vector3f(dir0).mul(ra).add(wa);
            Vector3f p01 = new Vector3f(dir1).mul(ra).add(wa);
            Vector3f p11 = new Vector3f(dir1).mul(rb).add(wb);
            Vector3f p10 = new Vector3f(dir0).mul(rb).add(wb);

            addQuad(mesh, p00, p01, p11, p10, -1.0f, 0.94f, -1.0f, 0.94f, -1.0f, 0.94f, -1.0f, 0.94f, dir0, dir1, dir1, dir0, color, alpha);

            if ((i & 1) == 0) {
                float t2 = (float) ((i + 2) * Math.PI * 2.0 / segs);
                Vector3f dir2 = new Vector3f(wU).mul(MathHelper.cos(t2)).add(new Vector3f(wV).mul(MathHelper.sin(t2))).normalize();
                if (capStart) {
                    Vector3f nStart = new Vector3f(wAxis).negate();
                    Vector3f p02 = new Vector3f(dir2).mul(ra).add(wa);
                    addQuad(mesh, wa, p02, p01, p00, -1.0f, 0.88f, -1.0f, 0.92f, -1.0f, 0.92f, -1.0f, 0.92f, nStart, nStart, nStart, nStart, color, alpha);
                }
                if (capEnd) {
                    Vector3f p12 = new Vector3f(dir2).mul(rb).add(wb);
                    addQuad(mesh, wb, p10, p11, p12, -1.0f, 0.88f, -1.0f, 0.92f, -1.0f, 0.92f, -1.0f, 0.92f, wAxis, wAxis, wAxis, wAxis, color, alpha);
                }
            }
        }
    }

    private void emitCClawHand(BufferBuilder mesh, Vector3f center, Quaternionf rot,
                               float rOut, float rIn, float width, int segs, int color, float alpha) {
        float hw = width * 0.5f;
        float startAngle = (float) Math.toRadians(36.0f);
        float endAngle = (float) Math.toRadians(324.0f);
        Vector3f rightN = rotateVec(rot, 1.0f, 0.0f, 0.0f);
        Vector3f leftN = rotateVec(rot, -1.0f, 0.0f, 0.0f);

        for (int i = 0; i < segs; i++) {
            float a0 = MathHelper.lerp((float) i / segs, startAngle, endAngle);
            float a1 = MathHelper.lerp((float) (i + 1) / segs, startAngle, endAngle);

            float y0 = -MathHelper.cos(a0);
            float z0 = MathHelper.sin(a0);
            float y1 = -MathHelper.cos(a1);
            float z1 = MathHelper.sin(a1);

            Vector3f nOut0 = rotateVec(rot, 0.0f, y0, z0);
            Vector3f nOut1 = rotateVec(rot, 0.0f, y1, z1);
            Vector3f nIn0 = new Vector3f(nOut0).negate();
            Vector3f nIn1 = new Vector3f(nOut1).negate();

            Vector3f ol0 = rotateVec(rot, -hw, y0 * rOut, z0 * rOut).add(center);
            Vector3f or0 = rotateVec(rot, hw, y0 * rOut, z0 * rOut).add(center);
            Vector3f or1 = rotateVec(rot, hw, y1 * rOut, z1 * rOut).add(center);
            Vector3f ol1 = rotateVec(rot, -hw, y1 * rOut, z1 * rOut).add(center);

            Vector3f il0 = rotateVec(rot, -hw, y0 * rIn, z0 * rIn).add(center);
            Vector3f ir0 = rotateVec(rot, hw, y0 * rIn, z0 * rIn).add(center);
            Vector3f ir1 = rotateVec(rot, hw, y1 * rIn, z1 * rIn).add(center);
            Vector3f il1 = rotateVec(rot, -hw, y1 * rIn, z1 * rIn).add(center);

            addQuad(mesh, ol0, or0, or1, ol1, -1.0f, 0.96f, -1.0f, 0.96f, -1.0f, 0.96f, -1.0f, 0.96f, nOut0, nOut0, nOut1, nOut1, color, alpha);
            addQuad(mesh, il0, il1, ir1, ir0, -1.0f, 0.72f, -1.0f, 0.72f, -1.0f, 0.72f, -1.0f, 0.72f, nIn0, nIn1, nIn1, nIn0, color, alpha);
            addQuad(mesh, ir0, ir1, or1, or0, -1.0f, 0.94f, -1.0f, 0.94f, -1.0f, 0.94f, -1.0f, 0.94f, rightN, rightN, rightN, rightN, color, alpha);
            addQuad(mesh, il0, ol0, ol1, il1, -1.0f, 0.94f, -1.0f, 0.94f, -1.0f, 0.94f, -1.0f, 0.94f, leftN, leftN, leftN, leftN, color, alpha);

            if (i == 0) {
                Vector3f capN = rotateVec(rot, 0.0f, MathHelper.sin(a0), MathHelper.cos(a0)).normalize();
                addQuad(mesh, il0, ir0, or0, ol0, -1.0f, 0.90f, -1.0f, 0.90f, -1.0f, 0.90f, -1.0f, 0.90f, capN, capN, capN, capN, color, alpha);
            }
            if (i == segs - 1) {
                Vector3f capN = rotateVec(rot, 0.0f, -MathHelper.sin(a1), -MathHelper.cos(a1)).normalize();
                addQuad(mesh, il1, ol1, or1, ir1, -1.0f, 0.90f, -1.0f, 0.90f, -1.0f, 0.90f, -1.0f, 0.90f, capN, capN, capN, capN, color, alpha);
            }
        }
    }

    private void shatterFigure(MinecraftClient client, LegoEffect effect, boolean playSound) {
        float figureScale = figureScaleFor(effect.height);
        float yawRad = (float) Math.toRadians(-effect.yaw);
        Quaternionf rootRot = new Quaternionf().rotationY(yawRad);

        spawnPartPiece(effect, PieceKind.HEAD, effect.position.add(0.0, 1.24 * figureScale, 0.0),
                figureScale, 0.0f, effect.palette.skinColor, effect.palette.helmetColor, 1.35f, 3.1f);
        spawnPartPiece(effect, PieceKind.TORSO, effect.position.add(0.0, 0.90 * figureScale, 0.0),
                figureScale, 0.0f, effect.palette.torsoColor, effect.palette.skinColor, 1.45f, 2.3f);
        spawnPartPiece(effect, PieceKind.LEG, effect.position.add(rotateVecD(rootRot, -0.11 * figureScale, 0.34 * figureScale, 0.0)),
                figureScale, 0.0f, effect.palette.legColor, effect.palette.legColor, 1.55f, 1.9f);
        spawnPartPiece(effect, PieceKind.LEG, effect.position.add(rotateVecD(rootRot, 0.11 * figureScale, 0.34 * figureScale, 0.0)),
                figureScale, 0.0f, effect.palette.legColor, effect.palette.legColor, 1.55f, 1.9f);
        spawnPartPiece(effect, PieceKind.ARM, effect.position.add(rotateVecD(rootRot, -0.18 * figureScale, 1.05 * figureScale, 0.0)),
                figureScale, -1.0f, effect.palette.sleeveColor, effect.palette.handColor, 1.85f, 2.5f);
        spawnPartPiece(effect, PieceKind.ARM, effect.position.add(rotateVecD(rootRot, 0.18 * figureScale, 1.05 * figureScale, 0.0)),
                figureScale, 1.0f, effect.palette.sleeveColor, effect.palette.handColor, 1.85f, 2.5f);

        for (int i = 0; i < 16; i++) {
            if (debris.size() >= MAX_DEBRIS) {
                debris.removeFirst();
            }
            PieceKind kind = (i % 3 == 0) ? PieceKind.BRICK_1X2 : PieceKind.STUD;
            int col = switch (i % 5) {
                case 0 -> effect.palette.torsoColor;
                case 1 -> effect.palette.legColor;
                case 2 -> effect.palette.plateColor;
                case 3 -> effect.palette.skinColor;
                default -> LEGO_BRICK_PALETTE[random.nextInt(LEGO_BRICK_PALETTE.length)];
            };
            Vec3d spawnPos = effect.position.add(
                    (random.nextDouble() - 0.5) * 0.45,
                    (0.18 + random.nextDouble() * 0.95) * figureScale,
                    (random.nextDouble() - 0.5) * 0.45
            );
            spawnPartPiece(effect, kind, spawnPos, figureScale * (0.85f + random.nextFloat() * 0.30f),
                    0.0f, col, col, 2.4f, 3.6f);
        }

        if (playSound && client.world != null) {
            client.world.playSoundClient(effect.position.x, effect.position.y + 0.6, effect.position.z,
                    SoundEvents.BLOCK_BAMBOO_WOOD_BREAK, SoundCategory.PLAYERS, 0.72f, 1.42f, false);
            client.world.playSoundClient(effect.position.x, effect.position.y + 0.6, effect.position.z,
                    SoundEvents.BLOCK_DEEPSLATE_TILES_PLACE, SoundCategory.PLAYERS, 0.48f, 1.75f, false);
        }
    }

    private void spawnPartPiece(LegoEffect effect, PieceKind kind, Vec3d pos, float scale, float side,
                                int color, int secondaryColor, float hSpeed, float vSpeed) {
        if (debris.size() >= MAX_DEBRIS) {
            debris.removeFirst();
        }
        double angle = random.nextDouble() * MathHelper.TAU;
        double spd = (0.45 + random.nextDouble() * 0.75) * hSpeed;
        float vx = (float) (Math.cos(angle) * spd);
        float vz = (float) (Math.sin(angle) * spd);
        float vy = vSpeed * (0.65f + random.nextFloat() * 0.55f);

        debris.add(new BrickPiece(
                effect.world, kind, pos.x, pos.y, pos.z,
                vx, vy, vz,
                random.nextFloat() * 6.28f, -effect.yaw * (float) Math.PI / 180.0f, random.nextFloat() * 6.28f,
                (random.nextFloat() - 0.5f) * 9.5f,
                (random.nextFloat() - 0.5f) * 9.5f,
                (random.nextFloat() - 0.5f) * 9.5f,
                scale, side, color, secondaryColor
        ));
    }

    private void updateDebris(MinecraftClient client, float dt, boolean playSound) {
        Iterator<BrickPiece> it = debris.iterator();
        while (it.hasNext()) {
            BrickPiece p = it.next();
            if (p.world != client.world) {
                it.remove();
                continue;
            }
            p.age += dt;
            if (p.age >= TOTAL_SEC - BREAK_AT_SEC) {
                it.remove();
                continue;
            }
            p.vy -= 14.5f * dt;
            double nextX = p.x + p.vx * dt;
            double nextY = p.y + p.vy * dt;
            double nextZ = p.z + p.vz * dt;

            double floorOffset = p.kind == PieceKind.LEG ? 0.24 * p.scale
                    : p.kind == PieceKind.TORSO ? 0.22 * p.scale
                    : p.kind == PieceKind.HEAD ? 0.14 * p.scale
                    : 0.06 * p.scale;

            var hit = client.world.raycast(new RaycastContext(
                    new Vec3d(p.x, p.y + 0.15, p.z),
                    new Vec3d(nextX, nextY - floorOffset, nextZ),
                    RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, client.player));
            if (hit.getType() == HitResult.Type.BLOCK && p.vy < 0.0f) {
                nextY = hit.getPos().y + floorOffset;
                if (Math.abs(p.vy) > 1.4f && playSound && !p.bouncedSound) {
                    p.bouncedSound = true;
                    client.world.playSoundClient(nextX, nextY, nextZ,
                            SoundEvents.BLOCK_BAMBOO_WOOD_STEP, SoundCategory.PLAYERS, 0.28f, 1.75f + random.nextFloat() * 0.25f, false);
                }
                p.vy = -p.vy * 0.36f;
                p.vx *= 0.68f;
                p.vz *= 0.68f;
                p.vPitch *= 0.55f;
                p.vYaw *= 0.55f;
                p.vRoll *= 0.55f;
                if (Math.abs(p.vy) < 0.45f) {
                    p.vy = 0.0f;
                    p.vx *= 0.80f;
                    p.vz *= 0.80f;
                }
            } else {
                p.vx *= 1.0f - 0.35f * dt;
                p.vz *= 1.0f - 0.35f * dt;
            }

            p.x = nextX;
            p.y = nextY;
            p.z = nextZ;
            p.pitch += p.vPitch * dt;
            p.yaw += p.vYaw * dt;
            p.roll += p.vRoll * dt;
        }
    }

    private LegoPalette extractPalette(MinecraftClient client, Entity entity, EntityRenderState model, Vec3d origin) {
        int skin = 0xFFF7CE28;
        int hand = 0xFFF7CE28;
        int helmet = 0;

        int seed = Math.abs((int) (Double.doubleToLongBits(origin.x) * 31 + Double.doubleToLongBits(origin.z) * 17));
        if (entity != null) {
            seed = entity.getUuid().hashCode();
        }
        int torso = LEGO_TORSO_PALETTE[Math.floorMod(seed, LEGO_TORSO_PALETTE.length)];
        int legs = LEGO_LEG_PALETTE[Math.floorMod(seed >>> 4, LEGO_LEG_PALETTE.length)];
        int sleeve = torso;

        if (entity instanceof ZombieEntity) {
            skin = 0xFF288E36;
            hand = 0xFF288E36;
            torso = 0xFF009CE0;
            sleeve = 0xFF009CE0;
            legs = 0xFF4D299B;
        } else if (entity instanceof SkeletonEntity) {
            skin = 0xFFEDE8D8;
            hand = 0xFFEDE8D8;
            torso = 0xFFDAD5C8;
            sleeve = 0xFFDAD5C8;
            legs = 0xFFC7C2B6;
        } else if (entity instanceof CreeperEntity) {
            skin = 0xFF2FA842;
            hand = 0xFF2FA842;
            torso = 0xFF268E36;
            sleeve = 0xFF268E36;
            legs = 0xFF1F742B;
        } else if (entity instanceof EndermanEntity) {
            skin = 0xFF1A1A20;
            hand = 0xFF1A1A20;
            torso = 0xFF14141A;
            sleeve = 0xFF14141A;
            legs = 0xFF101016;
        } else if (model instanceof PlayerEntityRenderState playerState && playerState.skinTextures != null && playerState.skinTextures.body() != null) {
            NativeImage skinImg = tryLoadImage(client, playerState.skinTextures.body().texturePath());
            if (skinImg != null) {
                try {
                    int sampledTorso = sampleAverageColor(skinImg, 20, 20, 27, 31);
                    int sampledSleeve = sampleAverageColor(skinImg, 44, 20, 47, 31);
                    int sampledLegs = sampleAverageColor(skinImg, 4, 20, 7, 31);
                    int sampledHair = sampleAverageColor(skinImg, 8, 0, 15, 7);
                    if (sampledTorso != 0) torso = toLegoPlasticColor(sampledTorso);
                    if (sampledSleeve != 0) sleeve = toLegoPlasticColor(sampledSleeve);
                    if (sampledLegs != 0) legs = toLegoPlasticColor(sampledLegs);
                    if (sampledHair != 0) helmet = toLegoPlasticColor(sampledHair);
                } finally {
                    skinImg.close();
                }
            }
        }

        if (model instanceof BipedEntityRenderState biped) {
            int chestArmor = resolveArmorColor(biped.equippedChestStack);
            int legArmor = resolveArmorColor(biped.equippedLegsStack);
            int headArmor = resolveArmorColor(biped.equippedHeadStack);
            if (chestArmor != 0) {
                torso = chestArmor;
                sleeve = chestArmor;
            }
            if (legArmor != 0) {
                legs = legArmor;
            }
            if (headArmor != 0) {
                helmet = headArmor;
            }
        }

        int belt = darkenPlastic(legs, 0.58f);
        int plate = 0xFF424752;
        int studAccent = 0xFF565D6B;
        return new LegoPalette(skin, hand, torso, sleeve, legs, belt, helmet, plate, studAccent);
    }

    private static NativeImage tryLoadImage(MinecraftClient client, Identifier textureId) {
        if (textureId == null) return null;
        try {
            AbstractTexture tex = client.getTextureManager().getTexture(textureId);
            if (tex instanceof NativeImageBackedTexture backed && backed.getImage() != null) {
                NativeImage src = backed.getImage();
                NativeImage copy = new NativeImage(src.getWidth(), src.getHeight(), false);
                copy.copyFrom(src);
                return copy;
            }
        } catch (Throwable ignored) {}

        try {
            var res = client.getResourceManager().getResource(textureId);
            if (res.isPresent()) {
                try (InputStream is = res.get().getInputStream()) {
                    return NativeImage.read(is);
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static int sampleAverageColor(NativeImage img, int x0, int y0, int x1, int y1) {
        int w = img.getWidth();
        int h = img.getHeight();
        if (w < 64 || h < 32) return 0;
        long rSum = 0, gSum = 0, bSum = 0, count = 0;
        for (int y = y0; y <= Math.min(y1, h - 1); y++) {
            for (int x = x0; x <= Math.min(x1, w - 1); x++) {
                int argb = img.getColorArgb(x, y);
                int a = (argb >>> 24) & 0xFF;
                if (a < 128) continue;
                rSum += (argb >>> 16) & 0xFF;
                gSum += (argb >>> 8) & 0xFF;
                bSum += argb & 0xFF;
                count++;
            }
        }
        if (count == 0) return 0;
        int r = (int) (rSum / count);
        int g = (int) (gSum / count);
        int b = (int) (bSum / count);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int resolveArmorColor(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        int dyed = DyedColorComponent.getColor(stack, -1);
        if (dyed != -1) {
            return toLegoPlasticColor(0xFF000000 | dyed);
        }
        String path = Registries.ITEM.getId(stack.getItem()).getPath();
        if (path.contains("diamond")) return 0xFF1AA7E8;
        if (path.contains("netherite")) return 0xFF2B2933;
        if (path.contains("golden")) return 0xFFF4B624;
        if (path.contains("iron")) return 0xFFCDD3DA;
        if (path.contains("chainmail")) return 0xFF8C949E;
        if (path.contains("copper")) return 0xFFD96D36;
        if (path.contains("turtle")) return 0xFF2FA346;
        if (path.contains("leather")) return 0xFF8C532A;
        return 0;
    }

    private static int toLegoPlasticColor(int argb) {
        float r = ((argb >>> 16) & 0xFF) / 255.0f;
        float g = ((argb >>> 8) & 0xFF) / 255.0f;
        float b = (argb & 0xFF) / 255.0f;
        float luma = r * 0.299f + g * 0.587f + b * 0.114f;
        r = MathHelper.clamp(luma + (r - luma) * 1.28f, 0.06f, 0.96f);
        g = MathHelper.clamp(luma + (g - luma) * 1.28f, 0.06f, 0.96f);
        b = MathHelper.clamp(luma + (b - luma) * 1.28f, 0.06f, 0.96f);
        return 0xFF000000 | ((int) (r * 255.0f) << 16) | ((int) (g * 255.0f) << 8) | (int) (b * 255.0f);
    }

    private static int darkenPlastic(int argb, float factor) {
        int r = Math.max(12, (int) (((argb >>> 16) & 0xFF) * factor));
        int g = Math.max(12, (int) (((argb >>> 8) & 0xFF) * factor));
        int b = Math.max(12, (int) ((argb & 0xFF) * factor));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static float figureScaleFor(float entityHeight) {
        return entityHeight * 0.50f;
    }

    private static float partAppear(float front, float startH, float endH) {
        return smooth(MathHelper.clamp((front - startH) / Math.max(0.05f, endH - startH), 0.0f, 1.0f));
    }

    private static float popScale(float t) {
        if (t <= 0.0f) return 0.0f;
        if (t >= 1.0f) return 1.0f;
        float inv = 1.0f - t;
        return 0.66f + 0.34f * (1.0f - inv * inv * inv) + (float) Math.sin(t * Math.PI) * 0.045f;
    }

    private static float smooth(float t) {
        t = MathHelper.clamp(t, 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private Vec3d snapToFloor(MinecraftClient client, ClientWorld world, Vec3d position) {
        Vec3d start = position.add(0.0, 0.32, 0.0);
        var hit = world.raycast(new RaycastContext(start, position.add(0.0, -0.75, 0.0),
                RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, client.player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            return new Vec3d(position.x, hit.getPos().y, position.z);
        }
        return position;
    }

    private static Vector3f rotateVec(Quaternionf rot, float x, float y, float z) {
        return new Vector3f(x, y, z).rotate(rot);
    }

    private static Vec3d rotateVecD(Quaternionf rot, double x, double y, double z) {
        Vector3f v = new Vector3f((float) x, (float) y, (float) z).rotate(rot);
        return new Vec3d(v.x, v.y, v.z);
    }

    private static Vector3f computeQuadNormal(Vector3f v0, Vector3f v1, Vector3f v2, Vector3f v3, Vector3f fallbackOutward) {
        Vector3f a = new Vector3f(v2).sub(v0);
        Vector3f b = new Vector3f(v3).sub(v1);
        Vector3f n = a.cross(b);
        if (n.lengthSquared() < 1.0e-8f) {
            return fallbackOutward.lengthSquared() > 1.0e-6f ? new Vector3f(fallbackOutward).normalize() : new Vector3f(0.0f, 1.0f, 0.0f);
        }
        n.normalize();
        if (fallbackOutward.lengthSquared() > 1.0e-6f && n.dot(fallbackOutward) < 0.0f) {
            n.negate();
        }
        return n;
    }

    private static void addQuad(BufferBuilder mesh,
                                Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3,
                                float u0, float v0, float u1, float v1,
                                float u2, float v2, float u3, float v3,
                                Vector3f n0, Vector3f n1, Vector3f n2, Vector3f n3,
                                int argb, float alpha) {
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int a = MathHelper.clamp((int) (((argb >>> 24) & 0xFF) * alpha), 0, 255);
        if (a <= 1) return;

        Vector3f e1 = new Vector3f(p1).sub(p0);
        Vector3f e2 = new Vector3f(p2).sub(p0);
        Vector3f cross = e1.cross(e2);
        Vector3f avgN = new Vector3f(n0).add(n1).add(n2).add(n3);
        if (cross.dot(avgN) < 0.0f) {
            emitVertex(mesh, p0, u0, v0, r, g, b, a, n0);
            emitVertex(mesh, p3, u3, v3, r, g, b, a, n3);
            emitVertex(mesh, p2, u2, v2, r, g, b, a, n2);
            emitVertex(mesh, p1, u1, v1, r, g, b, a, n1);
        } else {
            emitVertex(mesh, p0, u0, v0, r, g, b, a, n0);
            emitVertex(mesh, p1, u1, v1, r, g, b, a, n1);
            emitVertex(mesh, p2, u2, v2, r, g, b, a, n2);
            emitVertex(mesh, p3, u3, v3, r, g, b, a, n3);
        }
    }

    private static void emitVertex(BufferBuilder mesh, Vector3f p, float u, float v,
                                   int r, int g, int b, int a, Vector3f n) {
        mesh.vertex(p.x, p.y, p.z).texture(u, v).color(r, g, b, a).normal(n.x, n.y, n.z);
    }

    public void clear() {
        effects.clear();
        debris.clear();
        if (allocator != null) {
            allocator.close();
            allocator = null;
        }
        lastFrameNanos = 0L;
    }

    private enum PieceKind {
        HEAD, TORSO, LEG, ARM, STUD, BRICK_1X2
    }

    private record LegoPalette(int skinColor, int handColor, int torsoColor, int sleeveColor,
                               int legColor, int beltColor, int helmetColor, int plateColor, int studAccentColor) {}

    private static final class LegoEffect {
        final ClientWorld world;
        final Vec3d position;
        final float height;
        final float yaw;
        final EntityRenderState model;
        final LegoPalette palette;
        final long startedNanos;
        boolean torsoClicked;
        boolean headClicked;
        boolean shattered;

        LegoEffect(ClientWorld world, Vec3d position, float height, float yaw,
                   EntityRenderState model, LegoPalette palette, long startedNanos) {
            this.world = world;
            this.position = position;
            this.height = height;
            this.yaw = yaw;
            this.model = model;
            this.palette = palette;
            this.startedNanos = startedNanos;
        }
    }

    private static final class BrickPiece {
        final ClientWorld world;
        final PieceKind kind;
        double x, y, z;
        float vx, vy, vz;
        float pitch, yaw, roll;
        float vPitch, vYaw, vRoll;
        final float scale;
        final float side;
        final int color;
        final int secondaryColor;
        float age;
        boolean bouncedSound;

        BrickPiece(ClientWorld world, PieceKind kind, double x, double y, double z,
                   float vx, float vy, float vz, float pitch, float yaw, float roll,
                   float vPitch, float vYaw, float vRoll, float scale, float side,
                   int color, int secondaryColor) {
            this.world = world;
            this.kind = kind;
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.pitch = pitch;
            this.yaw = yaw;
            this.roll = roll;
            this.vPitch = vPitch;
            this.vYaw = vYaw;
            this.vRoll = vRoll;
            this.scale = scale;
            this.side = side;
            this.color = color;
            this.secondaryColor = secondaryColor;
        }
    }
}
