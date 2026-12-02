package com.xiaozhanke.questforge.service.storage;

import com.xiaozhanke.questforge.exception.InvalidOperationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.Resource;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/**
 * {@link LocalFileStorage} 分片存储与路径穿越防护测试
 *
 * @author xiaozhanke
 */
class LocalFileStorageTest {

    @TempDir
    Path tempDir;

    private LocalFileStorage storage;

    @BeforeEach
    void setUp() {
        storage = new LocalFileStorage(tempDir);
    }

    @Test
    void 按年月分片写入并支持读取与删除() throws Exception {
        byte[] content = "quest-forge-pdf-content".getBytes(StandardCharsets.UTF_8);
        String storageKey = storage.put(new ByteArrayInputStream(content), "2026-shanghai-bio.pdf");

        assertThat(storageKey).matches("^\\d{4}/\\d{2}/[0-9a-f\\-]+\\.pdf$");
        Path storedPath = tempDir.resolve(storageKey);
        assertThat(Files.exists(storedPath)).isTrue();

        Resource resource = storage.get(storageKey);
        assertThat(resource.exists()).isTrue();
        assertThat(resource.getContentAsByteArray()).isEqualTo(content);

        storage.delete(storageKey);
        assertThat(Files.exists(storedPath)).isFalse();
    }

    @Test
    void 拦截所有路径穿越与非法路径访问() {
        ByteArrayInputStream emptyStream = new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8));

        assertThatExceptionOfType(InvalidOperationException.class)
                .isThrownBy(() -> storage.put(emptyStream, "../escape.pdf"));
        assertThatExceptionOfType(InvalidOperationException.class)
                .isThrownBy(() -> storage.put(emptyStream, "  "));
        assertThatExceptionOfType(InvalidOperationException.class)
                .isThrownBy(() -> storage.get("../etc/passwd"));
        assertThatExceptionOfType(InvalidOperationException.class)
                .isThrownBy(() -> storage.get("2026/11/../../outside.txt"));
        assertThatExceptionOfType(InvalidOperationException.class)
                .isThrownBy(() -> storage.get("/etc/passwd"));
        assertThatExceptionOfType(InvalidOperationException.class)
                .isThrownBy(() -> storage.delete("../outside.txt"));
    }

}
