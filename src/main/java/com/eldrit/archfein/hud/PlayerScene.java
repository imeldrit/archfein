package com.eldrit.archfein.hud;

import com.eldrit.archfein.Archfein;
import com.eldrit.archfein.config.Config;
import com.eldrit.archfein.gui.Icons;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The cinematic behind the coin: your own player, waist up on black, holds the drop in one hand and flicks the coin
 * with the other while the camera follows it and pushes in on the catch.
 *
 * <p>All motion comes from a Blockbench animation (made by tools/CoinAnimation.java, editable in Blockbench).
 * The player and the coin go through the same camera, so the coin always sits on the hand.
 */
public final class PlayerScene {
    private static final String RESOURCE = "/assets/archfein/animations/coinflip.animation.json";
    /** Coin radius in model pixels at scale 1 (the rig's coin is 5.2 pixels across). */
    private static final float COIN_PX = 2.6f;
    /** Players are drawn at 15/16 size. */
    private static final float MODEL_SCALE = 0.9375f;

    private static BedrockAnimation bundled;
    private static BedrockAnimation custom;
    private static long customStamp = -1;
    private static long lastCheck;
    private static String heldName;
    private static ItemStack heldStack;

    /** The render state being posed by the scene right now, and its pose (read by the model mixin). */
    private static volatile EntityRenderState posed;
    private static volatile Pose posedPose;

    /** Everything the animation says about one moment. Angles in degrees as Blockbench has them. */
    public record Pose(float bodyYaw, Vector3f head, Vector3f rightArm, Vector3f leftArm, Vector3f coin, float spin,
                       float coinScale, Vector3f focus, float lookUp, float zoom) {
    }

    /** One moment, on screen. */
    record Frame(Pose pose, float px, Quaternionf camera, Quaternionf tilt, Vector3f translation, float coinX,
                 float coinY, float coinRadius, float itemX, float itemY) {
    }

    private PlayerScene() {
    }

    static boolean available(Minecraft mc) {
        return Config.get().coinFlipPlayer && mc.player != null && mc.level != null && animation() != null;
    }

    /** config/archfein/coinflip.animation.json if there is one (reloaded when it changes), else the built-in one. */
    static BedrockAnimation animation() {
        // Look for an edited file at most once a second, not every frame.
        long now = System.currentTimeMillis();
        if (now - lastCheck < 1000) return custom != null ? custom : bundled();
        lastCheck = now;
        Path file = FabricLoader.getInstance().getConfigDir().resolve(Archfein.MOD_ID).resolve("coinflip.animation.json");
        try {
            if (Files.isRegularFile(file)) {
                long stamp = Files.getLastModifiedTime(file).toMillis();
                if (stamp != customStamp) {
                    customStamp = stamp;
                    custom = null;
                    try (InputStream in = Files.newInputStream(file)) {
                        custom = BedrockAnimation.read(in);
                    } catch (IOException e) {
                        Archfein.LOG.warn("Can't read {}: {}", file, e.getMessage());
                    }
                }
                if (custom != null) return custom;
            }
        } catch (IOException ignored) {
            // fall back to the built-in animation
        }
        custom = null;
        customStamp = -1;
        return bundled();
    }

    private static BedrockAnimation bundled() {
        if (bundled == null) {
            try (InputStream in = PlayerScene.class.getResourceAsStream(RESOURCE)) {
                if (in != null) bundled = BedrockAnimation.read(in);
            } catch (IOException e) {
                Archfein.LOG.error("The built-in coin flip animation is broken", e);
            }
        }
        return bundled;
    }

    static Pose pose(float ms) {
        BedrockAnimation a = animation();
        float s = ms / 1000f;
        Vector3f zero = new Vector3f();
        Vector3f one = new Vector3f(1);
        return new Pose(
                a.sample("body", "rotation", s, zero).y,
                a.sample("head", "rotation", s, zero),
                a.sample("right_arm", "rotation", s, zero),
                a.sample("left_arm", "rotation", s, zero),
                a.sample("coin", "position", s, zero),
                a.sample("coin", "rotation", s, zero).x,
                a.sample("coin", "scale", s, one).x,
                a.sample("camera", "position", s, new Vector3f(0, 22, 0)),
                a.sample("camera", "rotation", s, zero).x,
                Math.max(0.05f, a.sample("camera", "scale", s, one).x));
    }

    /** A point of the rig (Blockbench pixels, turning with the body) in the entity renderer's space (blocks). */
    static Vector3f world(Vector3f px, float bodyYaw) {
        // The game's model space has y pointing down from the neck; the renderer then flips x and y, lifts the
        // model by 1.501 blocks, shrinks it to 15/16 and turns it by the body's yaw.
        float x = -px.x / 16f;
        float y = 1.501f - (24f - px.y) / 16f;
        float z = px.z / 16f;
        Vector3f p = new Vector3f(x, y, z).mul(MODEL_SCALE);
        return p.rotateY((float) Math.toRadians(-bodyYaw));
    }

