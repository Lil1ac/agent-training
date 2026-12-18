package com.agent.training.resource.nativeflow;

import com.agent.training.common.auth.RequestIdentity;
import com.agent.training.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 临时提取自用正文，不创建知识库或文件记录。确认后按既有输入协议保存，评测不重复做 OCR。 */
@RestController
@RequiredArgsConstructor
public class PracticeDocumentController {
    private final NativeDocumentReader reader;
    private final Set<UUID> active = ConcurrentHashMap.newKeySet();

    public record Extraction(String format, int pages, String text) {}

    @PostMapping("/api/knowledge/student/extract-text")
    public Extraction extract(@RequestParam("file") MultipartFile file) {
        UUID user = RequestIdentity.current().self(null);
        String name = file.getOriginalFilename();
        if (name == null || name.isBlank() || file.isEmpty() || file.getSize() > 10 * 1024 * 1024)
            throw new BusinessException(400,"请上传非空文件，每份不超过 10 MB");
        String format = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (!reader.extensions().contains(format))
            throw new BusinessException(400, "当前支持 " + String.join("、",reader.extensions()));
        if (!active.add(user)) throw new BusinessException(429,"有一份文件正在识别，请等待完成");
        try {
            var parsed = reader.parse(UUID.randomUUID().toString(), "input." + format, file.getBytes());
            var text = parsed.path("originalText").asText("");
            if (text.isBlank()) throw new BusinessException(400,"没有识别到可读文字");
            return new Extraction(format, parsed.path("pageCount").asInt(1), text);
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException(400,invalid.getMessage());
        } catch (IOException invalid) {
            throw new BusinessException(400,"无法读取文件，请检查后重新选择");
        } finally {
            active.remove(user);
        }
    }
}
