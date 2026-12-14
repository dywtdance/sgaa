package org.sgaa.auth.captcha;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.random.RandomGenerator;

/**
 * 拼图滑块的图片：随机画一张背景，在随机位置抠出一个拼块，背景上留下缺口。
 *
 * <p>不用外部图片素材，背景完全由程序生成（渐变天空、几层起伏的山、半透明圆斑、细碎杂点），没有版权问题，
 * 每次都不一样。坐标一律是“逻辑像素”（前端 CSS 像素），图片按 {@link #SCALE} 倍绘制，高分屏上也清晰。
 * 只用 Java2D 画图形、不画文字，服务器不需要装字体。
 */
final class SliderPuzzle {

    /** 背景逻辑宽高。 */
    static final int WIDTH = 320;
    static final int HEIGHT = 160;
    /** 拼块外框边长（含上、右两个凸起）。 */
    static final int PIECE = 56;
    /** 图片按 2 倍像素绘制。 */
    static final int SCALE = 2;
    /** 缺口离边的最小距离。 */
    private static final int MARGIN = 8;
    /** 缺口横坐标的范围：不放在最左边一块（拼块起始位置），免得不拖也能蒙对。 */
    static final int MIN_X = PIECE + MARGIN;
    static final int MAX_X = WIDTH - PIECE - MARGIN;
    static final int MIN_Y = MARGIN;
    static final int MAX_Y = HEIGHT - PIECE - MARGIN;

    /**
     * @param background 带缺口的背景，{@code WIDTH*SCALE × HEIGHT*SCALE}，不透明
     * @param piece      拼块，{@code PIECE*SCALE} 见方，形状以外透明
     * @param x          缺口外框左上角横坐标（逻辑像素），即正确答案
     * @param y          缺口外框左上角纵坐标（逻辑像素），前端据此摆放拼块
     */
    record Puzzle(BufferedImage background, BufferedImage piece, int x, int y) {
    }

    private SliderPuzzle() {
    }

    static Puzzle generate(RandomGenerator random) {
        int x = MIN_X + random.nextInt(MAX_X - MIN_X + 1);
        int y = MIN_Y + random.nextInt(MAX_Y - MIN_Y + 1);
        BufferedImage scene = scene(random);
        BufferedImage piece = cut(scene, x, y);
        punch(scene, x, y);
        return new Puzzle(scene, piece, x, y);
    }

    /**
     * 拼块形状，外框 56×56：主体是 (4,14) 起 40×40 的圆角方块，上边、右边各凸出一个半径 8 的圆，左边凹进一个半圆。
     * 形状不对称，不容易被当作普通方块匹配。
     *
     * @param ox 外框左上角（逻辑像素）
     * @param s  缩放倍数
     */
    static Shape pieceShape(double ox, double oy, double s) {
        Area a = new Area(new RoundRectangle2D.Double((ox + 4) * s, (oy + 14) * s, 40 * s, 40 * s, 8 * s, 8 * s));
        a.add(new Area(new Ellipse2D.Double((ox + 16) * s, (oy + 6) * s, 16 * s, 16 * s)));
        a.add(new Area(new Ellipse2D.Double((ox + 36) * s, (oy + 26) * s, 16 * s, 16 * s)));
        a.subtract(new Area(new Ellipse2D.Double((ox - 3) * s, (oy + 27) * s, 14 * s, 14 * s)));
        return a;
    }

