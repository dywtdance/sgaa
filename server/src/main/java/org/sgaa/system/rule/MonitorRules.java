package org.sgaa.system.rule;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 服务监控的纯规则：哪些挂载点算真实磁盘、同一块盘只列一次、使用率怎么算。不依赖 Spring 和 OSHI。
 */
public final class MonitorRules {

    /** 内存里的、虚拟的、容器层的文件系统，不是真正的磁盘，不列出。 */
    private static final Set<String> PSEUDO_TYPES = Set.of(
            "tmpfs", "devtmpfs", "ramfs", "overlay", "squashfs", "efivarfs", "proc", "sysfs", "cgroup", "cgroup2",
            "devpts", "mqueue", "debugfs", "tracefs", "securityfs", "pstore", "bpf", "autofs", "nsfs", "fusectl",
            "configfs", "hugetlbfs", "binfmt_misc", "fuse.lxcfs");

    /**
     * 一个挂载点。
     *
     * @param volume 设备名，如 /dev/vda1；同一设备可能挂在多处
     * @param free   剩余空间（含只给 root 用的保留空间）
     * @param usable 普通进程可用的空间
     */
    public record Mount(String mount, String type, String volume, long total, long free, long usable) {
    }

    private MonitorRules() {
    }

    /**
     * 只留真实磁盘，同一设备只列一次（取路径最短的挂载点）。
     *
     * <p>后端由 systemd 加固运行（PrivateTmp、ProtectSystem），它看到的 /tmp、/usr、/etc、上传目录等都是根分区的绑定挂载，
     * 不去重会把同一块盘列好几遍。
     */
    public static List<Mount> realDisks(List<Mount> mounts) {
        Map<String, Mount> byVolume = new LinkedHashMap<>();
        mounts.stream()
                .filter(m -> m.total() > 0 && m.type() != null && !PSEUDO_TYPES.contains(m.type().toLowerCase()))
                .sorted(Comparator.comparingInt((Mount m) -> m.mount().length()).thenComparing(Mount::mount))
                .forEach(m -> byVolume.putIfAbsent(m.volume() == null || m.volume().isBlank() ? m.mount() : m.volume(), m));
        List<Mount> result = new ArrayList<>(byVolume.values());
        result.sort(Comparator.comparing(Mount::mount));
        return result;
    }

    /** 已用空间 = 总量 − 剩余，与 df 的 Used 一致。 */
    public static long used(Mount m) {
        return Math.max(0, m.total() - m.free());
    }

    /**
     * 磁盘使用率，与 df 的 Use% 一致：已用 ÷（已用 + 普通进程可用）。保留空间不算在可用里，所以磁盘“满了”时是 100%。
     */
    public static double diskUsage(Mount m) {
        long used = used(m);
        long denominator = used + Math.max(0, m.usable());
        return denominator == 0 ? 0 : (double) used / denominator;
    }

    /** 比例保留三位小数（前端显示为一位小数的百分比）；负数表示取不到，原样返回 -1。 */
    public static double ratio(double value) {
        if (value < 0 || Double.isNaN(value)) {
            return -1;
        }
        return Math.round(Math.min(1, value) * 1000) / 1000.0;
    }

    /** 系统负载取不到（Windows）时 OSHI 返回负数，统一成 -1。 */
    public static double load(double value) {
        return value < 0 || Double.isNaN(value) ? -1 : Math.round(value * 100) / 100.0;
    }
}
