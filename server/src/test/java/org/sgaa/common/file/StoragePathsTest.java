package org.sgaa.common.file;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class StoragePathsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 8);

    @Test
    void newPathLayout() {
        String path = StoragePaths.newPath("photo", "image/jpeg", DAY);
        assertTrue(path.matches("photo/2026/12/[0-9a-f]{32}\\.jpg"), path);
        assertTrue(StoragePaths.isSafe(path));
        assertNotEquals(path, StoragePaths.newPath("photo", "image/jpeg", DAY), "每次随机");
        assertTrue(StoragePaths.newPath("article_cover", "image/png; charset=binary", DAY).endsWith(".png"));
    }

    @Test
    void onlyImagesAccepted() {
        assertEquals(Optional.of("webp"), StoragePaths.imageExtension("IMAGE/WEBP"));
        assertEquals(Optional.empty(), StoragePaths.imageExtension("image/svg+xml"), "SVG 可含脚本，不接受");
        assertEquals(Optional.empty(), StoragePaths.imageExtension("text/html"));
        assertEquals(Optional.empty(), StoragePaths.imageExtension(null));
        assertThrows(IllegalArgumentException.class, () -> StoragePaths.newPath("photo", "application/pdf", DAY));
        assertThrows(IllegalArgumentException.class, () -> StoragePaths.newPath("../etc", "image/png", DAY));
        assertThrows(IllegalArgumentException.class, () -> StoragePaths.newPath(null, "image/png", DAY));
    }

    @Test
    void safePathRejectsTraversalAndOddCharacters() {
        assertTrue(StoragePaths.isSafe("photo/2026/12/a.jpg"));
        assertFalse(StoragePaths.isSafe("photo/../../etc/passwd"));
        assertFalse(StoragePaths.isSafe("/photo/2026/a.jpg"));
        assertFalse(StoragePaths.isSafe("photo\\2026\\a.jpg"));
        assertFalse(StoragePaths.isSafe("photo/2026/中文.jpg"));
        assertFalse(StoragePaths.isSafe("photo/2026/.hidden"));
        assertFalse(StoragePaths.isSafe("Photo/2026/a.jpg"));
        assertFalse(StoragePaths.isSafe("photo"));
        assertFalse(StoragePaths.isSafe(null));
    }
}
