package egg.client.render;

import egg.client.module.ModuleManager;
import egg.client.module.misc.Fun;
import egg.client.module.render.KillEffect;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.BipedEntityRenderState;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.EntityPose;
import net.minecraft.util.Arm;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

public final class WalkAnimationHelper {
    private static final float LEG_JOINT_Y = 6.0f;
    private static final float ARM_JOINT_Y = 4.0f;

    private WalkAnimationHelper() {
    }

    public static void clearBends(BipedEntityModel<?> model) {
        setBend(model.head, 0.0f, 0.0f, 0.0f);
        setBend(model.hat, 0.0f, 0.0f, 0.0f);
        setBend(model.body, 0.0f, 0.0f, 0.0f);
        setBend(model.rightArm, 0.0f, ARM_JOINT_Y, 0.0f);
        setBend(model.leftArm, 0.0f, ARM_JOINT_Y, 0.0f);
        setBend(model.rightLeg, 0.0f, LEG_JOINT_Y, 0.0f);
        setBend(model.leftLeg, 0.0f, LEG_JOINT_Y, 0.0f);
    }

    public static void applyBiped(BipedEntityRenderState state, BipedEntityModel<?> model) {
        if (!(state instanceof PlayerEntityRenderState)) return;
        Fun fun = ModuleManager.getInstance().getModule(Fun.class);
        if (fun == null || !fun.isEnabled() || !fun.isRealisticWalk()) return;
        if (KillEffect.isRenderingShahed(state) || KillEffect.isRenderingKillModel(state) || KillEffect.isRenderingAscension(state)) return;
        if (state instanceof BedrockRunState running && running.egg$isBedrockRunning()) return;
        if (state.isInSneakingPose || state.isSwimming || state.isGliding || state.hasVehicle
                || state.usingRiptide || state.sleepingDirection != null || state.pose != EntityPose.STANDING) {
            return;
        }

        float rawAmp = MathHelper.clamp(state.limbSwingAmplitude, 0.0f, 1.4f);
        float move = MathHelper.clamp(rawAmp * 1.15f, 0.0f, 1.0f);
        float phase = state.limbSwingAnimationProgress * 0.6662f;

        float cosR = MathHelper.cos(phase);
        float sinR = MathHelper.sin(phase);
        float cosL = -cosR;
        float sinL = -sinR;

        float lean = 0.21f * move;
        float bob = Math.abs(sinR) * 0.85f * move + (MathHelper.sin(state.age * 0.08f) * 0.12f) * (1.0f - move * 0.7f);
        float torsoTwist = -cosR * 0.14f * move;

        model.body.pitch = lean;
        model.body.yaw = torsoTwist;
        model.body.roll = -sinR * 0.035f * move;
        model.body.originY = bob;

        model.head.originY = bob;
        model.head.pitch += 0.04f * move;
        model.hat.originY = model.head.originY;
        model.hat.pitch = model.head.pitch;

        float hipZ = MathHelper.sin(lean) * 11.3f;
        float hipY = 12.0f * MathHelper.cos(lean) + bob;

        float liftR = Math.max(0.0f, -sinR);
        float stanceR = Math.max(0.0f, sinR);
        float thighPitchR = (cosR * 1.08f - liftR * 0.48f) * move;
        float kneeR = (0.12f + 0.98f * liftR + 0.20f * stanceR) * move + 0.06f * (1.0f - move);

        float liftL = Math.max(0.0f, -sinL);
        float stanceL = Math.max(0.0f, sinL);
        float thighPitchL = (cosL * 1.08f - liftL * 0.48f) * move;
        float kneeL = (0.12f + 0.98f * liftL + 0.20f * stanceL) * move + 0.06f * (1.0f - move);

        model.rightLeg.pitch = thighPitchR;
        model.rightLeg.yaw = -torsoTwist * 0.45f;
        model.rightLeg.roll = 0.03f;
        model.rightLeg.originY = hipY - liftR * 0.65f * move;
        model.rightLeg.originZ = hipZ - MathHelper.sin(torsoTwist) * 1.6f;

        model.leftLeg.pitch = thighPitchL;
        model.leftLeg.yaw = -torsoTwist * 0.45f;
        model.leftLeg.roll = -0.03f;
        model.leftLeg.originY = hipY - liftL * 0.65f * move;
        model.leftLeg.originZ = hipZ + MathHelper.sin(torsoTwist) * 1.6f;

        setBend(model.rightLeg, kneeR, LEG_JOINT_Y, 0.0f);
        setBend(model.leftLeg, kneeL, LEG_JOINT_Y, 0.0f);

        float idleBreath = MathHelper.sin(state.age * 0.07f) * 0.03f;
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean isSelf = (mc != null && mc.player != null && (state instanceof PlayerEntityRenderState ps && (ps.id == mc.player.getId() || ps.id <= 0)));
        boolean isAlone = (mc != null && mc.world != null && mc.world.getPlayers().size() <= 1);
        boolean raisedArms = fun.isRaisedArms() && (!isSelf || isAlone);
        if (!raisedArms) {
            boolean customRight = isArmBusy(state, true);
            boolean customLeft = isArmBusy(state, false);

            if (!customRight) {
                float armFwdR = Math.max(0.0f, -cosL);
                model.rightArm.pitch = (cosL * 0.92f - armFwdR * 0.20f) * move + idleBreath;
                model.rightArm.yaw = torsoTwist * 0.6f;
                model.rightArm.roll = 0.08f + 0.07f * move;
                model.rightArm.originY = 2.0f + bob;
                model.rightArm.originZ = MathHelper.sin(torsoTwist) * 1.6f;
                float elbowR = 0.16f + (0.28f + 0.68f * armFwdR) * move;
                setBend(model.rightArm, -elbowR, ARM_JOINT_Y, 0.0f);
            } else {
                model.rightArm.originY = 2.0f + bob;
                float swingElbow = state.handSwingProgress > 0.0f && state.mainArm == Arm.RIGHT
                        ? 0.35f + 0.35f * MathHelper.sin(state.handSwingProgress * MathHelper.PI) : 0.24f;
                setBend(model.rightArm, -swingElbow, ARM_JOINT_Y, 0.0f);
            }

            if (!customLeft) {
                float armFwdL = Math.max(0.0f, -cosR);
                model.leftArm.pitch = (cosR * 0.92f - armFwdL * 0.20f) * move - idleBreath;
                model.leftArm.yaw = torsoTwist * 0.6f;
                model.leftArm.roll = -0.08f - 0.07f * move;
                model.leftArm.originY = 2.0f + bob;
                model.leftArm.originZ = -MathHelper.sin(torsoTwist) * 1.6f;
                float elbowL = 0.16f + (0.28f + 0.68f * armFwdL) * move;
                setBend(model.leftArm, -elbowL, ARM_JOINT_Y, 0.0f);
            } else {
                model.leftArm.originY = 2.0f + bob;
                float swingElbow = state.handSwingProgress > 0.0f && state.mainArm == Arm.LEFT
                        ? 0.35f + 0.35f * MathHelper.sin(state.handSwingProgress * MathHelper.PI) : 0.24f;
                setBend(model.leftArm, -swingElbow, ARM_JOINT_Y, 0.0f);
            }
        }
    }

