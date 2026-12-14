package org.sgaa.auth.captcha;

/**
 * 一道拼图滑块题。尺寸与坐标都是逻辑像素（CSS 像素），图片按 2 倍像素绘制。
 *
 * @param captchaId   提交拖动结果时传回
 * @param background  带缺口的背景，JPEG 的 data URL
 * @param piece       拼块，PNG 的 data URL（形状以外透明）
 * @param width       背景宽
 * @param height      背景高
 * @param pieceSize   拼块外框边长
 * @param pieceY      拼块外框的纵坐标；拼块只能左右拖，纵向位置固定
 * @param expiresIn   有效秒数
 */
public record CaptchaResponse(String captchaId, String background, String piece, int width, int height, int pieceSize,
        int pieceY, long expiresIn) {
}
