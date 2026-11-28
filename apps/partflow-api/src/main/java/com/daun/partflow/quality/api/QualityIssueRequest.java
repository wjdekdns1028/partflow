package com.daun.partflow.quality.api;

import com.daun.partflow.quality.domain.IssueSource;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record QualityIssueRequest(@NotBlank String lotNo, @NotNull IssueSource source,
        @NotBlank @Size(max = 500) String description) {
}
