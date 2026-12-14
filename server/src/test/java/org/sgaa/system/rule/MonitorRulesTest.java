package org.sgaa.system.rule;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.sgaa.system.rule.MonitorRules.Mount;

class MonitorRulesTest {

    private static final long GB = 1L << 30;

    @Test
    void bindMountsOfTheSameDiskAreListedOnce() {
        List<Mount> mounts = List.of(
                new Mount("/srv/sgaa/uploads", "ext4", "/dev/vda1", 50 * GB, 30 * GB, 28 * GB),
                new Mount("/", "ext4", "/dev/vda1", 50 * GB, 30 * GB, 28 * GB),
                new Mount("/tmp", "ext4", "/dev/vda1", 50 * GB, 30 * GB, 28 * GB),
                new Mount("/data", "xfs", "/dev/vdb", 100 * GB, 90 * GB, 90 * GB),
                new Mount("/run", "tmpfs", "tmpfs", GB, GB, GB),
                new Mount("/var/lib/docker/overlay2/abc/merged", "overlay", "overlay", 50 * GB, 30 * GB, 28 * GB),
                new Mount("/boot/efi", "vfat", "/dev/vda15", 0, 0, 0));

        List<Mount> disks = MonitorRules.realDisks(mounts);

        assertEquals(List.of("/", "/data"), disks.stream().map(Mount::mount).toList());
    }

    @Test
    void mountsWithoutAVolumeNameAreKeptSeparately() {
        List<Mount> disks = MonitorRules.realDisks(List.of(
                new Mount("C:\\", "NTFS", "", 500 * GB, 200 * GB, 200 * GB),
                new Mount("D:\\", "NTFS", null, 1000 * GB, 800 * GB, 800 * GB)));
        assertEquals(2, disks.size());
    }

    @Test
    void usageMatchesDf() {
        // 总量 100、剩余 30（其中 5 是 root 保留）、普通进程可用 25：已用 70，Use% = 70 / 95
        Mount m = new Mount("/", "ext4", "/dev/vda1", 100, 30, 25);
        assertEquals(70, MonitorRules.used(m));
        assertEquals(70.0 / 95, MonitorRules.diskUsage(m), 1e-9);
        // 普通进程已无可用空间：100%
        assertEquals(1.0, MonitorRules.diskUsage(new Mount("/", "ext4", "/dev/vda1", 100, 5, 0)), 1e-9);
        assertEquals(0, MonitorRules.diskUsage(new Mount("/", "ext4", "/dev/vda1", 0, 0, 0)));
    }

    @Test
    void ratiosAndLoadsAreRoundedAndUnknownIsMinusOne() {
        assertEquals(0.123, MonitorRules.ratio(0.12345));
        assertEquals(1.0, MonitorRules.ratio(1.2));
        assertEquals(-1, MonitorRules.ratio(-0.5));
        assertEquals(-1, MonitorRules.ratio(Double.NaN));
        assertEquals(1.23, MonitorRules.load(1.234));
        assertEquals(-1, MonitorRules.load(-1));
    }
}
