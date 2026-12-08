package org.sgaa.common.file;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 存储路径规则：{@code <用途>/<年>/<月>/<随机名>.<扩展名>}，例如 {@code photo/2026/12/3f2a….jpg}。
 *
 * <ul>
 *   <li>文件名用随机 UUID，不用原始文件名，避免中文、空格、重名和猜测。</li>
 *   <li>扩展名由服务端按内容类型决定，不信任上传时的文件名。</li>
 *   <li>一期只接受图片：jpg、png、webp、gif。</li>
 * </ul>
 */
public final class StoragePaths {

    private static final Map<String, String> IMAGE_EXTENSIONS = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp",
            "image/gif", "gif");

    /** 用途与 upload_file.biz_type 一致。 */
    private static final Pattern BIZ_TYPE = Pattern.compile("^[a-z][a-z0-9_]{1,31}$");

    /** 合法存储路径：小写用途目录 + 若干段由字母数字点横线下划线组成的目录或文件名，不含 .. 和反斜杠。 */
    private static final Pattern SAFE_PATH = Pattern.compile("^[a-z][a-z0-9_]{1,31}(/[A-Za-z0-9_-][A-Za-z0-9._-]{0,127}){1,6}$");

    private StoragePaths() {
    }

    /** 内容类型对应的扩展名；不支持的类型返回空。 */
    public static Optional<String> imageExtension(String contentType) {
        if (contentType == null) {
            return Optional.empty();
        }
        String type = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return Optional.ofNullable(IMAGE_EXTENSIONS.get(type));
    }

    /**
     * 生成新的存储路径。
     *
     * @throws IllegalArgumentException 用途或内容类型不合法
     */
    public static String newPath(String bizType, String contentType, LocalDate date) {
        if (bizType == null || !BIZ_TYPE.matcher(bizType).matches()) {
            throw new IllegalArgumentException("非法的文件用途：" + bizType);
        }
        String ext = imageExtension(contentType)
                .orElseThrow(() -> new IllegalArgumentException("不支持的文件类型：" + contentType));
        String name = UUID.randomUUID().toString().replace("-", "");
        return String.format("%s/%04d/%02d/%s.%s", bizType, date.getYear(), date.getMonthValue(), name, ext);
    }

    /** 路径是否合法：用于读写文件前和替换富文本图片地址时的检查，防止目录穿越。 */
    public static boolean isSafe(String path) {
        return path != null && !path.contains("..") && SAFE_PATH.matcher(path).matches();
    }
}