    public static void syncPlayerOverlays(PlayerEntityModel model) {
        copyBend(model.rightLeg, model.rightPants);
        copyBend(model.leftLeg, model.leftPants);
        copyBend(model.rightArm, model.rightSleeve);
        copyBend(model.leftArm, model.leftSleeve);
        setBend(model.jacket, 0.0f, 0.0f, 0.0f);
    }

    public static void applyBentArmToItem(ModelPart arm, MatrixStack matrices) {
        if ((Object) arm instanceof BendablePart bendable) {
            float bend = bendable.egg$getBendAngle();
            if (Math.abs(bend) > 0.002f) {
                float jy = bendable.egg$getJointY() / 16.0f;
                matrices.translate(0.0f, jy, 0.0f);
                matrices.multiply(RotationAxis.POSITIVE_X.rotation(bend));
                matrices.translate(0.0f, -jy, 0.0f);
            }
        }
    }

    private static boolean isArmBusy(BipedEntityRenderState state, boolean right) {
        BipedEntityModel.ArmPose pose = right ? state.rightArmPose : state.leftArmPose;
        if (pose != BipedEntityModel.ArmPose.EMPTY && pose != BipedEntityModel.ArmPose.ITEM) {
            return true;
        }
        return state.handSwingProgress > 0.0f && ((state.mainArm == Arm.RIGHT) == right);
    }

