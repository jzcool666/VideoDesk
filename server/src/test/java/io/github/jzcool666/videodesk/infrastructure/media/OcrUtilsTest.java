// 模拟 OCR 工具打印诊断信息或执行失败，检查哪些输出可以进入证据文字，哪些应作为故障处理。
package io.github.jzcool666.videodesk.infrastructure.media;


import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class OcrUtilsTest {
    @TempDir Path temporary;

    private Path command(int exit) throws Exception {
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        Path script = temporary.resolve(windows ? "ocr.cmd" : "ocr.sh");
        Files.writeString(script, windows
                ? "@echo off\r\necho EVIDENCE\r\necho DIAGNOSTIC 1>&2\r\nexit /b " + exit + "\r\n"
                : "#!/bin/sh\necho EVIDENCE\necho DIAGNOSTIC >&2\nexit " + exit + "\n");
        if (!windows && !script.toFile().setExecutable(true)) throw new IllegalStateException("Cannot create test command");
        return script;
    }

    @Test void diagnosticsNeverBecomeEvidence() throws Exception {
        Path image = Files.writeString(temporary.resolve("frame.png"), "test input");
        assertEquals("EVIDENCE", new OcrUtils(command(0).toString()).recognize(image.toFile()));
    }

    @Test void failingProcessCannotReturnPartialEvidence() throws Exception {
        Path image = Files.writeString(temporary.resolve("frame.png"), "test input");
        OcrUtils ocr = new OcrUtils(command(1).toString());
        assertThrows(IllegalStateException.class, () -> ocr.recognize(image.toFile()));
    }
}
