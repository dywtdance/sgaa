package org.sgaa.auth.captcha;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * 拼图滑块的拖动结果。
 *
 * @param captchaId 题目编号
 * @param x         松手时拼块外框的横坐标（逻辑像素）
 * @param track     拖动轨迹，每点 {@code [从按下起的毫秒数, 横坐标]}（auth.rule.SliderCaptchaRules）
 */
public record CaptchaCheckRequest(
        @NotBlank(message = "请刷新验证") String captchaId,
        @NotNull(message = "请拖动滑块完成验证") Integer x,
        @NotNull(message = "请拖动滑块完成验证") int[][] track) {
}
