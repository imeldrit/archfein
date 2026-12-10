import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.GeneralPath;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/**
 * Draws the Archfein logo: the High Class Archfiend Helmet as an isometric pixel block (black and grey, a skull
 * face, crimson ribbons). Run from the project folder: {@code java tools/LogoArt.java}
 */
public class LogoArt {
    static final int S = 512;
    static final double CX = 256, CY = 262, L = 172;
    // Screen directions of the cube's three edges.
    static final double[] A = {0.866 * L, 0.5 * L};   // right-down
    static final double[] B = {-0.866 * L, 0.5 * L};  // left-down
    static final double[] D = {0, L};                 // down

    static final String[] TOP = {
            "KKDKRPRK",
            "KDKRPRKD",
            "DKRPRKDK",
            "KRPRKKKD",
            "RPRKDKKK",
            "PRKKKDKR",
            "RKDKKKRP",
            "KKKDKRPR"};
    static final String[] LEFT = {
            "KKRPKKKK",
            "KRPRKDKK",
            "WGKKKKGW",
            "WWGKKGWW",
            "KDKKKKDK",
            "KKGWWGKK",
            "KKKWWKKK",
            "DKKKKKKD"};
    static final String[] RIGHT = {
            "RPRKKDKK",
            "KRPRKKKD",
            "KKRPRKKK",
            "DKKRPRKK",
            "KKKKRPRK",
            "KDKKKRPR",
            "KKKDKKRP",
            "KKKKKKKR"};

    public static void main(String[] args) throws IOException {
        BufferedImage img = new BufferedImage(S, S, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);

        // Crimson aura.
        g.setPaint(new RadialGradientPaint(new Point2D.Double(CX, CY), 250, new float[]{0f, 0.55f, 1f},
                new Color[]{new Color(224, 36, 58, 150), new Color(160, 10, 30, 60), new Color(80, 0, 10, 0)}));
        g.fillRect(0, 0, S, S);

        double[] o = {CX, CY - L};                                    // back corner of the top face
        face(g, TOP, o, A, B, 1.0);                                   // top
        face(g, LEFT, add(o, B), A, D, 0.78);                         // front-left
        face(g, RIGHT, add(add(o, A), B), neg(B), D, 0.58);           // front-right

        // Outline and the bright front edge.
        g.setStroke(new BasicStroke(7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(0x08070A));
        GeneralPath hull = new GeneralPath();
        move(hull, o);
        line(hull, add(o, A));
        line(hull, add(add(o, A), D));
        line(hull, add(add(add(o, A), B), D));
        line(hull, add(add(o, B), D));
        line(hull, add(o, B));
        hull.closePath();
        g.draw(hull);
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(255, 90, 110, 120));
        GeneralPath edges = new GeneralPath();
        move(edges, add(o, B));
        line(edges, add(add(o, A), B));
        line(edges, add(o, A));
        move(edges, add(add(o, A), B));
        line(edges, add(add(add(o, A), B), D));
        g.draw(edges);
        g.dispose();

        File out = new File("src/main/resources/assets/archfein/icon.png");
        BufferedImage small = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        Graphics2D s = small.createGraphics();
        s.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        s.drawImage(img, 0, 0, 256, 256, null);
        s.dispose();
        ImageIO.write(small, "png", out);
        System.out.println("Wrote " + out.getAbsolutePath());
    }

    /** One 8x8 face: cell (u, v) spans origin + u/8·U + v/8·V. */
    static void face(Graphics2D g, String[] grid, double[] origin, double[] u, double[] v, double light) {
        for (int row = 0; row < 8; row++) {
            for (int col = 0; col < 8; col++) {
                double[] p0 = add(origin, add(scale(u, col / 8.0), scale(v, row / 8.0)));
                GeneralPath cell = new GeneralPath();
                move(cell, p0);
                line(cell, add(p0, scale(u, 1 / 8.0)));
                line(cell, add(p0, add(scale(u, 1 / 8.0), scale(v, 1 / 8.0))));
                line(cell, add(p0, scale(v, 1 / 8.0)));
                cell.closePath();
                Color c = shade(colour(grid[row].charAt(col)), light);
                g.setColor(c);
                g.fill(cell);
                g.setStroke(new BasicStroke(1.2f));
                g.draw(cell);   // hides hairline seams between cells
            }
        }
    }

    static Color colour(char c) {
        return switch (c) {
            case 'K' -> new Color(0x17161C);
            case 'D' -> new Color(0x34333C);
            case 'G' -> new Color(0x76757F);
            case 'W' -> new Color(0xC4C3CE);
            case 'R' -> new Color(0xA3102E);
            case 'P' -> new Color(0xF0345A);
            default -> new Color(0x5C0618);
        };
    }

    static Color shade(Color c, double k) {
        return new Color((int) (c.getRed() * k), (int) (c.getGreen() * k), (int) (c.getBlue() * k));
    }

    static double[] add(double[] a, double[] b) {
        return new double[]{a[0] + b[0], a[1] + b[1]};
    }

    static double[] scale(double[] a, double k) {
        return new double[]{a[0] * k, a[1] * k};
    }

    static double[] neg(double[] a) {
        return scale(a, -1);
    }

    static void move(GeneralPath p, double[] a) {
        p.moveTo(a[0], a[1]);
    }

    static void line(GeneralPath p, double[] a) {
        p.lineTo(a[0], a[1]);
    }
}