    private static BufferedImage scene(RandomGenerator r) {
        int w = WIDTH * SCALE;
        int h = HEIGHT * SCALE;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = smooth(img.createGraphics());
        float hue = r.nextFloat();

        // 天空：上浅下深的渐变
        Color top = Color.getHSBColor(hue, 0.18f + 0.2f * r.nextFloat(), 0.95f);
        Color bottom = Color.getHSBColor(shift(hue, 0.06f), 0.35f + 0.2f * r.nextFloat(), 0.78f);
        g.setPaint(new GradientPaint(0, 0, top, 0, h, bottom));
        g.fillRect(0, 0, w, h);

        // 半透明圆斑
        for (int i = 0; i < 7; i++) {
            float d = (20 + r.nextFloat() * 60) * SCALE;
            g.setColor(withAlpha(Color.getHSBColor(shift(hue, (r.nextFloat() - 0.5f) * 0.3f),
                    0.25f + 0.4f * r.nextFloat(), 0.7f + 0.3f * r.nextFloat()), 50 + r.nextInt(90)));
            g.fill(new Ellipse2D.Float(r.nextFloat() * w - d / 2, r.nextFloat() * h * 0.7f - d / 2, d, d));
        }

        // 三层山，由远及近越来越深
        for (int layer = 0; layer < 3; layer++) {
            float base = h * (0.42f + 0.17f * layer);
            Path2D.Float hill = new Path2D.Float();
            hill.moveTo(0, h);
            hill.lineTo(0, base + (r.nextFloat() - 0.5f) * 30 * SCALE);
            int segments = 3 + r.nextInt(3);
            float step = (float) w / segments;
            for (int i = 1; i <= segments; i++) {
                float cx = step * (i - 0.5f);
                float cy = base + (r.nextFloat() - 0.6f) * 70 * SCALE;
                float ex = step * i;
                float ey = base + (r.nextFloat() - 0.5f) * 30 * SCALE;
                hill.quadTo(cx, cy, ex, ey);
            }
            hill.lineTo(w, h);
            hill.closePath();
            g.setColor(Color.getHSBColor(shift(hue, 0.1f + 0.05f * layer), 0.3f + 0.12f * layer,
                    0.68f - 0.14f * layer));
            g.fill(hill);
        }

        // 细碎杂点和短线：让缺口边缘不那么容易被简单的边缘检测找到
        for (int i = 0; i < 260; i++) {
            g.setColor(withAlpha(r.nextBoolean() ? Color.WHITE : Color.BLACK, 18 + r.nextInt(30)));
            float px = r.nextFloat() * w;
            float py = r.nextFloat() * h;
            if (r.nextInt(4) == 0) {
                g.setStroke(new BasicStroke(SCALE));
                g.drawLine((int) px, (int) py, (int) (px + (r.nextFloat() - 0.5f) * 16 * SCALE),
                        (int) (py + (r.nextFloat() - 0.5f) * 16 * SCALE));
            } else {
                float d = (1 + r.nextFloat() * 2.5f) * SCALE;
                g.fill(new Ellipse2D.Float(px, py, d, d));
            }
        }
        g.dispose();
        return img;
    }

    /** 从背景里抠出拼块：先用抗锯齿画出形状作蒙版，再按蒙版贴上背景，边缘平滑；最后描一圈浅色边。 */
    private static BufferedImage cut(BufferedImage scene, int x, int y) {
        int size = PIECE * SCALE;
        BufferedImage piece = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = smooth(piece.createGraphics());
        Shape shape = pieceShape(0, 0, SCALE);
        g.setColor(Color.WHITE);
        g.fill(shape);
        g.setComposite(AlphaComposite.SrcIn);
        g.drawImage(scene, -x * SCALE, -y * SCALE, null);
        g.setComposite(AlphaComposite.SrcOver);
        g.setStroke(new BasicStroke(1.5f * SCALE));
        g.setColor(withAlpha(Color.WHITE, 230));
        g.draw(shape);
        g.dispose();
        return piece;
    }

    /** 在背景上留下缺口：压暗并描边。 */
    private static void punch(BufferedImage scene, int x, int y) {
        Graphics2D g = smooth(scene.createGraphics());
        Shape hole = pieceShape(x, y, SCALE);
        g.setColor(withAlpha(Color.BLACK, 125));
        g.fill(hole);
        g.setStroke(new BasicStroke(1.5f * SCALE));
        g.setColor(withAlpha(Color.WHITE, 170));
        g.draw(hole);
        g.dispose();
    }

    private static Graphics2D smooth(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        return g;
    }

    private static float shift(float hue, float delta) {
        float h = (hue + delta) % 1f;
        return h < 0 ? h + 1 : h;
    }

    private static Color withAlpha(Color c, int alpha) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), alpha);
    }
}
