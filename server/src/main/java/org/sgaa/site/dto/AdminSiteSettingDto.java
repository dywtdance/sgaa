package org.sgaa.site.dto;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 后台站点设置与品牌页内容的请求与响应（site.controller.AdminSiteSettingController）。 */
public final class AdminSiteSettingDto {

    private AdminSiteSettingDto() {
    }

    /** 与 admin/src/api/images.ts 的 UploadedImage 一致，供 ImageUpload 组件直接回显。 */
    public record ImageView(long id, String url, String thumbUrl, int width, int height, long sizeBytes,
            String mimeType) {
    }

    public record ProfileView(String siteName, String slogan, String intro, String secretaryEmail,
            Long wechatQrFileId, ImageView wechatQrImage, String reviewEtaText, boolean showStats) {
    }

    public record ProfileRequest(
            @NotBlank(message = "请填写网站名称") String siteName,
            @NotBlank(message = "请填写校友会口号") String slogan,
            @NotBlank(message = "请填写一句话简介") String intro,
            String secretaryEmail,
            Long wechatQrFileId,
            String reviewEtaText,
            // 用包装类型 + @NotNull：漏传时报错，而不是按 false 静默关闭统计展示
            @NotNull(message = "请选择是否展示统计数据") Boolean showStats) {
    }

    public record BannerView(boolean enabled, String style, int autoplaySeconds, String headlinePrefix,
            Long bannerFileId, ImageView bannerImage) {
    }

    public record BannerRequest(
            @NotNull(message = "请选择是否启用首页轮播") Boolean enabled,
            @NotBlank(message = "请选择轮播样式") String style,
            @NotNull(message = "请填写轮播间隔") Integer autoplaySeconds,
            String headlinePrefix,
            Long bannerFileId) {
    }

    public record OrgItem(String name, String desc) {
    }

    public record MilestoneItem(String year, String text) {
    }

    public record AboutView(String mission, List<OrgItem> orgStructure, List<MilestoneItem> milestones) {
    }

    public record AboutRequest(String mission, List<OrgItem> orgStructure, List<MilestoneItem> milestones) {
    }

    public record JoinView(List<String> conditions, List<String> steps, List<String> benefits) {
    }

    public record JoinRequest(List<String> conditions, List<String> steps, List<String> benefits) {
    }

    public record ChapterItem(String name, String contact) {
    }

    public record ContactView(List<ChapterItem> chapters) {
    }

    public record ContactRequest(List<ChapterItem> chapters) {
    }

    /** 页脚备案信息：ICP 备案号与公安联网备案号（psb），均可留空，留空时前台不显示对应一行。 */
    public record IcpView(String icpNumber, String icpLink, String psbNumber, String psbLink) {
    }

    /** psbNumber、psbLink 为 null 表示保留原值：管理后台补上这两个输入框之前，保存 ICP 备案号不会清掉公安备案号。 */
    public record IcpRequest(String icpNumber, String icpLink, String psbNumber, String psbLink) {
    }

    public record AllSettingsView(ProfileView profile, BannerView banner, AboutView about, JoinView join,
            ContactView contact, IcpView icp) {
    }
}