    static Frame frame(float ms, int w, int h, float rise) {
        Pose pose = pose(ms);
        float px = h * 0.55f * pose.zoom();
        float tiltRad = (float) Math.toRadians(pose.lookUp());
        Quaternionf tilt = new Quaternionf().rotateX(tiltRad);
        Quaternionf camera = new Quaternionf().rotateZ((float) Math.PI).mul(tilt);
        // Put the camera's focus at (w/2, 0.45 h), pushed down by `rise` while the scene opens and closes.
        Vector3f focus = camera.transform(world(pose.focus(), pose.bodyYaw()));
        Vector3f translation = new Vector3f(0, (rise - 0.05f) * h / px, 0).sub(focus);
        Vector3f coin = camera.transform(world(pose.coin(), pose.bodyYaw())).add(translation);
        float radius = COIN_PX / 16f * MODEL_SCALE * pose.coinScale() * px;
        Vector3f item = camera.transform(world(itemHand(pose.rightArm()), pose.bodyYaw())).add(translation);
        return new Frame(pose, px, camera, tilt, translation, w / 2f + coin.x * px, h / 2f + coin.y * px, radius,
                w / 2f + item.x * px, h / 2f + item.y * px);
    }

    /** Where the item in the right hand is, in rig pixels: just past the fist, the same maths as the game. */
    static Vector3f itemHand(Vector3f armDegrees) {
        Vector3f p = new Vector3f(-1, 9f, -7f)
                .rotateX((float) Math.toRadians(-armDegrees.x))
                .rotateY((float) Math.toRadians(armDegrees.y))
                .rotateZ((float) Math.toRadians(-armDegrees.z));
        return new Vector3f(-5 + p.x, 24 - (2 + p.y), p.z);
    }

    /** Draws the player for this frame, filling the screen. */
    static void drawPlayer(GuiGraphicsExtractor g, Minecraft mc, Frame f, ItemStack held) {
        LocalPlayer player = mc.player;
        if (player == null) return;
        EntityRenderState state = mc.getEntityRenderDispatcher().getRenderer(player).createRenderState(player, 1f);
        if (!(state instanceof AvatarRenderState a)) return;
        a.shadowPieces.clear();
        a.outlineColor = 0;
        a.nameTag = null;
        a.scoreText = null;
        a.bodyRot = 180f + f.pose().bodyYaw();
        a.yRot = 0;
        a.xRot = 0;
        a.walkAnimationPos = 0;
        a.walkAnimationSpeed = 0;
        a.isCrouching = false;
        a.boundingBoxWidth *= a.scale;
        a.boundingBoxHeight *= a.scale;
        a.scale = 1f;
        // Not your entity id: mods that resize or restyle your own player in the world (ScaleMe's "player scale",
        // for one) look the player up by id, and the scene always wants you at full size.
        a.id = -1;

        a.rightArmPose = HumanoidModel.ArmPose.ITEM;
        a.leftArmPose = HumanoidModel.ArmPose.EMPTY;
        a.rightHandItemStack = held;
        mc.getItemModelResolver().updateForLiving(a.rightHandItemState, held, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                player);
        a.leftHandItemStack = ItemStack.EMPTY;
        a.leftHandItemState.clear();

        posedPose = f.pose();
        posed = a;
        g.entity(a, f.px(), f.translation(), f.camera(), f.tilt(), 0, 0, g.guiWidth(), g.guiHeight());
    }

    /**
     * Called at the end of every humanoid model's setupAnim (the player and their armour): if it's our scene's
     * player, puts the animation's pose on it and hides the legs.
     */
    public static void applyPose(Object state, ModelPart head, ModelPart body, ModelPart rightArm, ModelPart leftArm,
                                 ModelPart rightLeg, ModelPart leftLeg) {
        Pose pose = posedPose;
        if (state != posed || pose == null) return;
        // Undo anything vanilla added on top (a sword swing twists the body and moves the shoulders).
        body.resetPose();
        rightArm.resetPose();
        leftArm.resetPose();
        set(head, pose.head());
        set(rightArm, pose.rightArm());
        set(leftArm, pose.leftArm());
        for (ModelPart leg : new ModelPart[]{rightLeg, leftLeg}) {
            leg.xScale = 0;
            leg.yScale = 0;
            leg.zScale = 0;
        }
    }

    /** Blockbench (Bedrock) degrees to the game's radians: x and z flip, as the game's y axis points down. */
    private static void set(ModelPart part, Vector3f degrees) {
        part.xRot = (float) Math.toRadians(-degrees.x);
        part.yRot = (float) Math.toRadians(degrees.y);
        part.zRot = (float) Math.toRadians(-degrees.z);
    }

    static ItemStack held(String item) {
        if (item.equals(heldName)) return heldStack;
        ItemStack real = com.eldrit.archfein.price.SkyblockItems.stack(item);
        if (real == null || real.isEmpty()) {
            // Not known yet (the item list may still be loading): a stand-in, and look again next time.
            ItemStack guess = Icons.guess(item);
            return guess.isEmpty() ? new ItemStack(Items.NETHER_STAR) : guess;
        }
        heldName = item;
        heldStack = real;
        return heldStack;
    }
}
