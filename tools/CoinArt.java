import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.AffineTransform;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.GeneralPath;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/**
 * Draws the coin-flip textures (both coin faces and the effect sprites) into
 * src/main/resources/assets/archfein/textures/gui/coin/. Run from the project folder:
 * {@code java tools/CoinArt.java}
 */
public class CoinArt {
    static final int S = 512;          // drawn at 2x, saved at half size for smooth edges
    static final double C = S / 2.0;
    static final String SERIF = pick("Georgia", "Serif");
    static final String HEAVY = pick("Arial Black", "SansSerif");

    public static void main(String[] args) throws IOException {
        File dir = new File("src/main/resources/assets/archfein/textures/gui/coin");
        dir.mkdirs();
        save(face(true), 256, new File(dir, "doubled.png"));
        save(face(false), 256, new File(dir, "deleted.png"));
        save(rays(), 256, new File(dir, "rays.png"));
        save(glow(), 128, new File(dir, "glow.png"));
        save(ring(), 128, new File(dir, "ring.png"));
        save(spark(), 32, new File(dir, "spark.png"));
        System.out.println("Wrote coin textures to " + dir.getAbsolutePath());
    }

    // ---- Coin faces -----------------------------------------------------------------------------

    static BufferedImage face(boolean doubled) {
        BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = setup(img);

        // Reeded outer edge.
        fillCircle(g, 252, radial(0.0f, new float[]{0f, 0.75f, 1f},
                new Color[]{new Color(0xFFE08A), new Color(0xD99A2B), new Color(0x7A4A0C)}, 252));
        g.setStroke(new BasicStroke(3.2f));
        g.setColor(new Color(0x6B3F08));
        for (int i = 0; i < 150; i++) {
            double a = i * Math.PI * 2 / 150;
            g.draw(new java.awt.geom.Line2D.Double(C + Math.cos(a) * 238, C + Math.sin(a) * 238,
                    C + Math.cos(a) * 251, C + Math.sin(a) * 251));
        }
        // Bevelled rim.
        ring(g, 238, 222, new GradientPaint(60, 60, new Color(0xFFF2B0), 450, 450, new Color(0x9A5E10)));
        ring(g, 222, 218, new Color(0x5C3606));

        // Enamel band with the lettering.
        Color[] band = doubled
                ? new Color[]{new Color(0x2E6FD8), new Color(0x163D8C), new Color(0x0B1E4A)}
                : new Color[]{new Color(0xC8202A), new Color(0x7A0C14), new Color(0x3A0408)};
        ring(g, 218, 168, radial(0f, new float[]{0.72f, 0.88f, 1f}, band, 218));
        g.setColor(new Color(255, 255, 255, 30));
        g.setStroke(new BasicStroke(2f));
        g.draw(circle(214));
        arcText(g, "ARCHFEIN", 192, -Math.PI / 2, 7, true, 34);
        arcText(g, "DOUBLE OR NOTHING", 192, Math.PI / 2, 3, false, 26);
        star(g, C - 193, C, 11);
        star(g, C + 193, C, 11);

        // Inner rim.
        ring(g, 168, 154, new GradientPaint(450, 450, new Color(0xFFF2B0), 60, 60, new Color(0x9A5E10)));
        ring(g, 154, 151, new Color(0x5C3606));

        // Centre field.
        Shape field = circle(151);
        Shape oldClip = g.getClip();
        g.setClip(field);
        if (doubled) {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(C, C - 30), 170, new float[]{0f, 0.5f, 1f},
                    new Color[]{new Color(0xE8FBFF), new Color(0x6CC4FF), new Color(0x1E5FB8)}));
            g.fill(field);
            softRays(g, new Color(255, 255, 255, 70), 12, 160);
        } else {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(C, C + 40), 180, new float[]{0f, 0.45f, 1f},
                    new Color[]{new Color(0xFFE27A), new Color(0xF0561C), new Color(0x5E0A08)}));
            g.fill(field);
            flames(g);
        }
        g.setClip(oldClip);

        if (doubled) {
            wing(g, -1);
            wing(g, 1);
            halo(g);
            bigNumber(g, "×2", new Color(0xFFF6C8), new Color(0xF2B024), new Color(0x5A3204), new Color(0xFFFFFF));
        } else {
            horn(g, -1);
            horn(g, 1);
            bigNumber(g, "×0", new Color(0x5A5A5E), new Color(0x161618), new Color(0x200204), new Color(0xFF6A3D));
            crack(g);
        }

        ribbon(g, doubled ? "DOUBLED" : "DELETED",
                doubled ? new Color(0x5BE36E) : new Color(0xFF5A48),
                doubled ? new Color(0x1E8A34) : new Color(0xA0121C),
                doubled ? new Color(0x0F4A1C) : new Color(0x4A050B));

        // Gloss across the whole coin.
        g.setClip(circle(250));
        g.setPaint(new GradientPaint(90, 40, new Color(255, 255, 255, 95), 260, 230, new Color(255, 255, 255, 0)));
        g.fill(new Ellipse2D.Double(-60, -120, 420, 330));
        g.setClip(oldClip);
        sparkle(g, C - 106, C - 110, 12);
        sparkle(g, C + 150, C + 92, 9);
        g.dispose();
        return img;
    }

    static void wing(Graphics2D g, int side) {
        double sx = C + side * 54, sy = C - 22;
        // Three rows of feathers fanned out from the shoulder, longest at the back.
        int[] counts = {7, 6, 5};
        double[] lengths = {96, 76, 54};
        Color[] fills = {new Color(0xD8ECFF), new Color(0xF1F8FF), new Color(0xFFFFFF)};
        for (int row = 0; row < 3; row++) {
            for (int i = counts[row] - 1; i >= 0; i--) {
                double t = i / (double) (counts[row] - 1);
                double angle = Math.toRadians(-82 + t * 100);            // from up to down-outward
                double len = lengths[row] * (1.0 - 0.32 * t);
                double w = 22 - row * 2;
                AffineTransform at = new AffineTransform();
                at.translate(sx, sy);
                at.scale(side, 1);
                at.rotate(angle);
                Shape feather = at.createTransformedShape(featherShape(len, w));
                g.setPaint(new GradientPaint((float) sx, (float) sy - 60, fills[row], (float) sx, (float) sy + 60,
                        new Color(0xA9CBEA)));
                g.fill(feather);
                g.setColor(new Color(0x3A6A9A));
                g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(feather);
            }
        }
    }

    static Shape featherShape(double len, double w) {
        GeneralPath p = new GeneralPath();
        p.moveTo(0, 0);
        p.curveTo(len * 0.25, -w, len * 0.8, -w * 0.8, len, 0);
        p.curveTo(len * 0.8, w * 0.55, len * 0.25, w * 0.6, 0, 0);
        p.closePath();
        return p;
    }

    static void halo(Graphics2D g) {
        Ellipse2D halo = new Ellipse2D.Double(C - 62, C - 128, 124, 30);
        g.setStroke(new BasicStroke(16f));
        g.setColor(new Color(255, 236, 140, 80));
        g.draw(halo);
        g.setStroke(new BasicStroke(9f));
        g.setPaint(new GradientPaint((float) C, (float) C - 128, new Color(0xFFF7C0), (float) C, (float) C - 98,
                new Color(0xE09A1E)));
        g.draw(halo);
        g.setStroke(new BasicStroke(2f));
        g.setColor(new Color(0x7A4A0C));
        g.draw(new Ellipse2D.Double(C - 67, C - 133, 134, 40));
    }

    static void horn(Graphics2D g, int side) {
        AffineTransform at = new AffineTransform();
        at.translate(C + side * 62, C - 52);
        at.scale(side, 1);
        // A devil's horn: thick at the base, sweeping out, then hooking up and in to a sharp tip.
        GeneralPath p = new GeneralPath();
        p.moveTo(-22, 6);
        p.curveTo(-10, -30, 30, -40, 40, -70);      // inner edge
        p.curveTo(44, -82, 38, -92, 30, -100);      // up to the tip
        p.curveTo(58, -84, 60, -50, 46, -24);       // outer edge, bulging out
        p.curveTo(36, -6, 20, 6, 18, 12);
        p.closePath();
        Shape horn = at.createTransformedShape(p);
        g.setPaint(new GradientPaint((float) C, (float) C - 152, new Color(0x2A0306), (float) C, (float) C - 40,
                new Color(0xD01A26)));
        g.fill(horn);
        g.setColor(new Color(0x120103));
        g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(horn);
        // A glint along the outer curve.
        GeneralPath glint = new GeneralPath();
        glint.moveTo(34, -82);
        glint.curveTo(48, -70, 50, -48, 40, -28);
        g.setStroke(new BasicStroke(3.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(255, 150, 120, 150));
        g.draw(at.createTransformedShape(glint));
    }

    static void flames(Graphics2D g) {
        // Rows of flame tongues licking up from the bottom of the field.
        long seed = 7;
        java.util.Random r = new java.util.Random(seed);
        Color[][] rows = {
                {new Color(0x8A0E0A), new Color(0xD8361A)},
                {new Color(0xE8461C), new Color(0xFF9A2E)},
                {new Color(0xFFB238), new Color(0xFFF0A0)}};
        double[] base = {C + 160, C + 160, C + 160};
        double[] height = {250, 185, 120};
        for (int row = 0; row < 3; row++) {
            int n = 9 - row * 2;
            for (int i = 0; i < n; i++) {
                double x = C - 170 + (340.0 / (n - 1)) * i + r.nextGaussian() * 8;
                double h = height[row] * (0.75 + r.nextDouble() * 0.4) * (1 - Math.abs(x - C) / 420);
                double w = 46 - row * 8;
                GeneralPath f = new GeneralPath();
                f.moveTo(x - w, base[row]);
                f.curveTo(x - w * 1.1, base[row] - h * 0.5, x - w * 0.1, base[row] - h * 0.6, x + w * 0.25,
                        base[row] - h);
                f.curveTo(x + w * 0.3, base[row] - h * 0.55, x + w * 1.2, base[row] - h * 0.45, x + w,
                        base[row]);
                f.closePath();
                g.setPaint(new GradientPaint((float) x, (float) (base[row] - h), rows[row][1], (float) x,
                        (float) base[row] - 30, rows[row][0]));
                g.fill(f);
            }
        }
        g.setPaint(new RadialGradientPaint(new Point2D.Double(C, C - 20), 150, new float[]{0f, 1f},
                new Color[]{new Color(255, 230, 150, 0), new Color(60, 0, 0, 130)}));
        g.fill(circle(151));
    }

    static void bigNumber(Graphics2D g, String text, Color top, Color bottom, Color outline, Color glow) {
        Font font = new Font(SERIF, Font.BOLD, 150);
        Shape shape = centred(g, text, font, C, C + 4);
        var b = shape.getBounds2D();
        // Glow.
        for (int i = 5; i >= 1; i--) {
            g.setColor(new Color(glow.getRed(), glow.getGreen(), glow.getBlue(), 22));
            g.setStroke(new BasicStroke(i * 7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(shape);
        }
        g.setColor(outline);
        g.setStroke(new BasicStroke(14f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(shape);
        g.setPaint(new GradientPaint(0, (float) b.getMinY(), top, 0, (float) b.getMaxY(), bottom));
        g.fill(shape);
        // Shine on the top half of the letters.
        Shape old = g.getClip();
        g.clip(shape);
        g.setPaint(new GradientPaint(0, (float) b.getMinY(), new Color(255, 255, 255, 150), 0,
                (float) (b.getMinY() + b.getHeight() * 0.5), new Color(255, 255, 255, 0)));
        g.fill(new java.awt.geom.Rectangle2D.Double(b.getMinX(), b.getMinY(), b.getWidth(), b.getHeight() * 0.48));
        g.setClip(old);
    }

    static void crack(Graphics2D g) {
        GeneralPath p = new GeneralPath();
        p.moveTo(C + 8, C - 58);
        p.lineTo(C + 22, C - 22);
        p.lineTo(C + 6, C - 2);
        p.lineTo(C + 30, C + 30);
        p.lineTo(C + 18, C + 52);
        g.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(0xFF7A3D));
        g.draw(p);
        g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(0xFFF0B0));
        g.draw(p);
    }

    static void ribbon(Graphics2D g, String text, Color light, Color dark, Color outline) {
        double y = C + 82, half = 124, bend = 20, thick = 48;
        // Folded tails.
        for (int side = -1; side <= 1; side += 2) {
            GeneralPath tail = new GeneralPath();
            double x0 = C + side * (half - 14);
            tail.moveTo(x0, y - thick / 2 + 12);
            tail.lineTo(x0 + side * 38, y - thick / 2 + 16);
            tail.lineTo(x0 + side * 26, y + 8);
            tail.lineTo(x0 + side * 38, y + thick / 2 + 2);
            tail.lineTo(x0, y + thick / 2 + 6);
            tail.closePath();
            g.setColor(dark.darker());
            g.fill(tail);
            g.setColor(outline);
            g.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(tail);
        }
        GeneralPath band = new GeneralPath();
        band.moveTo(C - half, y - thick / 2);
        band.quadTo(C, y - thick / 2 + bend * 2, C + half, y - thick / 2);
        band.lineTo(C + half, y + thick / 2);
        band.quadTo(C, y + thick / 2 + bend * 2, C - half, y + thick / 2);
        band.closePath();
        g.setPaint(new GradientPaint(0, (float) (y - thick / 2 + bend), light, 0, (float) (y + thick / 2 + bend),
                dark));
        g.fill(band);
        g.setColor(outline);
        g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(band);
        g.setColor(new Color(255, 255, 255, 90));
        g.setStroke(new BasicStroke(2.5f));
        GeneralPath shine = new GeneralPath();
        shine.moveTo(C - half + 10, y - thick / 2 + 7);
        shine.quadTo(C, y - thick / 2 + bend * 2 + 7, C + half - 10, y - thick / 2 + 7);
        g.draw(shine);

        // Letters ride the ribbon's curve.
        Font font = new Font(HEAVY, Font.PLAIN, 34);
        FontRenderContext frc = g.getFontRenderContext();
        double total = font.getStringBounds(text, frc).getWidth() + (text.length() - 1) * 2;
        double x = C - total / 2;
        for (int i = 0; i < text.length(); i++) {
            String ch = String.valueOf(text.charAt(i));
            double w = font.getStringBounds(ch, frc).getWidth();
            double mid = x + w / 2;
            double u = (mid - (C - half)) / (2 * half);                // 0..1 along the ribbon
            double cy = y + bend * 2 * 2 * u * (1 - u) * 1.0;          // quadratic curve offset
            double slope = (bend * 2 * 2 * (1 - 2 * u)) / (2 * half);
            AffineTransform at = new AffineTransform();
            at.translate(mid, cy + 12);
            at.rotate(Math.atan(slope));
            GlyphVector gv = font.createGlyphVector(frc, ch);
            Shape glyph = at.createTransformedShape(
                    AffineTransform.getTranslateInstance(-w / 2, 0).createTransformedShape(gv.getOutline()));
            g.setColor(outline);
            g.setStroke(new BasicStroke(8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(glyph);
            g.setColor(Color.WHITE);
            g.fill(glyph);
            x += w + 2;
        }
    }

    /** Letters around the band, spaced by their own widths plus {@code spacing} pixels. */
    static void arcText(Graphics2D g, String text, double radius, double centreAngle, double spacing, boolean top,
                        int size) {
        Font font = new Font(SERIF, Font.BOLD, size);
        FontRenderContext frc = g.getFontRenderContext();
        int n = text.length();
        double[] widths = new double[n];
        double total = spacing * (n - 1);
        for (int i = 0; i < n; i++) {
            widths[i] = font.createGlyphVector(frc, String.valueOf(text.charAt(i))).getLogicalBounds().getWidth();
            total += widths[i];
        }
        double along = -total / 2;
        for (int i = 0; i < n; i++) {
            String ch = String.valueOf(text.charAt(i));
            double w = widths[i];
            double offset = (along + w / 2) / radius;
            along += w + spacing;
            double a = top ? centreAngle + offset : centreAngle - offset;
            GlyphVector gv = font.createGlyphVector(frc, ch);
            AffineTransform at = new AffineTransform();
            at.translate(C + Math.cos(a) * radius, C + Math.sin(a) * radius);
            at.rotate(top ? a + Math.PI / 2 : a - Math.PI / 2);
            at.translate(-w / 2, size * 0.36);
            Shape glyph = at.createTransformedShape(gv.getOutline());
            g.setColor(new Color(0, 0, 0, 120));
            g.fill(AffineTransform.getTranslateInstance(1.5, 2.5).createTransformedShape(glyph));
            g.setPaint(new GradientPaint(0, (float) (C - radius - 20), new Color(0xFFF3B8), 0,
                    (float) (C + radius + 20), new Color(0xE3A02A)));
            g.fill(glyph);
        }
    }

    // ---- Effect sprites (white, tinted in game) -------------------------------------------------

    static BufferedImage rays() {
        BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = setup(img);
        g.setColor(Color.WHITE);
        int n = 14;
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            double spread = (i % 2 == 0 ? 0.11 : 0.06);
            GeneralPath p = new GeneralPath();
            p.moveTo(C, C);
            p.lineTo(C + Math.cos(a - spread) * 260, C + Math.sin(a - spread) * 260);
            p.lineTo(C + Math.cos(a + spread) * 260, C + Math.sin(a + spread) * 260);
            p.closePath();
            g.fill(p);
        }
        mask(g, new float[]{0f, 0.25f, 1f}, new Color[]{new Color(255, 255, 255, 255),
                new Color(255, 255, 255, 200), new Color(255, 255, 255, 0)});
        g.dispose();
        return img;
    }

    static BufferedImage glow() {
        BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = setup(img);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(C, C), 255, new float[]{0f, 0.25f, 0.6f, 1f},
                new Color[]{new Color(255, 255, 255, 255), new Color(255, 255, 255, 170),
                        new Color(255, 255, 255, 45), new Color(255, 255, 255, 0)}));
        g.fill(circle(256));
        g.dispose();
        return img;
    }

    static BufferedImage ring() {
        BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = setup(img);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(C, C), 255,
                new float[]{0f, 0.72f, 0.86f, 0.93f, 1f},
                new Color[]{new Color(255, 255, 255, 0), new Color(255, 255, 255, 0),
                        new Color(255, 255, 255, 255), new Color(255, 255, 255, 90), new Color(255, 255, 255, 0)}));
        g.fill(circle(256));
        g.dispose();
        return img;
    }

    static BufferedImage spark() {
        BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = setup(img);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(C, C), 200, new float[]{0f, 1f},
                new Color[]{new Color(255, 255, 255, 140), new Color(255, 255, 255, 0)}));
        g.fill(circle(200));
        g.setColor(Color.WHITE);
        g.fill(starShape(C, C, 250, 46));
        g.dispose();
        return img;
    }

    // ---- Helpers --------------------------------------------------------------------------------

    static Graphics2D setup(BufferedImage img) {
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        return g;
    }

    static Ellipse2D circle(double r) {
        return new Ellipse2D.Double(C - r, C - r, r * 2, r * 2);
    }

    static void fillCircle(Graphics2D g, double r, java.awt.Paint paint) {
        g.setPaint(paint);
        g.fill(circle(r));
    }

    static void ring(Graphics2D g, double outer, double inner, java.awt.Paint paint) {
        Area a = new Area(circle(outer));
        a.subtract(new Area(circle(inner)));
        g.setPaint(paint);
        g.fill(a);
    }

    static RadialGradientPaint radial(float unused, float[] stops, Color[] colours, double r) {
        return new RadialGradientPaint(new Point2D.Double(C - r * 0.25, C - r * 0.3), (float) (r * 1.25), stops,
                colours, MultipleGradientPaint.CycleMethod.NO_CYCLE);
    }

    static void softRays(Graphics2D g, Color colour, int n, double length) {
        g.setColor(colour);
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n + 0.13;
            GeneralPath p = new GeneralPath();
            p.moveTo(C, C - 10);
            p.lineTo(C + Math.cos(a - 0.09) * length * 1.3, C - 10 + Math.sin(a - 0.09) * length * 1.3);
            p.lineTo(C + Math.cos(a + 0.09) * length * 1.3, C - 10 + Math.sin(a + 0.09) * length * 1.3);
            p.closePath();
            g.fill(p);
        }
    }

    static Shape centred(Graphics2D g, String text, Font font, double cx, double cy) {
        GlyphVector gv = font.createGlyphVector(g.getFontRenderContext(), text);
        Shape outline = gv.getOutline();
        var b = outline.getBounds2D();
        return AffineTransform.getTranslateInstance(cx - b.getCenterX(), cy - b.getCenterY())
                .createTransformedShape(outline);
    }

    static void star(Graphics2D g, double x, double y, double r) {
        g.setColor(new Color(0xFFE08A));
        g.fill(starShape(x, y, r, r * 0.32));
    }

    static void sparkle(Graphics2D g, double x, double y, double r) {
        g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), (float) (r * 2.2), new float[]{0f, 1f},
                new Color[]{new Color(255, 255, 255, 160), new Color(255, 255, 255, 0)}));
        g.fill(new Ellipse2D.Double(x - r * 2.2, y - r * 2.2, r * 4.4, r * 4.4));
        g.setColor(Color.WHITE);
        g.fill(starShape(x, y, r * 1.6, r * 0.28));
    }

    static Shape starShape(double x, double y, double outer, double inner) {
        GeneralPath p = new GeneralPath();
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4 - Math.PI / 2;
            double r = i % 2 == 0 ? outer : inner;
            if (i == 0) p.moveTo(x + Math.cos(a) * r, y + Math.sin(a) * r);
            else p.lineTo(x + Math.cos(a) * r, y + Math.sin(a) * r);
        }
        p.closePath();
        return p;
    }

    /** Multiplies what's drawn by a radial alpha mask. */
    static void mask(Graphics2D g, float[] stops, Color[] colours) {
        g.setComposite(AlphaComposite.DstIn);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(C, C), (float) C, stops, colours));
        g.fillRect(0, 0, S, S);
        g.setComposite(AlphaComposite.SrcOver);
    }

    static void save(BufferedImage big, int size, File file) throws IOException {
        BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        // Halve in steps so thin lines stay smooth.
        BufferedImage step = big;
        while (step.getWidth() / 2 >= size) {
            BufferedImage half = new BufferedImage(step.getWidth() / 2, step.getHeight() / 2,
                    BufferedImage.TYPE_INT_ARGB);
            Graphics2D h = half.createGraphics();
            h.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            h.drawImage(step, 0, 0, half.getWidth(), half.getHeight(), null);
            h.dispose();
            step = half;
        }
        g.drawImage(step, 0, 0, size, size, null);
        g.dispose();
        ImageIO.write(out, "png", file);
        // Smooth (linear) filtering in game, since the coin is drawn at many sizes.
        java.nio.file.Files.writeString(new File(file.getPath() + ".mcmeta").toPath(),
                "{\n  \"texture\": {\n    \"blur\": true,\n    \"clamp\": true\n  }\n}\n");
    }

    static String pick(String wanted, String fallback) {
        for (String name : java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()) {
            if (name.equalsIgnoreCase(wanted)) return wanted;
        }
        return fallback;
    }
}
