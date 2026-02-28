package com.javapomagent.backend.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

class MavenAgentServiceReproductionTest {

    @TempDir
    Path tempDir;

    @Test
    void testAnalyzeAndUpdate_MissingVersionError() throws Exception {
        MavenAgentService service = new MavenAgentService();

        // Create a pom.xml that mimics the failure scenario
        // Old Spring Boot parent + mysql-connector-java without version (managed by
        // parent)
        String pomContent = """
                <?xml version="1.0" encoding="UTF-8"?>
                <project xmlns="http://maven.apache.org/POM/4.0.0" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                	xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
                	<modelVersion>4.0.0</modelVersion>
                	<parent>
                		<groupId>org.springframework.boot</groupId>
                		<artifactId>spring-boot-starter-parent</artifactId>
                		<version>2.7.0</version>
                		<relativePath/>
                	</parent>
                	<groupId>com.example</groupId>
                	<artifactId>demo</artifactId>
                	<version>0.0.1-SNAPSHOT</version>
                	<name>demo</name>
                	<description>Demo project</description>
                	<dependencies>
                		<dependency>
                			<groupId>mysql</groupId>
                			<artifactId>mysql-connector-java</artifactId>
                            <!-- Version managed by parent in 2.7.x -->
                		</dependency>
                	</dependencies>
                </project>
                """;

        File pomFile = new File(tempDir.toFile(), "pom.xml");
        Files.writeString(pomFile.toPath(), pomContent);

        // Try to update to Spring Boot 3.2.5
        // This should SUCCEED now because we auto-migrate mysql-connector-java to
        // mysql-connector-j
        service.analyzeAndUpdate(tempDir.toString(), "3.2.5");

        String updatedPom = Files.readString(pomFile.toPath());
        if (!updatedPom.contains("<artifactId>mysql-connector-j</artifactId>")) {
            throw new RuntimeException("Migration failed: mysql-connector-j not found in POM");
        }
    }
}
