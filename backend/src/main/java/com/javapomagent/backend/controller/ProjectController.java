package com.javapomagent.backend.controller;

import com.javapomagent.backend.dto.ProjectRequest;
import com.javapomagent.backend.service.GitService;
import com.javapomagent.backend.service.MavenAgentService;
import com.javapomagent.backend.service.RagService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/project")
@RequiredArgsConstructor
@CrossOrigin(origins = "http://localhost:5173", allowedHeaders = "*", methods = { RequestMethod.GET,
        RequestMethod.POST })
public class ProjectController {

    private final GitService gitService;
    private final MavenAgentService mavenAgentService;
    private final RagService ragService;
    private final com.javapomagent.backend.service.BuildService buildService;
    private final com.javapomagent.backend.service.AiFixService aiFixService;
    private final com.javapomagent.backend.repository.ProjectProcessRepository repository;

    @PostMapping("/analyze")
    public ResponseEntity<com.javapomagent.backend.entity.ProjectProcess> startAnalysis(
            @RequestBody ProjectRequest request) {
        com.javapomagent.backend.entity.ProjectProcess process = new com.javapomagent.backend.entity.ProjectProcess();
        process.setRepoUrl(request.getRepoUrl());
        process.setTargetVersion(request.getTargetSpringBootVersion());
        process.setStatus(com.javapomagent.backend.entity.ProcessStatus.ANALYZING);
        process = repository.save(process);

        // Async processing
        final Long processId = process.getId();
        final String token = request.getGithubToken();
        new Thread(() -> runAnalysis(processId, token)).start();

        return ResponseEntity.ok(process);
    }

    // ... getStatus ...

    // ... createPr ...

