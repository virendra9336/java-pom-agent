package com.javapomagent.backend.service;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;

@Service
public class GitService {

    public void cloneRepository(String repoUrl, String destinationPath, String token) throws GitAPIException {
        File destination = new File(destinationPath);
        if (destination.exists()) {
            // Simple cleanup or check if empty
            // For now, assuming fresh clone
        }

        org.eclipse.jgit.api.CloneCommand cloneCommand = Git.cloneRepository()
                .setURI(repoUrl)
                .setDirectory(destination);

        if (token != null && !token.isEmpty()) {
            CredentialsProvider credentialsProvider = new UsernamePasswordCredentialsProvider(token, "");
            cloneCommand.setCredentialsProvider(credentialsProvider);
        }

        try {
            cloneCommand.call();
        } catch (GitAPIException e) {
            // Check if failure might be due to bad token for a public repo
            if (token != null && !token.isEmpty()) {
                System.out.println("Clone with token failed. Retrying without token (assuming public repo)...");
                try {
                    // Retry without credentials
                    Git.cloneRepository()
                            .setURI(repoUrl)
                            .setDirectory(destination)
                            .call();
                    System.out.println("Clone without token successful.");
                } catch (GitAPIException ex) {
                    // If both fail, verify the original error
                    throw e;
                }
            } else {
                throw e;
            }
        }
    }

    public void createBranch(String repoPath, String branchName) throws IOException, GitAPIException {
        try (Git git = Git.open(new File(repoPath))) {
            git.checkout()
                    .setCreateBranch(true)
                    .setName(branchName)
                    .call();
        }
    }

    public void commitChanges(String repoPath, String message) throws IOException, GitAPIException {
        ensureGitIgnore(repoPath);
        try (Git git = Git.open(new File(repoPath))) {
            git.add().addFilepattern(".").call();
            git.commit().setMessage(message).call();
        }
    }

    private void ensureGitIgnore(String repoPath) throws IOException {
        File gitIgnore = new File(repoPath, ".gitignore");
        String targetIgnore = "\ntarget/\n";

        if (!gitIgnore.exists()) {
            java.nio.file.Files.writeString(gitIgnore.toPath(), targetIgnore, java.nio.file.StandardOpenOption.CREATE);
        } else {
            String content = java.nio.file.Files.readString(gitIgnore.toPath());
            if (!content.contains("target/")) {
                java.nio.file.Files.writeString(gitIgnore.toPath(), targetIgnore,
                        java.nio.file.StandardOpenOption.APPEND);
            }
        }
    }

    public void pushChanges(String repoPath, String branchName, String token) throws IOException, GitAPIException {
        try (Git git = Git.open(new File(repoPath))) {
            if (token == null || token.isEmpty()) {
                throw new IllegalArgumentException("GitHub token is required for pushing changes.");
            }

            // For GitHub PAT, token is usually used as username with empty password,
            // or as password with arbitrary username (like "oauth2").
            CredentialsProvider credentialsProvider = new UsernamePasswordCredentialsProvider(token, "");

            git.push()
                    .setRemote("origin")
                    .add(branchName)
                    .setCredentialsProvider(credentialsProvider)
                    .call();
        }
    }

    public String createPullRequest(String repoUrl, String branchName, String title, String body, String token) {
        // Simple implementation using standard Java 11 HttpClient
        // Repo URL format: https://github.com/owner/repo.git -> owner/repo
        try {
            String repoPath = repoUrl.replace("https://github.com/", "").replace(".git", "");
            String apiUrl = "https://api.github.com/repos/" + repoPath + "/pulls";

            String jsonBody = String.format("{\"title\":\"%s\",\"body\":\"%s\",\"head\":\"%s\",\"base\":\"main\"}",
                    title, body.replace("\n", "\\n"), branchName);

            if (token == null || token.isEmpty()) {
                return "Error: GitHub token is required.";
            }

            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(apiUrl))
                    .header("Authorization", "Bearer " + token)
                    .header("Accept", "application/vnd.github.v3+json")
                    .header("Content-Type", "application/json")
                    .POST(java.net.http.HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();

            java.net.http.HttpResponse<String> response = java.net.http.HttpClient.newHttpClient()
                    .send(request, java.net.http.HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == 201) {
                // Extract HTML URL from response (simple string parsing for MVP)
                // In production, use Jackson
                return "PR Created: " + response.body();
            } else {
                return "Failed to create PR: " + response.body();
            }
        } catch (Exception e) {
            return "Error creating PR: " + e.getMessage();
        }
    }
}
