import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The coin-flip animation, written as Blockbench (Bedrock) files. Run from the project folder:
 * {@code java tools/CoinAnimation.java}. It writes:
 * <ul>
 *   <li>{@code blockbench/coinflip.geo.json}: a player rig (open it in Blockbench; drop your skin PNG on it)</li>
 *   <li>{@code blockbench/coinflip.animation.json}: the animation (Animate tab, File, Import Animation)</li>
 *   <li>the same animation into the mod's assets, which is what the game plays</li>
 * </ul>
 * Tweak it in Blockbench and export it over src/main/resources/assets/archfein/animations/coinflip.animation.json:
 * the mod plays whatever is there.
 *
 * <p>Bones: body (y rotation = how far the whole player is turned), head, right_arm (holds the drop), left_arm (flicks
 * the coin), coin (position in model pixels, x rotation = spin, scale), camera (position = what the camera looks
 * at, rotation x = looking up, scale x = zoom). Times are seconds, angles degrees, positions Blockbench pixels
 * (16 = one block, y up). coin and camera are children of body, so they turn with the player.
 *
 * <p>To try an edit without rebuilding the mod: export the animation to config/archfein/coinflip.animation.json;
 * the game uses that file when it exists.
 */
public class CoinAnimation {
    static final double LENGTH = 5.1;

