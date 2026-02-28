package com.javapomagent.backend.service;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

class MavenAgentServiceTest {

    @Test
    void testAnalyzeAndUpdate_FailedDependencyUpdate() throws Exception {
        MavenAgentService service = new MavenAgentService();

        // Create a temporary directory for the dummy project
        Path tempDir = Files.createTempDirectory("maven-agent-test");
        File pomFile = new File(tempDir.toFile(), "pom.xml");

        // Create a basic valid pom.xml
        String pomContent = "<project xmlns=\"http://maven.apache.org/POM/4.0.0\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"\n"
                +
                "  xsi:schemaLocation=\"http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd\">\n"
                +
                "  <modelVersion>4.0.0</modelVersion>\n" +
                "  <groupId>com.example</groupId>\n" +
                "  <artifactId>demo</artifactId>\n" +
                "  <version>0.0.1-SNAPSHOT</version>\n" +
                "  <properties>\n" +
                "    <maven.compiler.source>17</maven.compiler.source>\n" +
                "    <maven.compiler.target>17</maven.compiler.target>\n" +
                "  </properties>\n" +
                "</project>";
        Files.writeString(pomFile.toPath(), pomContent);

        // Expect - Maven execution to SUCCEED if environment is okay
        // If it fails, we will see the new error message
        try {
            service.analyzeAndUpdate(tempDir.toString(), null);
        } catch (RuntimeException e) {
            System.out.println("Captured Exception Message: " + e.getMessage());
            throw e;
        }
    }
}
