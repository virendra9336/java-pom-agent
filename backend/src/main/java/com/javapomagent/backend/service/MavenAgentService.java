package com.javapomagent.backend.service;

import org.apache.maven.shared.invoker.*;
import org.springframework.stereotype.Service;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

@Service
public class MavenAgentService {

    public void analyzeAndUpdate(String projectPath, String targetSpringBootVersion) throws MavenInvocationException {
        // Pre-processing: Migrate legacy dependencies
        migrateLegacyDependencies(projectPath);

        InvocationRequest request = new DefaultInvocationRequest();
        request.setPomFile(new File(projectPath + "/pom.xml"));

        // 1. Update Parent Version (Spring Boot)
        // mvn versions:update-parent -DparentVersion=[version]
        if (targetSpringBootVersion != null && !targetSpringBootVersion.isEmpty()) {
            request.setGoals(
                    Collections.singletonList(
                            "versions:update-parent -DparentVersion=" + targetSpringBootVersion + " -B"));
            StringBuilder outputCheck = new StringBuilder();
            request.setOutputHandler(line -> outputCheck.append(line).append(System.lineSeparator()));
            request.setErrorHandler(line -> outputCheck.append(line).append(System.lineSeparator()));
            InvocationResult result = new DefaultInvoker().execute(request);
            if (result.getExitCode() != 0) {
                throw new RuntimeException("Failed to update parent version: " + outputCheck.toString());
            }
        }

        // 2. Update Dependencies to latest releases
        // mvn versions:use-latest-releases
        request.setGoals(Collections.singletonList("versions:use-latest-releases -B"));
        StringBuilder outputDependencies = new StringBuilder();
        request.setOutputHandler(line -> outputDependencies.append(line).append(System.lineSeparator()));
        request.setErrorHandler(line -> outputDependencies.append(line).append(System.lineSeparator()));
        InvocationResult result = new DefaultInvoker().execute(request);
        if (result.getExitCode() != 0) {
            throw new RuntimeException("Failed to update dependencies: " + outputDependencies.toString());
        }

        // 3. Vulnerability Check (Optional - for now just run check)
        // mvn org.owasp:dependency-check-maven:check
        // request.setGoals(Collections.singletonList("org.owasp:dependency-check-maven:check"));
        // new DefaultInvoker().execute(request);
    }

    public void runTests(String projectPath) throws MavenInvocationException {
        InvocationRequest request = new DefaultInvocationRequest();
        request.setPomFile(new File(projectPath + "/pom.xml"));
        request.setGoals(Collections.singletonList("clean test -B"));

        InvocationResult result = new DefaultInvoker().execute(request);
        if (result.getExitCode() != 0) {
            // If tests fail, we might want to use AI to fix them
            // For now, just throw exception
            throw new RuntimeException("Tests failed!");
        }
    }

    private void migrateLegacyDependencies(String projectPath) {
        try {
            Path pomPath = Path.of(projectPath, "pom.xml");
            if (!Files.exists(pomPath)) {
                System.out.println("POM not found at: " + pomPath);
                return;
            }
            String content = Files.readString(pomPath, StandardCharsets.UTF_8);
            String originalContent = content;

            System.out.println("Migrating legacy dependencies in: " + pomPath);

            // Migrate MySQL: mysql:mysql-connector-java -> com.mysql:mysql-connector-j
            // Use regex to handle potential whitespace
            content = content.replaceAll("<groupId>\\s*mysql\\s*</groupId>", "<groupId>com.mysql</groupId>");
            content = content.replaceAll("<artifactId>\\s*mysql-connector-java\\s*</artifactId>",
                    "<artifactId>mysql-connector-j</artifactId><version>8.3.0</version>");

            // Migrate Java Version: 1.8/8 -> 17
            content = content.replaceAll("<java.version>1.8</java.version>", "<java.version>17</java.version>");
            content = content.replaceAll("<java.version>8</java.version>", "<java.version>17</java.version>");
            content = content.replaceAll("<maven.compiler.source>1.8</maven.compiler.source>",
                    "<maven.compiler.source>17</maven.compiler.source>");
            content = content.replaceAll("<maven.compiler.target>1.8</maven.compiler.target>",
                    "<maven.compiler.target>17</maven.compiler.target>");
            content = content.replaceAll("<maven.compiler.source>8</maven.compiler.source>",
                    "<maven.compiler.source>17</maven.compiler.source>");
            content = content.replaceAll("<maven.compiler.target>8</maven.compiler.target>",
                    "<maven.compiler.target>17</maven.compiler.target>");

            if (!content.equals(originalContent)) {
                Files.writeString(pomPath, content, StandardCharsets.UTF_8);
                System.out.println("Successfully migrated legacy dependencies (MySQL, Java Version) in pom.xml");
            }

            // Check and add spring-boot-starter-validation if missing
            if (!content.contains("spring-boot-starter-validation")) {
                int dependenciesIndex = content.indexOf("</dependencies>");
                if (dependenciesIndex != -1) {
                    String validationDependency = "\n        <dependency>\n" +
                            "            <groupId>org.springframework.boot</groupId>\n" +
                            "            <artifactId>spring-boot-starter-validation</artifactId>\n" +
                            "        </dependency>";
                    content = content.substring(0, dependenciesIndex) + validationDependency
                            + content.substring(dependenciesIndex);
                    Files.writeString(pomPath, content, StandardCharsets.UTF_8);
                    System.out.println("Added spring-boot-starter-validation dependency.");
                }
            } else {
                System.out.println("spring-boot-starter-validation already exists.");
            }

            // Check and add jackson-databind if missing and needed (simple check)
            if (!content.contains("jackson-databind")) {
                int dependenciesIndex = content.indexOf("</dependencies>");
                if (dependenciesIndex != -1) {
                    String jacksonDependency = "\n        <dependency>\n" +
                            "            <groupId>com.fasterxml.jackson.core</groupId>\n" +
                            "            <artifactId>jackson-databind</artifactId>\n" +
                            "        </dependency>";
                    content = content.substring(0, dependenciesIndex) + jacksonDependency
                            + content.substring(dependenciesIndex);
                    Files.writeString(pomPath, content, StandardCharsets.UTF_8);
                    System.out.println("Added jackson-databind dependency.");
                }
            }

            // Migrate Source Code: javax.* -> jakarta.*
            migrateJavaxToJakarta(projectPath);

        } catch (Exception e) {
            System.err.println("Error migrating legacy dependencies: " + e.getMessage());
        }
    }