    public static void main(String[] args) throws IOException {
        linear.clear();
        Map<String, Map<String, List<double[]>>> bones = new LinkedHashMap<>();

        // The whole player turns a little to show off the coin arm, then squares up as the camera closes in.
        channel(bones, "body", "rotation",
                k(0.0, 0, 30, 0), k(1.4, 0, 18, 0), k(2.5, 0, 6, 0), k(3.2, 0, 3, 0), k(5.1, 0, 2, 0));

        // Eyes on the coin: down at the hand, up with the toss, down for the catch.

        // Coin arm: held out, a small dip (wind-up), the flick, then waiting for the catch.
        double[][] leftArm = {
                {0.0, 48, 0, 16}, {0.16, 38, 0, 16}, {0.3, 72, 0, 16}, {0.55, 62, 0, 14}, {1.2, 60, 0, 16},
                {2.3, 76, 0, 20}, {2.45, 80, 0, 20}, {2.62, 70, 0, 20}, {2.74, 56, 0, 20}, {2.9, 67, 0, 19},
                {3.5, 74, 0, 16},
                {5.1, 76, 0, 16}};
        channel(bones, "left_arm", "rotation", leftArm);
        // Drop arm: holds the item out to the side, bobbing a touch.
        channel(bones, "right_arm", "rotation",
                k(0.0, 36, 35, -12), k(0.3, 40, 35, -11), k(1.5, 44, 37, -10), k(2.3, 40, 30, -12), k(2.74, 38, 20, -10),
                k(2.95, 42, 18, -8), k(5.1, 42, 18, -6));

        // The coin (a child of body): sits on the fist, is flicked almost straight up, spins,
        // drops back onto the fist, and rides it up toward the camera.
        double[] hand0 = coinOnHand(sample(leftArm, 0.0));
        double[] hand1 = coinOnHand(sample(leftArm, 0.16));
        double[] release = coinOnHand(sample(leftArm, 0.3));
        double[] catchAt = coinOnHand(sample(leftArm, 2.74));
        double[][] lift = {{0.3, 0}, {0.48, 8}, {0.75, 13}, {1.15, 15.5}, {1.6, 14.5}, {2.05, 10.5}, {2.4, 5.5}, {2.74, 0}};
        List<double[]> coinPos = new ArrayList<>();
        coinPos.add(k(0.0, hand0[0], hand0[1], hand0[2]));
        coinPos.add(k(0.16, hand1[0], hand1[1], hand1[2]));
        for (double[] l : lift) {
            double u = (l[0] - 0.3) / (2.74 - 0.3);
            double[] p = lerp(release, catchAt, u);
            coinPos.add(k(l[0], p[0] + 2.5 * Math.sin(Math.PI * u), p[1] + l[1], p[2] - 3 * Math.sin(Math.PI * u)));
        }
        // After the catch the coin rests on the fist (a pixel above it) wherever the arm goes.
        for (double t : new double[]{2.85, 2.95, 3.1, 3.3, 3.5, 4.2, 5.1}) {
            double[] p = coinOnHand(sample(leftArm, t));
            coinPos.add(k(t, p[0], p[1], p[2]));
        }
        bones.computeIfAbsent("coin", b -> new LinkedHashMap<>()).put("position", coinPos);
        // Spin (x): tilted toward you on the fist, ten turns in the air, lands tilted on the fist, then turns its face to
        // the camera as the hand presents it.
        linear.add("coin/rotation");
        channel(bones, "coin", "rotation",
                k(0.0, 35, 0, 0), k(0.3, 35, 0, 0), k(0.55, 820, 0, 0), k(1.0, 1750, 0, 0), k(1.5, 2550, 0, 0),
                k(2.0, 3100, 0, 0), k(2.4, 3420, 0, 0), k(2.74, 3555, 0, 0), k(2.86, 3572, 0, 0),
                k(3.0, 3550, 0, 0), k(3.15, 3562, 0, 0), k(3.6, 3578, 0, 0), k(5.1, 3582, 0, 0));
        channel(bones, "coin", "scale",
                k(0.0, 0.92, 0.92, 0.92), k(0.3, 0.95, 0.95, 0.95), k(0.5, 1, 1, 1), k(2.62, 1, 1, 1),
                k(2.76, 0.84, 0.84, 0.84), k(2.9, 1.06, 1.06, 1.06), k(3.05, 0.98, 0.98, 0.98), k(3.6, 1.2, 1.2, 1.2),
                k(5.1, 1.22, 1.22, 1.22));

        // Camera (a child of body): position = what it looks at, rotation x = looking up (+) or down (-),
        // scale = zoom. Waist-up on the player, rides up with the coin, then pushes in on the catch.
        // The camera rides up with the coin (almost half way from the chest to it), starts pushing in at the top of
        // the toss, and after the catch looks between the coin and the face, so you still see who's holding it.
        double[] chest = {2, 22, -3};
        double[] face = {0, 27, -2};
        java.util.function.DoubleFunction<double[]> coinAt = t -> {
            double u = (t - 0.3) / (2.74 - 0.3);
            double[] p = lerp(release, catchAt, u);
            double l = 15.5 * Math.sin(Math.PI * Math.min(1, u * 1.15));
            return new double[]{p[0] + 2.5 * Math.sin(Math.PI * u), p[1] + Math.max(0, l), p[2] - 3 * Math.sin(Math.PI * u)};
        };
        // The head watches the coin the whole time: aimed at where it is (a moment ahead, as eyes lead), from the
        // eyes on the front of the head. Pitch up is +x, turning toward the coin hand (+x side) is -y.
        java.util.function.DoubleFunction<double[]> coinAll = t -> t < 0.3 || t > 2.74
                ? coinOnHand(sample(leftArm, Math.min(t, 5.1))) : coinAt.apply(t);
        double[] eye = {0, 28, -4};
        List<double[]> head = new ArrayList<>();
        for (double t : new double[]{0.0, 0.2, 0.35, 0.5, 0.7, 0.9, 1.15, 1.4, 1.7, 2.0, 2.3, 2.55, 2.74, 2.9, 3.2,
                3.6, 4.4, 5.1}) {
            double[] c = coinAll.apply(t + 0.06);
            double dx = c[0] - eye[0];
            double dy = c[1] - eye[1];
            double forward = Math.max(2, eye[2] - c[2]);
            double pitch = Math.clamp(Math.toDegrees(Math.atan2(dy, Math.hypot(dx, forward))), -35, 62);
            double yaw = Math.clamp(-Math.toDegrees(Math.atan2(dx, forward)), -55, 55);
            head.add(k(t, pitch, yaw, 0));
        }
        bones.computeIfAbsent("head", b -> new LinkedHashMap<>()).put("rotation", head);

        double[] shown = lerp(coinOnHand(sample(leftArm, 3.6)), face, 0.22);
        double[] held = lerp(coinOnHand(sample(leftArm, 5.1)), face, 0.22);
        double[] caught = lerp(catchAt, face, 0.28);
        caught[1] += 1.5;
        List<double[]> camera = new ArrayList<>();
        camera.add(k(0.0, chest[0], chest[1], chest[2]));
        camera.add(k(0.3, chest[0] + 1, chest[1] + 1, chest[2]));
        for (double t : new double[]{0.75, 1.15, 1.6, 2.0}) {
            double[] c = coinAt.apply(t);
            camera.add(k(t, chest[0] + (c[0] - chest[0]) * 0.5, chest[1] + (c[1] - chest[1]) * 0.5, chest[2]));
        }
        camera.add(k(2.4, (caught[0] + coinAt.apply(2.4)[0]) / 2, (caught[1] + coinAt.apply(2.4)[1]) / 2, caught[2]));
        camera.add(k(2.85, caught[0], caught[1], caught[2]));
        camera.add(k(3.6, shown[0], shown[1], shown[2]));
        camera.add(k(5.1, held[0], held[1], held[2]));
        bones.computeIfAbsent("camera", b -> new LinkedHashMap<>()).put("position", camera);
        channel(bones, "camera", "rotation",
                k(0.0, -4, 0, 0), k(0.75, 4, 0, 0), k(1.15, 6, 0, 0), k(1.7, 4, 0, 0), k(2.3, 1, 0, 0),
                k(2.85, -3, 0, 0), k(3.6, -3, 0, 0), k(5.1, -3, 0, 0));
        channel(bones, "camera", "scale",
                k(0.0, 1, 1, 1), k(0.3, 1, 1, 1), k(0.75, 0.97, 0.97, 0.97), k(1.15, 1.0, 1.0, 1.0),
                k(1.8, 1.12, 1.12, 1.12), k(2.4, 1.28, 1.28, 1.28), k(2.85, 1.42, 1.42, 1.42),
                k(3.6, 1.62, 1.62, 1.62), k(5.1, 1.68, 1.68, 1.68));

        String animation = animationJson(bones);
        Path bb = Path.of("blockbench");
        Files.createDirectories(bb);
        Files.writeString(bb.resolve("coinflip.animation.json"), animation);
        Files.writeString(bb.resolve("coinflip.geo.json"), GEO);
        Path asset = Path.of("src/main/resources/assets/archfein/animations/coinflip.animation.json");
        Files.createDirectories(asset.getParent());
        Files.writeString(asset, animation);
        System.out.println("Wrote blockbench/coinflip.geo.json, blockbench/coinflip.animation.json and " + asset);
    }

