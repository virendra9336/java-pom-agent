package com.javapomagent.backend.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class BuildResult {
    private boolean success;
    private String logs;
}
