package org.sgaa.auth.captcha;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.random.RandomGenerator;

/**
 * 把验证码画成 SVG。纯函数，单元测试见 CaptchaSvgTest。
 *
 * <p>不用字体、不用 AWT：服务器是精简的 Debian，没有字体时 Java 画图会报错。
 * 字符用内置的折线笔画画出（10×16 的网格），每个字符随机缩放、旋转、偏移，每个笔画点再加抖动，
 * 上面叠加干扰曲线和噪点。输出里没有 {@code <text>}，不能直接从 SVG 源码读出验证码。
 */
public final class CaptchaSvg {

    public static final int WIDTH = 120;
    public static final int HEIGHT = 40;

    /** 字符表与 {@link CaptchaCodes#ALPHABET} 一致。每个字符由若干折线组成，折线之间用 | 分隔，点为“x,y”。 */
    static final Map<Character, double[][][]> GLYPHS = new HashMap<>();

    private static final String[] INK = {"#1f3a5f", "#7a2e2e", "#2f5d3a", "#4a3b7a", "#6b4f1d", "#333333"};
    private static final String[] NOISE = {"#8aa1b8", "#b89a8a", "#9ab89a", "#a59ac0", "#b8ad8a"};

    static {
        glyph('2', "1,4 2,2 4,1 6,1 8,2 9,4 8,7 1,15 9,15");
        glyph('3', "1,2 3,1 7,1 9,3 8,6 5,8|5,8 8,10 9,13 7,15 3,15 1,14");
        glyph('4', "7,15 7,1 1,11 9,11");
        glyph('5', "9,1 2,1 1,7 5,6 8,7 9,10 8,14 5,15 1,14");
        glyph('6', "8,2 6,1 4,1 2,3 1,7 1,12 3,15 7,15 9,12 8,9 5,8 2,9 1,11");
        glyph('7', "1,1 9,1 4,15");
        glyph('8', "5,8 2,6 2,3 4,1 6,1 8,3 8,6 5,8 1,11 2,14 4,15 6,15 8,14 9,11 5,8");
        glyph('9', "9,7 7,8 4,8 2,6 1,4 3,1 7,1 9,3 9,9 8,13 6,15 3,15 1,13");
        glyph('A', "1,15 5,1 9,15|2.5,10 7.5,10");
        glyph('C', "9,3 7,1 4,1 2,3 1,6 1,10 2,13 4,15 7,15 9,13");
        glyph('E', "9,1 1,1 1,15 9,15|1,8 7,8");
        glyph('F', "9,1 1,1 1,15|1,8 7,8");
        glyph('H', "1,1 1,15|9,1 9,15|1,8 9,8");
        glyph('K', "1,1 1,15|9,1 1,10|4,7 9,15");
        glyph('M', "1,15 1,1 5,10 9,1 9,15");
        glyph('N', "1,15 1,1 9,15 9,1");
        glyph('P', "1,15 1,1 7,1 9,3 9,6 7,8 1,8");
        glyph('R', "1,15 1,1 7,1 9,3 9,6 7,8 1,8|5,8 9,15");
        glyph('T', "1,1 9,1|5,1 5,15");
        glyph('U', "1,1 1,12 3,15 7,15 9,12 9,1");
        glyph('W', "1,1 3,15 5,6 7,15 9,1");
        glyph('X', "1,1 9,15|9,1 1,15");
        glyph('Y', "1,1 5,8 9,1|5,8 5,15");
    }

    private CaptchaSvg() {
    }

    public static String render(String code, RandomGenerator random) {
        StringBuilder svg = new StringBuilder(4096);
        svg.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(WIDTH)
                .append("\" height=\"").append(HEIGHT)
                .append("\" viewBox=\"0 0 ").append(WIDTH).append(' ').append(HEIGHT).append("\">");
        svg.append("<rect width=\"100%\" height=\"100%\" fill=\"#f4f1ea\"/>");
        for (int i = 0; i < 2; i++) {
            noiseCurve(svg, random);
        }
        double pad = 8;
        double cell = (WIDTH - 2 * pad) / code.length();
        for (int i = 0; i < code.length(); i++) {
            double[][][] strokes = GLYPHS.get(code.charAt(i));
            if (strokes == null) {
                throw new IllegalArgumentException("验证码包含不支持的字符");
            }
            double cx = pad + cell * (i + 0.5) + between(random, -2, 2);
            double cy = HEIGHT / 2.0 + between(random, -2, 2);
            double scale = between(random, 1.45, 1.75);
            double angle = between(random, -0.35, 0.35);
            String color = INK[random.nextInt(INK.length)];
            double width = between(random, 2.2, 2.8);
            svg.append("<path fill=\"none\" stroke=\"").append(color).append("\" stroke-width=\"").append(fmt(width))
                    .append("\" stroke-linecap=\"round\" stroke-linejoin=\"round\" d=\"");
            for (double[][] stroke : strokes) {
                for (int p = 0; p < stroke.length; p++) {
                    double x = (stroke[p][0] - 5) * scale + between(random, -0.6, 0.6);
                    double y = (stroke[p][1] - 8) * scale + between(random, -0.6, 0.6);
                    double rx = x * Math.cos(angle) - y * Math.sin(angle) + cx;
                    double ry = x * Math.sin(angle) + y * Math.cos(angle) + cy;
                    svg.append(p == 0 ? 'M' : 'L').append(fmt(rx)).append(' ').append(fmt(ry)).append(' ');
                }
            }
            svg.setLength(svg.length() - 1);
            svg.append("\"/>");
        }
        for (int i = 0; i < 2; i++) {
            noiseCurve(svg, random);
        }
        for (int i = 0; i < 24; i++) {
            svg.append("<circle cx=\"").append(fmt(between(random, 0, WIDTH)))
                    .append("\" cy=\"").append(fmt(between(random, 0, HEIGHT)))
                    .append("\" r=\"").append(fmt(between(random, 0.8, 1.5)))
                    .append("\" fill=\"").append(NOISE[random.nextInt(NOISE.length)]).append("\"/>");
        }
        svg.append("</svg>");
        return svg.toString();
    }

    private static void noiseCurve(StringBuilder svg, RandomGenerator random) {
        svg.append("<path fill=\"none\" stroke=\"").append(NOISE[random.nextInt(NOISE.length)])
                .append("\" stroke-width=\"").append(fmt(between(random, 1.0, 1.6)))
                .append("\" d=\"M").append(fmt(between(random, 0, 15))).append(' ').append(fmt(between(random, 5, 35)))
                .append(" C").append(fmt(between(random, 25, 55))).append(' ').append(fmt(between(random, 0, 40)))
                .append(' ').append(fmt(between(random, 65, 95))).append(' ').append(fmt(between(random, 0, 40)))
                .append(' ').append(fmt(between(random, 105, 120))).append(' ').append(fmt(between(random, 5, 35)))
                .append("\"/>");
    }

    private static double between(RandomGenerator random, double min, double max) {
        return min + random.nextDouble() * (max - min);
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT, "%.1f", v);
    }

    private static void glyph(char c, String spec) {
        String[] strokes = spec.split("\\|");
        double[][][] parsed = new double[strokes.length][][];
        for (int s = 0; s < strokes.length; s++) {
            String[] points = strokes[s].trim().split(" ");
            parsed[s] = new double[points.length][];
            for (int p = 0; p < points.length; p++) {
                String[] xy = points[p].split(",");
                parsed[s][p] = new double[] {Double.parseDouble(xy[0]), Double.parseDouble(xy[1])};
            }
        }
        GLYPHS.put(c, parsed);
    }
}
