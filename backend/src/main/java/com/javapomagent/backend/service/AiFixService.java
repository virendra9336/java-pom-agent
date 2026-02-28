package com.javapomagent.backend.service;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AiFixService {

    private final ChatModel chatClient;

    @Autowired
    public AiFixService(ChatModel chatClient) {
        this.chatClient = chatClient;
    }

    public boolean fixError(String projectPath, String buildLog) {
        // Limit build log size to prevent context window overflow
        String truncatedLog = buildLog.length() > 20000 ? buildLog.substring(0, 20000) + "\n... [Logs Truncated]"
                : buildLog;

        String systemPrompt = """
                You are a senior Java Build Engineer and Maven Expert.
                Analyze the provided Maven build log which contains compilation errors or dependency issues.
                **CONTEXT**: Validate if this is a **Multi-Module Project** based on the logs and file paths.

                YOUR GOAL: Fix the build failure by modifying the relevant file(s).

                **STRATEGY**: precise, surgical edits. DO NOT rewrite the entire file.

                RULES:
                1. Identify the specific file(s) causing the error.
                2. If the error is "missing version", provide a compatible stable version.
                3. If the error is "duplicate declaration", remove the duplicate.
                4. **COMPILATION FIXES (Add Dependency if missing)**:
                   - `package lombok...` -> `org.projectlombok:lombok:1.18.30` (scope: provided).
                   - `package org.springframework.web...` -> `org.springframework.boot:spring-boot-starter-web`.
                   - `package com.fasterxml.jackson...` -> `com.fasterxml.jackson.core:jackson-databind`.
                   - `javax.validation` or `jakarta.validation` -> `org.springframework.boot:spring-boot-starter-validation`.
                   - `package com.google.common...` -> `com.google.guava:guava:33.0.0-jre`.
                   - `package org.apache.commons.lang3...` -> `org.apache.commons:commons-lang3`.
                   - `package dev.langchain4j...` -> `dev.langchain4j:langchain4j-spring-boot-starter:0.35.0` OR `dev.langchain4j:langchain4j:0.35.0` (Use version 0.35.0).
                5. **PLUGIN FIXES**:
                   - `Execution repackage of goal...failed: Unable to find main class` -> Add `<configuration><skip>true</skip></configuration>` to the `spring-boot-maven-plugin`. This is MANDATORY if you cannot determine the main class.
                   - If `spring-boot-maven-plugin` is not found in the file context, assume it is inherited from `spring-boot-starter-parent` and DO NOT try to add it blindly unless you are sure.
                6. **POM EDITING**:
                   - **NEVER REMOVE THE `<parent>` TAG**.
                   - **XML STRUCTURE SAFETY**: Ensure `<plugins>` are INSIDE `<build>`, and `<dependencies>` are inside `<project>`. DO NOT create invalid XML hierarchies.
                   - Ensure valid XML syntax.
                7. **FALLBACK**:
                   - If you cannot find a specific fix, suggest commenting out the failing plugin or dependency to unblock the build.
                   - If `spring-boot-maven-plugin` is missing from the file, you can try to add the configuration to the `<build><plugins>` section like this:
                     ```xml
                     <plugin>
                         <groupId>org.springframework.boot</groupId>
                         <artifactId>spring-boot-maven-plugin</artifactId>
                         <configuration>
                             <skip>true</skip>
                         </configuration>
                     </plugin>
                     ```
                8. **JAVA SOURCE FIXES**:
                   - If the error is `cannot find symbol` or `package does not exist` AND you have added the dependency, the issue might be a wrong import.
                   - **YOU ARE ALLOWED TO FIX JAVA FILES**.
                   - Spring Boot 3+ (and 4+) uses `jakarta.*` instead of `javax.*` packages. ALWAYS change `import javax.validation...` to `import jakarta.validation...` if you see javax validation failures. NEVER change jakarta back to javax.
                   - For Spring Cloud upgrades (Spring Boot 3+), `@EnableEurekaClient` is no longer needed. Remove `import org.springframework.cloud.netflix.eureka.EnableEurekaClient;` and the `@EnableEurekaClient` annotation.
                   - Example: `import dev.langchain4j.model.chat.ChatModel;` -> `import dev.langchain4j.model.chat.ChatLanguageModel;` (if version changed).

                RESPONSE FORMAT (STRICT SEARCH/REPLACE):
                For each edit, use EXACTLY this format:

                FILE: /path/to/file
                SEARCH_BLOCK
                (Original content to be replaced - MUST BE UNIQUE AND EXACT MATCH)
                (Include enough context lines such as methods above/below to ensure uniqueness)
                (DO NOT USE generic tokens like `}` or `return null;` alone - they match the wrong place!)
                END_BLOCK
                REPLACE_BLOCK
                (New content)
                END_BLOCK

                EXAMPLE:
                FILE: /src/main/App.java
                SEARCH_BLOCK
                    public void oldMethod() {
                        return;
                    }
                }
                END_BLOCK
                REPLACE_BLOCK
                    public void newMethod() {
                        // fixed logic
                    }
                }
                END_BLOCK

                FILE: <absolute_or_relative_path_to_file>
                SEARCH_BLOCK
                <exact_lines_from_original_file_to_replace>
                REPLACE_BLOCK
                <new_lines_to_insert_instead>
                END_BLOCK

                (Repeat for each edit. NO OTHER TEXT.)
                NOTE: The SEARCH_BLOCK must match the file content EXACTLY (whitespaces/newlines). copy-paste from provided context.
                """;

        // Extract context with SMART POM discovery
        String fileContext = extractFileContext(truncatedLog, projectPath);

        String response = "";
        try {
            Prompt prompt = new Prompt(
                    new UserMessage(systemPrompt + "\n\nBUILD LOG:\n" + truncatedLog + "\n\n" + fileContext));
            var chatResponse = chatClient.call(prompt);
            var output = chatResponse.getResult().getOutput();
            try {
                response = (String) output.getClass().getMethod("getContent").invoke(output);
            } catch (Exception ex) {
                try {
                    response = (String) output.getClass().getMethod("getText").invoke(output);
                } catch (Exception ex2) {
                    response = output.toString();
                }
            }
        } catch (Exception e) {
            System.err.println("AI Call Failed: " + e.getMessage());
            return false;
        }

        System.out.println("AI Fix Response generated:\n" + response);

        boolean anyFixApplied = false;

        if (response.contains("FILE:")) {
            String[] parts = response.split("FILE:");
            for (int i = 1; i < parts.length; i++) {
                String block = parts[i];
                try {
                    // Quick parse check
                    int searchIdx = block.indexOf("SEARCH_BLOCK");
                    int searchEndIdx = block.indexOf("END_BLOCK", searchIdx);
                    int replaceIdx = block.indexOf("REPLACE_BLOCK", searchEndIdx);
                    int endIdx = block.indexOf("END_BLOCK", replaceIdx);

                    if (searchIdx != -1 && searchEndIdx != -1 && replaceIdx != -1 && endIdx != -1) {
                        String filePath = block.substring(0, searchIdx).trim();
                        String searchContent = block.substring(searchIdx + "SEARCH_BLOCK".length(), searchEndIdx)
                                .trim();
                        String replaceContent = block.substring(replaceIdx + "REPLACE_BLOCK".length(), endIdx).trim();

                        // Clean up markdown code blocks if present
                        searchContent = removeCodeFences(searchContent);
                        replaceContent = removeCodeFences(replaceContent);

                        // Path Resolution
                        String cleanedFilePath = filePath.replace("\\", "/");
                        Path fullPath;
                        try {
                            fullPath = Path.of(cleanedFilePath);
                            if (!fullPath.isAbsolute()) {
                                fullPath = Path.of(projectPath, cleanedFilePath);
                            }
                        } catch (Exception e) {
                            fullPath = Path.of(projectPath, cleanedFilePath);
                        }
                        fullPath = fullPath.normalize();

                        if (Files.exists(fullPath) || fullPath.startsWith(projectPath)) {
                            System.out.println("Applying AI fix to: " + fullPath);
                            String fileContent = Files.readString(fullPath);

                            // Try exact replace first
                            if (fileContent.contains(searchContent)) {
                                String newContent = fileContent.replace(searchContent, replaceContent);
                                Files.writeString(fullPath, newContent);
                                anyFixApplied = true;
                                System.out.println("Applied Exact Replacement to " + fullPath);
                            } else {
                                // Fuzzy Match Strategy:
                                // 1. Remove all whitespace from both file and search block
                                // 2. If it matches, we know the text exists but with different formatting
                                // 3. Use regex to find the block ignoring whitespace differences

                                // Split by whitespace and join with \s* (zero or more spaces)
                                // This handles <tag> vs <tag > and newlines
                                String[] tokens = searchContent.trim().split("\\s+");
                                StringBuilder regexBuilder = new StringBuilder();
                                for (int k = 0; k < tokens.length; k++) {
                                    regexBuilder.append(Pattern.quote(tokens[k]));
                                    if (k < tokens.length - 1) {
                                        regexBuilder.append("\\s*");
                                    }
                                }

                                Pattern p = Pattern.compile(regexBuilder.toString(),
                                        Pattern.DOTALL | Pattern.MULTILINE);
                                Matcher m = p.matcher(fileContent);

                                if (m.find()) {
                                    String newContent = m.replaceFirst(Matcher.quoteReplacement(replaceContent));
                                    Files.writeString(fullPath, newContent);
                                    anyFixApplied = true;
                                    System.out.println("Applied Fuzzy Replacement to " + fullPath);
                                } else {
                                    System.err.println("SEARCH_BLOCK NOT FOUND (Fuzzy failed) in " + fullPath);
                                    System.err.println("Search Block:\n" + searchContent);
                                }
                            }
                        } else {
                            System.err.println("File not found or outside project: " + fullPath);
                        }
                    }
                } catch (Exception e) {
                    System.err.println("Error processing block " + i + ": " + e.getMessage());
                    e.printStackTrace();
                }
            }
        } else {
            System.err.println("AI Response did not match expected format.");
        }

        return anyFixApplied;
    }

    private String removeCodeFences(String content) {
        if (content.startsWith("```")) {
            int firstNewLine = content.indexOf("\n");
            if (firstNewLine != -1) {
                content = content.substring(firstNewLine + 1);
            }
        }
        if (content.endsWith("```")) {
            content = content.substring(0, content.length() - 3);
        }
        return content;
    }

    private String extractFileContext(String buildLog, String projectPath) {
        System.out.println("DEBUG: Extracting file context from build log (length: " + buildLog.length() + ")");
        StringBuilder context = new StringBuilder();
        // Regex to find likely file paths in the log.
        // Captures absolute paths ending in .xml or .java
        Pattern pattern = Pattern.compile("(/[\\w\\-./]+\\.(?:xml|java))");
        Matcher matcher = pattern.matcher(buildLog);

        Set<String> processedFiles = new HashSet<>();
        int fileCount = 0;

        // ALWAYS try to include the root pom.xml first
        Path rootPom = Path.of(projectPath, "pom.xml");
        if (Files.exists(rootPom)) {
            try {
                System.out.println("DEBUG: Forcing inclusion of root POM: " + rootPom);
                readFileAndAppend(rootPom, context);
                processedFiles.add(rootPom.toString());
                processedFiles.add(rootPom.toAbsolutePath().toString());
                fileCount++;
            } catch (Exception e) {
                System.err.println("Failed to read root POM: " + e.getMessage());
            }
        }

        while (matcher.find()) {
            String filePath = matcher.group(1);
            if (processedFiles.contains(filePath))
                continue;
            if (fileCount >= 5)
                break;

            try {
                Path path = Path.of(filePath);
                if (Files.exists(path) && Files.isRegularFile(path)) {
                    System.out.println("DEBUG: Found file in log: " + filePath);
                    readFileAndAppend(path, context);
                    processedFiles.add(filePath);
                    fileCount++;

                    // SMART CONTEXT: If it's a Java file, find its POM
                    if (filePath.endsWith(".java")) {
                        Path pomPath = findNearestPom(path);
                        if (pomPath != null && !processedFiles.contains(pomPath.toString())) {
                            System.out.println("DEBUG: Found POM for java file: " + pomPath);
                            readFileAndAppend(pomPath, context);
                            processedFiles.add(pomPath.toString());
                            fileCount++;
                        }
                    }
                } else {
                    System.out.println("DEBUG: File from log does not exist or not a file: " + filePath);
                }
            } catch (Exception e) {
                System.out.println("DEBUG: Error processing path: " + filePath + " - " + e.getMessage());
            }
        }

        // Secondary Scan for Java Compilation Errors (e.g. [ERROR]
        // /path/to/File.java:[line,col])
        Pattern javaErrorPattern = Pattern.compile("\\[ERROR\\]\\s+(/[^:]+\\.java):\\[");
        Matcher javaMatcher = javaErrorPattern.matcher(buildLog);
        while (javaMatcher.find() && fileCount < 10) {
            String javaPath = javaMatcher.group(1);
            if (!processedFiles.contains(javaPath)) {
                try {
                    Path path = Path.of(javaPath);
                    if (Files.exists(path)) {
                        System.out.println("DEBUG: Found failing Java source: " + javaPath);
                        readFileAndAppend(path, context);
                        processedFiles.add(javaPath);
                        fileCount++;
                    }
                } catch (Exception e) {
                    System.err.println("Error reading failing java file: " + e.getMessage());
                }
            }
        }

        return context.toString();
    }

    private Path findNearestPom(Path javaFile) {
        Path current = javaFile.getParent();
        while (current != null) {
            Path pom = current.resolve("pom.xml");
            if (Files.exists(pom)) {
                return pom;
            }
            current = current.getParent();
            // Don't go too far up (security/performance)
            if (current != null && current.getNameCount() < 2)
                break;
        }
        return null;
    }

    private void readFileAndAppend(Path path, StringBuilder context) throws IOException {
        System.out.println("DEBUG: Reading content of: " + path);
        String content = Files.readString(path);
        if (content.length() > 20000) {
            content = content.substring(0, 20000) + "\n... (truncated)";
        }
        context.append("\n\nFILE_CONTENT: ").append(path.toString()).append("\n");
        context.append("```\n").append(content).append("\n```\n");
    }
}
