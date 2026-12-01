package com.daun.partflow.quality.api;

import com.daun.partflow.quality.domain.Disposition;
import jakarta.validation.constraints.NotNull;

public record QualityIssueCloseRequest(@NotNull Disposition disposition) {
}
