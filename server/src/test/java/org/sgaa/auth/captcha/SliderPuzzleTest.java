package org.sgaa.auth.captcha;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.util.Random;

import org.junit.jupiter.api.Test;

class SliderPuzzleTest {

    @Test
    void imagesHaveTheAdvertisedSizeAndTheGapStaysInRange() {
        Random random = new Random(20261214L);
        for (int i = 0; i < 50; i++) {
            SliderPuzzle.Puzzle p = SliderPuzzle.generate(random);
            assertEquals(SliderPuzzle.WIDTH * SliderPuzzle.SCALE, p.background().getWidth());
            assertEquals(SliderPuzzle.HEIGHT * SliderPuzzle.SCALE, p.background().getHeight());
            assertEquals(SliderPuzzle.PIECE * SliderPuzzle.SCALE, p.piece().getWidth());
            assertEquals(SliderPuzzle.PIECE * SliderPuzzle.SCALE, p.piece().getHeight());
            assertTrue(p.x() >= SliderPuzzle.MIN_X && p.x() <= SliderPuzzle.MAX_X, "x=" + p.x());
            assertTrue(p.y() >= SliderPuzzle.MIN_Y && p.y() <= SliderPuzzle.MAX_Y, "y=" + p.y());
            assertTrue(p.x() > SliderPuzzle.PIECE, "缺口不与拼块的起始位置重叠，不拖动蒙不对");
        }
    }

    @Test
    void pieceIsOpaqueInsideTheShapeAndTransparentOutside() {
        SliderPuzzle.Puzzle p = SliderPuzzle.generate(new Random(7));
        int s = SliderPuzzle.SCALE;
        Shape shape = SliderPuzzle.pieceShape(0, 0, s);
        // 主体正中，一定在形状内
        assertEquals(255, alpha(p.piece(), 24 * s, 34 * s));
        // 左上角、左下角在形状外
        assertEquals(0, alpha(p.piece(), 1, 1));
        assertEquals(0, alpha(p.piece(), 1, SliderPuzzle.PIECE * s - 2));
        assertTrue(shape.contains(24 * s, 34 * s));
    }

    @Test
    void gapIsDarkerThanTheSameSpotOnThePiece() {
        SliderPuzzle.Puzzle p = SliderPuzzle.generate(new Random(11));
        int s = SliderPuzzle.SCALE;
        int cx = 24 * s;
        int cy = 34 * s;
        int inGap = luminance(p.background().getRGB(p.x() * s + cx, p.y() * s + cy));
        int onPiece = luminance(p.piece().getRGB(cx, cy));
        assertTrue(inGap * 10 < onPiece * 7, "缺口压暗到原来的七成以下：gap=" + inGap + " piece=" + onPiece);
    }

    @Test
    void encodesAsDataUrls() {
        SliderPuzzle.Puzzle p = SliderPuzzle.generate(new Random(3));
        String bg = CaptchaService.dataUrl(p.background(), "jpeg");
        String piece = CaptchaService.dataUrl(p.piece(), "png");
        assertTrue(bg.startsWith("data:image/jpeg;base64,/9j/"), "JPEG 文件头");
        assertTrue(piece.startsWith("data:image/png;base64,iVBORw0KGgo"), "PNG 文件头");
        assertTrue(bg.length() < 60_000, "背景不超过约 45KB：" + bg.length());
    }

    private static int alpha(BufferedImage img, int x, int y) {
        return img.getRGB(x, y) >>> 24;
    }

    private static int luminance(int rgb) {
        int r = (rgb >> 16) & 0xff;
        int g = (rgb >> 8) & 0xff;
        int b = rgb & 0xff;
        return (r * 299 + g * 587 + b * 114) / 1000;
    }
}