    // ---- Where the hand is ----------------------------------------------------------------------

    /**
     * The top of the left fist for an arm rotation (Blockbench degrees), in Blockbench pixels (y up). Same maths as
     * the game: the arm
     * pivots at the shoulder (5, 22, 0) and the fist is 10 pixels down the arm; rotations apply x, then y, then z.
     */
    static double[] coinOnHand(double[] rot) {
        // Java model space: y down from the neck. The fist's centre; the coin then sits 2.6 pixels above it.
        double[] p = {1, 9, 0};
        // Blockbench (Bedrock) angles to the game's: x and z flip sign, because the game's y axis points down.
        p = rotX(p, Math.toRadians(-rot[0]));
        p = rotY(p, Math.toRadians(rot[1]));
        p = rotZ(p, Math.toRadians(-rot[2]));
        double jx = 5 + p[0];
        double jy = 2 + p[1];
        double jz = p[2];
        return new double[]{jx, 24 - jy + 2.6, jz};
    }

    static double[] rotX(double[] p, double a) {
        return new double[]{p[0], p[1] * Math.cos(a) - p[2] * Math.sin(a), p[1] * Math.sin(a) + p[2] * Math.cos(a)};
    }

    static double[] rotY(double[] p, double a) {
        return new double[]{p[0] * Math.cos(a) + p[2] * Math.sin(a), p[1], -p[0] * Math.sin(a) + p[2] * Math.cos(a)};
    }

    static double[] rotZ(double[] p, double a) {
        return new double[]{p[0] * Math.cos(a) - p[1] * Math.sin(a), p[0] * Math.sin(a) + p[1] * Math.cos(a), p[2]};
    }

    /** Linear sample of a keyframe list (only used to place the coin on the hand). */
    static double[] sample(double[][] keys, double t) {
        for (int i = 0; i < keys.length - 1; i++) {
            if (t <= keys[i + 1][0]) {
                double u = (t - keys[i][0]) / (keys[i + 1][0] - keys[i][0]);
                return new double[]{keys[i][1] + (keys[i + 1][1] - keys[i][1]) * u,
                        keys[i][2] + (keys[i + 1][2] - keys[i][2]) * u, keys[i][3] + (keys[i + 1][3] - keys[i][3]) * u};
            }
        }
        double[] last = keys[keys.length - 1];
        return new double[]{last[1], last[2], last[3]};
    }

    static double[] lerp(double[] a, double[] b, double u) {
        return new double[]{a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u, a[2] + (b[2] - a[2]) * u};
    }

    // ---- Writing --------------------------------------------------------------------------------

    /** Channels ("bone/channel") written with linear keys instead of Catmull-Rom: no overshoot. */
    static final java.util.Set<String> linear = new java.util.HashSet<>();

    static double[] k(double t, double x, double y, double z) {
        return new double[]{t, x, y, z};
    }

    static void channel(Map<String, Map<String, List<double[]>>> bones, String bone, String channel, double[]... keys) {
        bones.computeIfAbsent(bone, b -> new LinkedHashMap<>()).put(channel, List.of(keys));
    }