    private void migrateJavaxToJakarta(String projectPath) {
        try (java.util.stream.Stream<Path> walk = Files.walk(Path.of(projectPath))) {
            walk.filter(p -> p.toString().endsWith(".java"))
                    .forEach(p -> {
                        try {
                            String content = Files.readString(p, StandardCharsets.UTF_8);
                            String originalContent = content;
                            content = content.replace("javax.persistence", "jakarta.persistence");
                            content = content.replace("javax.validation", "jakarta.validation");
                            content = content.replace("javax.servlet", "jakarta.servlet");
                            content = content.replace("javax.annotation", "jakarta.annotation");
                            content = content.replace("javax.transaction", "jakarta.transaction");

                            // Fix GlobalExceptionHandler signature for Spring Boot 3 using Regex
                            // Pattern: handleMethodArgumentNotValid(MethodArgumentNotValidException <var>,
                            // HttpHeaders <var>, HttpStatus <var>, WebRequest <var>)
                            // We need to replace HttpStatus with HttpStatusCode
                            if (content.contains("extends ResponseEntityExceptionHandler")) {
                                String regex = "(handleMethodArgumentNotValid\\s*\\(\\s*MethodArgumentNotValidException\\s+\\w+,\\s*HttpHeaders\\s+\\w+,\\s*)HttpStatus(\\s+\\w+,\\s*WebRequest\\s+\\w+\\s*\\))";
                                if (java.util.regex.Pattern.compile(regex).matcher(content).find()) {
                                    content = content.replaceAll(regex, "$1HttpStatusCode$2");

                                    // Ensure HttpStatusCode is imported
                                    if (!content.contains("import org.springframework.http.HttpStatusCode;")) {
                                        if (content.contains("import org.springframework.http.HttpStatus;")) {
                                            content = content.replace("import org.springframework.http.HttpStatus;",
                                                    "import org.springframework.http.HttpStatus;\nimport org.springframework.http.HttpStatusCode;");
                                        } else {
                                            // Fallback if HttpStatus import is not found but used (e.g. star import or
                                            // fully qualified?)
                                            // Just add it after package declaration
                                            content = content.replaceFirst("(package\\s+.*;)",
                                                    "$1\nimport org.springframework.http.HttpStatusCode;");
                                        }
                                    }
                                    System.out.println("Updated handleMethodArgumentNotValid signature in: " + p);
                                }
                            }

                            if (!content.equals(originalContent)) {
                                Files.writeString(p, content, StandardCharsets.UTF_8);
                                System.out.println("Migrated javax to jakarta in: " + p);
                            }
                        } catch (java.io.IOException e) {
                            System.err.println("Error migrating file: " + p + " - " + e.getMessage());
                        }
                    });
        } catch (java.io.IOException e) {
            System.err.println("Error walking project path: " + e.getMessage());
        }
    }
}
