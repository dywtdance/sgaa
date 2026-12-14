package org.sgaa.system.service;

import java.io.File;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.lang.management.RuntimeMXBean;
import java.lang.management.ThreadMXBean;
import java.sql.Connection;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

import javax.sql.DataSource;

import org.sgaa.SgaaApplication;
import org.sgaa.notify.service.MailService;
import org.sgaa.system.dto.MonitorDto;
import org.sgaa.system.rule.MonitorRules;
import org.springframework.boot.system.ApplicationHome;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.GlobalMemory;
import oshi.hardware.HardwareAbstractionLayer;
import oshi.hardware.VirtualMemory;
import oshi.software.os.OSFileStore;
import oshi.software.os.OSProcess;
import oshi.software.os.OperatingSystem;

/**
 * 服务监控（页面 ServerMonitor）：服务器整机用 OSHI 读取，后端进程用 JDK 自带的管理接口（Micrometer 的 JVM 指标也读这些），
 * MySQL、Redis 当场探测一次。
 *
 * <p>每次调用约 0.5 秒（采样 CPU 使用率），同一时刻只采一份，多人同时打开也不会叠加。OSHI 的 SystemInfo 只建一个反复用，
 * 这是 OSHI 推荐的用法；OSHI 加载本地库失败（极少见）时只缺服务器这一块，其余照常显示。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MonitorService {

    /** CPU 使用率的采样时长。 */
    private static final long CPU_SAMPLE_MS = 500;
    private static final int DB_VALID_TIMEOUT_SECONDS = 2;

    private final DataSource dataSource;
    private final StringRedisTemplate redis;
    private final MailService mailService;
    private final Environment environment;
    private final Clock clock;

    private SystemInfo systemInfo;
    private String systemInfoError;

    public synchronized MonitorDto.Snapshot snapshot() {
        LocalDateTime now = LocalDateTime.now(clock);
        SystemInfo si = systemInfo();
        MonitorDto.Server server = null;
        List<MonitorDto.Disk> disks = List.of();
        long rss = -1;
        String serverError = systemInfoError;
        if (si != null) {
            try {
                server = server(si);
                disks = disks(si.getOperatingSystem());
                OperatingSystem os = si.getOperatingSystem();
                OSProcess self = os.getProcess(os.getProcessId());
                rss = self == null ? -1 : self.getResidentSetSize();
            } catch (RuntimeException e) {
                log.warn("读取服务器信息失败", e);
                serverError = "读取服务器信息失败：" + e.getClass().getSimpleName();
            }
        }
        return new MonitorDto.Snapshot(now, server, serverError, process(rss), disks, pool(),
                List.of(mysql(), redis(), mail()));
    }

    // ---------------------------------------------------------------- 服务器

    private SystemInfo systemInfo() {
        if (systemInfo == null && systemInfoError == null) {
            try {
                systemInfo = new SystemInfo();
            } catch (LinkageError | RuntimeException e) {
                log.error("OSHI 初始化失败，服务监控不显示服务器信息", e);
                systemInfoError = "服务器信息不可用：" + e.getClass().getSimpleName();
            }
        }
        return systemInfo;
    }

    private static MonitorDto.Server server(SystemInfo si) {
        HardwareAbstractionLayer hal = si.getHardware();
        CentralProcessor cpu = hal.getProcessor();
        double[] load = cpu.getSystemLoadAverage(3);
        GlobalMemory memory = hal.getMemory();
        VirtualMemory swap = memory.getVirtualMemory();
        OperatingSystem os = si.getOperatingSystem();
        return new MonitorDto.Server(
                os.getFamily() + " " + os.getVersionInfo(),
                cpu.getProcessorIdentifier().getName().trim(),
                cpu.getLogicalProcessorCount(),
                cpu.getPhysicalProcessorCount(),
                MonitorRules.ratio(cpu.getSystemCpuLoad(CPU_SAMPLE_MS)),
                MonitorRules.load(load[0]), MonitorRules.load(load[1]), MonitorRules.load(load[2]),
                memory.getTotal(), memory.getTotal() - memory.getAvailable(),
                swap.getSwapTotal(), swap.getSwapUsed(),
                os.getSystemUptime());
    }

    private static List<MonitorDto.Disk> disks(OperatingSystem os) {
        List<MonitorRules.Mount> mounts = new ArrayList<>();
        for (OSFileStore fs : os.getFileSystem().getFileStores(true)) {
            mounts.add(new MonitorRules.Mount(fs.getMount(), fs.getType(), fs.getVolume(), fs.getTotalSpace(),
                    fs.getFreeSpace(), fs.getUsableSpace()));
        }
        return MonitorRules.realDisks(mounts).stream()
                .map(m -> new MonitorDto.Disk(m.mount(), m.type(), m.total(), MonitorRules.used(m), m.usable(),
                        MonitorRules.ratio(MonitorRules.diskUsage(m))))
                .toList();
    }

    // ---------------------------------------------------------------- 后端进程

    private MonitorDto.Process process(long rss) {
        RuntimeMXBean runtime = ManagementFactory.getRuntimeMXBean();
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        MemoryUsage nonHeap = ManagementFactory.getMemoryMXBean().getNonHeapMemoryUsage();
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        long gcCount = 0;
        long gcTime = 0;
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            gcCount += Math.max(0, gc.getCollectionCount());
            gcTime += Math.max(0, gc.getCollectionTime());
        }
        double processCpu = -1;
        if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
            processCpu = MonitorRules.ratio(os.getProcessCpuLoad());
        }
        File jar = jarFile();
        return new MonitorDto.Process(
                ProcessHandle.current().pid(),
                SgaaApplication.class.getPackage().getImplementationVersion(),
                jar == null ? null : jar.getName(),
                jar == null ? null : toLocal(jar.lastModified()),
                Arrays.asList(environment.getActiveProfiles()),
                System.getProperty("java.version"),
                runtime.getVmName(),
                toLocal(runtime.getStartTime()),
                runtime.getUptime() / 1000,
                processCpu,
                rss,
                heap.getUsed(), heap.getCommitted(), heap.getMax(), nonHeap.getUsed(),
                threads.getThreadCount(), threads.getPeakThreadCount(), threads.getDaemonThreadCount(),
                ManagementFactory.getClassLoadingMXBean().getLoadedClassCount(),
                gcCount, gcTime);
    }

    /** 以 jar 运行时返回 jar 文件；本机从 IDE 启动时没有 jar，返回 null。 */
    private static File jarFile() {
        File source = new ApplicationHome(SgaaApplication.class).getSource();
        return source != null && source.isFile() && source.getName().endsWith(".jar") ? source : null;
    }

    private LocalDateTime toLocal(long epochMillis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), clock.getZone());
    }

    // ---------------------------------------------------------------- 依赖的服务

    private MonitorDto.Pool pool() {
        try {
            if (dataSource.isWrapperFor(HikariDataSource.class)) {
                HikariDataSource hikari = dataSource.unwrap(HikariDataSource.class);
                HikariPoolMXBean pool = hikari.getHikariPoolMXBean();
                if (pool != null) {
                    return new MonitorDto.Pool(pool.getActiveConnections(), pool.getIdleConnections(),
                            pool.getTotalConnections(), hikari.getMaximumPoolSize(), pool.getThreadsAwaitingConnection());
                }
            }
        } catch (java.sql.SQLException e) {
            log.debug("读取连接池状态失败", e);
        }
        return null;
    }

    private MonitorDto.Dependency mysql() {
        long start = System.nanoTime();
        try (Connection c = dataSource.getConnection()) {
            boolean valid = c.isValid(DB_VALID_TIMEOUT_SECONDS);
            String version = c.getMetaData().getDatabaseProductVersion();
            return new MonitorDto.Dependency("MySQL", valid ? "up" : "down", "版本 " + version, elapsedMs(start));
        } catch (Exception e) {
            log.warn("服务监控：MySQL 连接失败 {}", e.getClass().getSimpleName());
            return new MonitorDto.Dependency("MySQL", "down", "连接失败：" + e.getClass().getSimpleName(), null);
        }
    }

    private MonitorDto.Dependency redis() {
        long start = System.nanoTime();
        try {
            Properties info = redis.execute((RedisCallback<Properties>) (RedisConnection c) -> {
                c.ping();
                return c.serverCommands().info();
            });
            long ms = elapsedMs(start);
            String detail = info == null ? "" : "版本 " + info.getProperty("redis_version", "?") + " · 已用内存 "
                    + info.getProperty("used_memory_human", "?") + " · 客户端 " + info.getProperty("connected_clients", "?");
            return new MonitorDto.Dependency("Redis", "up", detail, ms);
        } catch (Exception e) {
            log.warn("服务监控：Redis 连接失败 {}", e.getClass().getSimpleName());
            return new MonitorDto.Dependency("Redis", "down", "连接失败：" + e.getClass().getSimpleName(), null);
        }
    }

    /** 邮件只看配没配，不去连 SMTP：频繁登录邮箱可能被服务商限制。 */
    private MonitorDto.Dependency mail() {
        return mailService.configuredHost()
                .map(host -> new MonitorDto.Dependency("邮件（SMTP）", "up", "已配置 " + host, null))
                .orElseGet(() -> new MonitorDto.Dependency("邮件（SMTP）", "warn", "未配置：申请认证时发不出邮箱验证码", null));
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