    static String animationJson(Map<String, Map<String, List<double[]>>> bones) {
        StringBuilder s = new StringBuilder();
        s.append("{\n\t\"format_version\": \"1.8.0\",\n\t\"animations\": {\n\t\t\"animation.archfein.coinflip\": {\n");
        s.append("\t\t\t\"animation_length\": ").append(num(LENGTH)).append(",\n\t\t\t\"bones\": {\n");
        int b = 0;
        for (var bone : bones.entrySet()) {
            s.append("\t\t\t\t\"").append(bone.getKey()).append("\": {\n");
            int c = 0;
            for (var channel : bone.getValue().entrySet()) {
                s.append("\t\t\t\t\t\"").append(channel.getKey()).append("\": {\n");
                List<double[]> keys = channel.getValue();
                for (int i = 0; i < keys.size(); i++) {
                    double[] key = keys.get(i);
                    s.append("\t\t\t\t\t\t\"").append(num(key[0])).append("\": {\"post\": [").append(num(key[1]))
                            .append(", ").append(num(key[2])).append(", ").append(num(key[3]))
                            .append("], \"lerp_mode\": \"").append(linear.contains(bone.getKey() + "/" + channel.getKey()) ? "linear" : "catmullrom").append("\"}").append(i < keys.size() - 1 ? "," : "").append("\n");
                }
                s.append("\t\t\t\t\t}").append(++c < bone.getValue().size() ? "," : "").append("\n");
            }
            s.append("\t\t\t\t}").append(++b < bones.size() ? "," : "").append("\n");
        }
        s.append("\t\t\t}\n\t\t}\n\t}\n}\n");
        return s.toString();
    }

    static String num(double v) {
        String s = String.format(Locale.ROOT, "%.3f", v);
        s = s.replaceAll("0+$", "").replaceAll("\\.$", ".0");
        return s.equals("-0.0") ? "0.0" : s;
    }

    /** A standard 64x64 player rig, plus the coin and a camera marker. */
    static final String GEO = """
            {
            \t"format_version": "1.12.0",
            \t"minecraft:geometry": [
            \t\t{
            \t\t\t"description": {
            \t\t\t\t"identifier": "geometry.archfein_coinflip",
            \t\t\t\t"texture_width": 64,
            \t\t\t\t"texture_height": 64,
            \t\t\t\t"visible_bounds_width": 3,
            \t\t\t\t"visible_bounds_height": 3.5,
            \t\t\t\t"visible_bounds_offset": [0, 1.25, 0]
            \t\t\t},
            \t\t\t"bones": [
            \t\t\t\t{"name": "root", "pivot": [0, 0, 0]},
            \t\t\t\t{"name": "body", "parent": "root", "pivot": [0, 24, 0],
            \t\t\t\t\t"cubes": [{"origin": [-4, 12, -2], "size": [8, 12, 4], "uv": [16, 16]}]},
            \t\t\t\t{"name": "head", "parent": "body", "pivot": [0, 24, 0],
            \t\t\t\t\t"cubes": [{"origin": [-4, 24, -4], "size": [8, 8, 8], "uv": [0, 0]},
            \t\t\t\t\t\t{"origin": [-4, 24, -4], "size": [8, 8, 8], "uv": [32, 0], "inflate": 0.5}]},
            \t\t\t\t{"name": "right_arm", "parent": "body", "pivot": [-5, 22, 0],
            \t\t\t\t\t"cubes": [{"origin": [-8, 12, -2], "size": [4, 12, 4], "uv": [40, 16]}]},
            \t\t\t\t{"name": "left_arm", "parent": "body", "pivot": [5, 22, 0],
            \t\t\t\t\t"cubes": [{"origin": [4, 12, -2], "size": [4, 12, 4], "uv": [32, 48]}]},
            \t\t\t\t{"name": "right_leg", "parent": "body", "pivot": [-1.9, 12, 0],
            \t\t\t\t\t"cubes": [{"origin": [-3.9, 0, -2], "size": [4, 12, 4], "uv": [0, 16]}]},
            \t\t\t\t{"name": "left_leg", "parent": "body", "pivot": [1.9, 12, 0],
            \t\t\t\t\t"cubes": [{"origin": [-0.1, 0, -2], "size": [4, 12, 4], "uv": [16, 48]}]},
            \t\t\t\t{"name": "coin", "parent": "body", "pivot": [0, 0, 0],
            \t\t\t\t\t"cubes": [{"origin": [-2.6, -2.6, -0.3], "size": [5.2, 5.2, 0.6], "uv": [56, 0]}]},
            \t\t\t\t{"name": "camera", "parent": "body", "pivot": [0, 0, 0],
            \t\t\t\t\t"locators": {"camera_focus": [0, 0, 0]}}
            \t\t\t]
            \t\t}
            \t]
            }
            """;
}
