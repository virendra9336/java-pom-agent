package com.javapomagent.backend.service;

import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

@Service
public class RagService {

    private final SimpleVectorStore vectorStore;

    public RagService(EmbeddingModel embeddingModel) {
        this.vectorStore = SimpleVectorStore.builder(embeddingModel).build();
    }

    public void indexProject(String projectPath) {
        List<Document> documents = new ArrayList<>();
        try (Stream<Path> paths = Files.walk(Path.of(projectPath))) {
            paths.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".java") || p.toString().endsWith(".xml")
                            || p.toString().endsWith(".yml") || p.toString().endsWith(".properties"))
                    .forEach(p -> {
                        try {
                            String content = Files.readString(p, StandardCharsets.UTF_8);
                            Document doc = new Document(content);
                            doc.getMetadata().put("file_name", p.getFileName().toString());
                            doc.getMetadata().put("absolute_path", p.toAbsolutePath().toString());
                            documents.add(doc);
                        } catch (IOException e) {
                            // Log error
                            System.err.println("Error reading file: " + p + " - " + e.getMessage());
                        }
                    });
        } catch (IOException e) {
            throw new RuntimeException("Error walking project directory", e);
        }

        TokenTextSplitter splitter = new TokenTextSplitter();
        List<Document> splitDocs = splitter.apply(documents);
        vectorStore.add(splitDocs);
    }

    public List<Document> search(String query) {
        return vectorStore.similaritySearch(query);
    }
}
