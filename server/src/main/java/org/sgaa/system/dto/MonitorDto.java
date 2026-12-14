package org.sgaa.system.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 服务监控（页面 ServerMonitor）的返回体。容量一律是字节，比例是 0–1 的小数，取不到的数值为 -1，时长是秒。
 * 不含环境变量、启动参数、IP 和主机名：这些可能带密钥或暴露服务器位置，排查时到服务器上看。
 */
public final class MonitorDto {

    private MonitorDto() {
    }

    /**
     * @param server       服务器整机；OSHI 读取失败时为 null，见 serverError
     * @param serverError  读取服务器信息失败的原因
     */
    public record Snapshot(LocalDateTime sampledAt, Server server, String serverError, Process process, List<Disk> disks,
            Pool pool, List<Dependency> dependencies) {
    }

    /**
     * @param cpuUsage 最近 0.5 秒的整机 CPU 使用率
     * @param load1    1 分钟平均负载；Windows 上取不到为 -1
     */
    public record Server(String os, String cpuModel, int logicalCores, int physicalCores, double cpuUsage, double load1,
            double load5, double load15, long memoryTotal, long memoryUsed, long swapTotal, long swapUsed,
            long uptime) {
    }

    /**
     * 后端进程（jar）。
     *
     * @param version         jar 的版本号（pom.xml），本机从 IDE 启动时为 null
     * @param jarName         jar 文件名，本机从 IDE 启动时为 null
     * @param deployedAt      jar 文件的修改时间，即最近一次发布的时间
     * @param residentMemory  进程实际占用的物理内存（RSS），对照 systemd 的 MemoryMax
     * @param heapMax         堆上限（-Xmx）
     */
    public record Process(long pid, String version, String jarName, LocalDateTime deployedAt, List<String> profiles,
            String javaVersion, String vmName, LocalDateTime startedAt, long uptime, double cpuUsage,
            long residentMemory, long heapUsed, long heapCommitted, long heapMax, long nonHeapUsed, int threads,
            int peakThreads, int daemonThreads, long loadedClasses, long gcCount, long gcTimeMs) {
    }

    /** @param usage 使用率，与 df 的 Use% 一致 */
    public record Disk(String mount, String type, long total, long used, long available, double usage) {
    }

    /** 数据库连接池（HikariCP）。waiting 是正在排队等连接的线程数，长期大于 0 说明连接不够用。 */
    public record Pool(int active, int idle, int total, int max, int waiting) {
    }

    /**
     * 后端依赖的服务。
     *
     * @param status    up 正常 / warn 可用但需要注意（如邮件未配置）/ down 不可用
     * @param latencyMs 探测耗时，探测失败或不适用时为 null
     */
    public record Dependency(String name, String status, String detail, Long latencyMs) {
    }
}