    private static void setBend(ModelPart part, float angle, float jointY, float centerZ) {
        if ((Object) part instanceof BendablePart bendable) {
            bendable.egg$setBend(angle, jointY, centerZ);
        }
    }

    private static void copyBend(ModelPart src, ModelPart dst) {
        if ((Object) src instanceof BendablePart s && (Object) dst instanceof BendablePart d) {
            d.egg$setBend(s.egg$getBendAngle(), s.egg$getJointY(), s.egg$getJointCenterZ());
        }
    }

    public static void renderBentCuboid(ModelPart.Cuboid cuboid, MatrixStack.Entry entry, VertexConsumer consumer,
                                        int light, int overlay, int color, float bendAngle, float jointY, float centerZ) {
        Matrix4f posMat = entry.getPositionMatrix();
        Vector3f tmpPos = new Vector3f();
        Vector3f tmpNormal = new Vector3f();

        float[] px = new float[6];
        float[] py = new float[6];
        float[] pz = new float[6];
        float[] pu = new float[6];
        float[] pv = new float[6];
        float[] pa = new float[6];

        float[] qx = new float[4];
        float[] qy = new float[4];
        float[] qz = new float[4];

        for (ModelPart.Quad quad : cuboid.sides) {
            if (quad == null) continue;
            ModelPart.Vertex[] verts = quad.vertices();
            if (verts == null || verts.length != 4) continue;

            float minY = Float.POSITIVE_INFINITY;
            float maxY = Float.NEGATIVE_INFINITY;
            for (int i = 0; i < 4; i++) {
                float vy = verts[i].y();
                if (vy < minY) minY = vy;
                if (vy > maxY) maxY = vy;
            }

            float origSign = computeWindingSign(verts, quad.direction());

            if (maxY <= jointY + 0.01f) {
                for (int i = 0; i < 4; i++) {
                    px[i] = verts[i].x();
                    py[i] = verts[i].y();
                    pz[i] = verts[i].z();
                    pu[i] = verts[i].u();
                    pv[i] = verts[i].v();
                    pa[i] = py[i] >= jointY - 0.01f ? bendAngle * 0.5f : 0.0f;
                }
                emitBentQuad(posMat, entry, consumer, light, overlay, color, jointY, centerZ,
                        px, py, pz, pu, pv, pa, origSign, quad.direction(), qx, qy, qz, tmpPos, tmpNormal);
            } else if (minY >= jointY - 0.01f) {
                for (int i = 0; i < 4; i++) {
                    px[i] = verts[i].x();
                    py[i] = verts[i].y();
                    pz[i] = verts[i].z();
                    pu[i] = verts[i].u();
                    pv[i] = verts[i].v();
                    pa[i] = py[i] <= jointY + 0.01f ? bendAngle * 0.5f : bendAngle;
                }
                emitBentQuad(posMat, entry, consumer, light, overlay, color, jointY, centerZ,
                        px, py, pz, pu, pv, pa, origSign, quad.direction(), qx, qy, qz, tmpPos, tmpNormal);
            } else {
                int topCount = clipQuadAgainstY(verts, jointY, true, bendAngle, px, py, pz, pu, pv, pa);
                if (topCount == 4) {
                    emitBentQuad(posMat, entry, consumer, light, overlay, color, jointY, centerZ,
                            px, py, pz, pu, pv, pa, origSign, quad.direction(), qx, qy, qz, tmpPos, tmpNormal);
                }
                int botCount = clipQuadAgainstY(verts, jointY, false, bendAngle, px, py, pz, pu, pv, pa);
                if (botCount == 4) {
                    emitBentQuad(posMat, entry, consumer, light, overlay, color, jointY, centerZ,
                            px, py, pz, pu, pv, pa, origSign, quad.direction(), qx, qy, qz, tmpPos, tmpNormal);
                }
            }
        }
    }

