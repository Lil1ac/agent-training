package com.agent.training.dify.knowledge;
import com.agent.training.dify.entity.StudentDataset;
import com.agent.training.dify.entity.StudentDatasetDocument;
import com.dify.infra.app.knowledge.dataset.dto.Dataset;
import com.dify.infra.app.knowledge.document.dto.Document;
import io.github.linpeilie.Converter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
/** 通过 MapStruct-Plus 保留原 API 契约，公开编号来自平台记录。 */
@Component
@RequiredArgsConstructor
public class KnowledgeDocumentViewMapper {
    private final Converter converter;
    public Dataset toDataset(StudentDataset row) { return converter.convert(row, Dataset.class); }
    public Document toDocument(StudentDatasetDocument row) { return converter.convert(row, Document.class); }
}