    @GetMapping("/{id}")
    public ResponseEntity<com.javapomagent.backend.entity.ProjectProcess> getStatus(@PathVariable Long id) {
        return repository.findById(id)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @PostMapping("/{id}/pr")
    public ResponseEntity<com.javapomagent.backend.entity.ProjectProcess> createPr(@PathVariable Long id,
            @RequestBody(required = false) com.javapomagent.backend.dto.PrRequest prRequest) {
        return repository.findById(id).map(process -> {
            // Allow retry if failed, or strictly READY_FOR_PR
            if (process.getStatus() != com.javapomagent.backend.entity.ProcessStatus.READY_FOR_PR
                    && process.getStatus() != com.javapomagent.backend.entity.ProcessStatus.FAILED) {
                if (process.getStatus() != com.javapomagent.backend.entity.ProcessStatus.READY_FOR_PR) {
                    return ResponseEntity.badRequest().body(process);
                }
            }

            try {
                String token = (prRequest != null) ? prRequest.getGithubToken() : null;
                if (token == null || token.isEmpty()) {
                    return ResponseEntity.badRequest().body(process);
                }

                updateLog(process, "Pushing changes to branch " + process.getBranchName() + "...");
                gitService.pushChanges(process.getLocalPath(), process.getBranchName(), token);

                updateLog(process, "Creating Pull Request...");
                String prResult = gitService.createPullRequest(
                        process.getRepoUrl(),
                        process.getBranchName(),
                        "Automated Dependency Upgrade",
                        "Upgraded Spring Boot to " + process.getTargetVersion() + " and fixed vulnerabilities.",
                        token);

                if (prResult.startsWith("PR Created:")) {
                    process.setPrUrl(prResult.replace("PR Created: ", "").trim());
                    process.setStatus(com.javapomagent.backend.entity.ProcessStatus.COMPLETED);
                    process.setLogs(process.getLogs() + "\n" + prResult);
                } else {
                    process.setLogs(process.getLogs() + "\nPR Creation Failed: " + prResult);
                    process.setStatus(com.javapomagent.backend.entity.ProcessStatus.FAILED);
                }
                repository.save(process);
                return ResponseEntity.ok(process);
            } catch (Exception e) {
                process.setStatus(com.javapomagent.backend.entity.ProcessStatus.FAILED);
                process.setLogs(process.getLogs() + "\nError creating PR: " + e.getMessage());
                repository.save(process);
                return ResponseEntity.internalServerError().body(process);
            }
        }).orElse(ResponseEntity.notFound().build());
    }

    private void runAnalysis(Long processId, String token) {
        repository.findById(processId).ifPresent(process -> {
            try {
                String localPath = "/tmp/javapomagent/" + processId + "_" + System.currentTimeMillis();
                process.setLocalPath(localPath);

                updateLog(process, "Cloning repository...");
                gitService.cloneRepository(process.getRepoUrl(), localPath, token);

                updateLog(process, "Indexing files for RAG...");
                ragService.indexProject(localPath);

                updateLog(process, "Analyzing and updating POM...");
                boolean analysisSuccess = false;
                for (int i = 0; i < 3; i++) {
                    try {
                        mavenAgentService.analyzeAndUpdate(localPath, process.getTargetVersion());
                        analysisSuccess = true;
                        break;
                    } catch (Exception e) {
                        updateLog(process, "Analysis failed (Attempt " + (i + 1) + "/3): " + e.getMessage());

                        // Try AI fix
                        updateLog(process, "Attempting AI fix for POM analysis...");
                        boolean fixed = aiFixService.fixError(localPath, e.getMessage());
                        if (fixed) {
                            updateLog(process, "AI applied a fix. Retrying analysis...");
                        } else {
                            updateLog(process, "AI could not generate a valid fix.");
                        }
                    }
                }

                if (!analysisSuccess) {
                    throw new RuntimeException("Failed to analyze and update POM after 3 attempts.");
                }

                updateLog(process, "Building and Verifying...");
                boolean buildSuccess = false;
                for (int i = 0; i < 3; i++) {
                    com.javapomagent.backend.dto.BuildResult result = buildService.buildProject(localPath);
                    // Append the actual build logs to the process
                    updateLog(process, "\n--- Build Attempt " + (i + 1) + " Output ---\n" + result.getLogs()
                            + "\n-----------------------------");

                    if (result.isSuccess()) {
                        buildSuccess = true;
                        updateLog(process, "Build successful!");
                        break;
                    } else {
                        updateLog(process, "Build failed. Attempting AI fix (Attempt " + (i + 1) + "/3)...");
                        // Pass the build log to AI to generate a fix
                        boolean fixed = aiFixService.fixError(localPath, result.getLogs());
                        if (fixed) {
                            updateLog(process, "AI applied a fix. Retrying build...");
                        } else {
                            updateLog(process, "AI could not generate a valid fix.");
                        }
                    }
                }

                if (!buildSuccess) {
                    process.setStatus(com.javapomagent.backend.entity.ProcessStatus.FAILED);
                    updateLog(process, "Build failed after auto-fix attempts.");
                } else {
                    // Prepare for PR
                    String branchName = "update-dependencies-" + System.currentTimeMillis();
                    process.setBranchName(branchName);

                    updateLog(process, "Preparing branch " + branchName + "...");
                    gitService.createBranch(localPath, branchName);
                    gitService.commitChanges(localPath, "Update dependencies");

                    // Do NOT push yet. Wait for user token in /pr endpoint.

                    process.setStatus(com.javapomagent.backend.entity.ProcessStatus.READY_FOR_PR);
                    updateLog(process, "Analysis Complete. Build Verified. Ready for PR.");
                }
            } catch (Exception e) {
                process.setStatus(com.javapomagent.backend.entity.ProcessStatus.FAILED);
                updateLog(process, "Error: " + e.getMessage());
                e.printStackTrace();
            } finally {
                repository.save(process);
            }
        });
    }

    private void updateLog(com.javapomagent.backend.entity.ProjectProcess process, String message) {
        String currentLogs = process.getLogs() == null ? "" : process.getLogs();
        process.setLogs(currentLogs + "\n" + message);
        repository.save(process);
    }
}