    private static int clipQuadAgainstY(ModelPart.Vertex[] verts, float jointY, boolean keepUpper, float bendAngle,
                                        float[] ox, float[] oy, float[] oz, float[] ou, float[] ov, float[] oa) {
        int count = 0;
        for (int i = 0; i < 4; i++) {
            ModelPart.Vertex cur = verts[i];
            ModelPart.Vertex next = verts[(i + 1) & 3];
            boolean curIn = keepUpper ? (cur.y() <= jointY) : (cur.y() >= jointY);
            boolean nextIn = keepUpper ? (next.y() <= jointY) : (next.y() >= jointY);

            if (curIn) {
                ox[count] = cur.x();
                oy[count] = cur.y();
                oz[count] = cur.z();
                ou[count] = cur.u();
                ov[count] = cur.v();
                oa[count] = Math.abs(cur.y() - jointY) <= 0.01f
                        ? bendAngle * 0.5f
                        : (keepUpper ? 0.0f : bendAngle);
                count++;
            }
            if (curIn != nextIn) {
                float dy = next.y() - cur.y();
                float t = Math.abs(dy) < 1.0e-5f ? 0.5f : (jointY - cur.y()) / dy;
                ox[count] = MathHelper.lerp(t, cur.x(), next.x());
                oy[count] = jointY;
                oz[count] = MathHelper.lerp(t, cur.z(), next.z());
                ou[count] = MathHelper.lerp(t, cur.u(), next.u());
                ov[count] = MathHelper.lerp(t, cur.v(), next.v());
                oa[count] = bendAngle * 0.5f;
                count++;
            }
            if (count >= 5) break;
        }
        return count;
    }

    private static float computeWindingSign(ModelPart.Vertex[] verts, Vector3fc dir) {
        float e1x = verts[1].x() - verts[0].x();
        float e1y = verts[1].y() - verts[0].y();
        float e1z = verts[1].z() - verts[0].z();
        float e2x = verts[2].x() - verts[0].x();
        float e2y = verts[2].y() - verts[0].y();
        float e2z = verts[2].z() - verts[0].z();
        float cx = e1y * e2z - e1z * e2y;
        float cy = e1z * e2x - e1x * e2z;
        float cz = e1x * e2y - e1y * e2x;
        float dot = cx * dir.x() + cy * dir.y() + cz * dir.z();
        return dot >= 0.0f ? 1.0f : -1.0f;
    }

    private static void emitBentQuad(Matrix4f posMat, MatrixStack.Entry entry, VertexConsumer consumer,
                                     int light, int overlay, int color, float jointY, float centerZ,
                                     float[] px, float[] py, float[] pz, float[] pu, float[] pv, float[] pa,
                                     float origSign, Vector3fc fallbackDir,
                                     float[] qx, float[] qy, float[] qz, Vector3f tmpPos, Vector3f tmpNormal) {
        float jy = jointY / 16.0f;
        float cz = centerZ / 16.0f;

        for (int i = 0; i < 4; i++) {
            float wx = px[i] / 16.0f;
            float wy = py[i] / 16.0f;
            float wz = pz[i] / 16.0f;
            float ang = pa[i];
            if (Math.abs(ang) > 1.0e-5f) {
                float dy = wy - jy;
                float dz = wz - cz;
                float c = MathHelper.cos(ang);
                float s = MathHelper.sin(ang);
                wy = jy + dy * c - dz * s;
                wz = cz + dy * s + dz * c;
            }
            qx[i] = wx;
            qy[i] = wy;
            qz[i] = wz;
        }

        float e1x = qx[1] - qx[0], e1y = qy[1] - qy[0], e1z = qz[1] - qz[0];
        float e2x = qx[2] - qx[0], e2y = qy[2] - qy[0], e2z = qz[2] - qz[0];
        float nx = (e1y * e2z - e1z * e2y) * origSign;
        float ny = (e1z * e2x - e1x * e2z) * origSign;
        float nz = (e1x * e2y - e1y * e2x) * origSign;
        float lenSq = nx * nx + ny * ny + nz * nz;
        if (lenSq > 1.0e-10f) {
            float inv = MathHelper.inverseSqrt(lenSq);
            tmpNormal.set(nx * inv, ny * inv, nz * inv);
        } else {
            tmpNormal.set(fallbackDir);
        }
        entry.transformNormal(tmpNormal, tmpNormal);
        float fnx = tmpNormal.x();
        float fny = tmpNormal.y();
        float fnz = tmpNormal.z();

        for (int i = 0; i < 4; i++) {
            posMat.transformPosition(qx[i], qy[i], qz[i], tmpPos);
            consumer.vertex(tmpPos.x(), tmpPos.y(), tmpPos.z(), color, pu[i], pv[i], overlay, light, fnx, fny, fnz);
        }
    }
}
