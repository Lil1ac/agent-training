package com.agent.training.resource.knowledge;

import com.agent.training.resource.knowledge.view.Dataset;
import com.agent.training.resource.knowledge.view.Document;
import com.agent.training.resource.entity.StudentDataset;
import com.agent.training.resource.entity.StudentDatasetDocument;
import io.github.linpeilie.Converter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
/** 公开编号来自资料和文档记录，内部行 ID 不暴露给画布。 */
@Component
@RequiredArgsConstructor
public class KnowledgeDocumentViewMapper {
    private final Converter converter;
    public Dataset toDataset(StudentDataset row) { return converter.convert(row, Dataset.class); }
    public Document toDocument(StudentDatasetDocument row) { return converter.convert(row, Document.class); }
}
