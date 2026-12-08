package org.sgaa.common.file;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalFileStorageTest {

    @TempDir
    Path root;

    private LocalFileStorage storage(String prefix) {
        return new LocalFileStorage(new StorageProperties("local", new StorageProperties.Local(root.toString(), prefix), null));
    }

    @Test
    void storeReadDelete() throws Exception {
        LocalFileStorage storage = storage("/uploads/");
        String path = StoragePaths.newPath("photo", "image/png", LocalDate.of(2026, 12, 8));
        byte[] bytes = "png-bytes".getBytes(StandardCharsets.UTF_8);

        storage.store(path, new ByteArrayInputStream(bytes), bytes.length, "image/png");

        Path file = root.resolve(path);
        assertArrayEquals(bytes, Files.readAllBytes(file));
        assertEquals("/uploads/" + path, storage.publicUrl(path), "前缀末尾的斜杠会被去掉");
        assertEquals("local", storage.type());
        try (var files = Files.list(file.getParent())) {
            assertEquals(1, files.count(), "临时文件已清理");
        }

        storage.delete(path);
        assertFalse(Files.exists(file));
        storage.delete(path);
    }

    @Test
    void rejectsPathsOutsideRoot() {
        LocalFileStorage storage = storage("/uploads");
        assertThrows(IllegalArgumentException.class,
                () -> storage.store("photo/../../evil.jpg", new ByteArrayInputStream(new byte[0]), 0, "image/jpeg"));
        assertThrows(IllegalArgumentException.class, () -> storage.publicUrl("../x.jpg"));
        assertThrows(IllegalArgumentException.class, () -> storage.delete("/etc/passwd"));
    }
}
