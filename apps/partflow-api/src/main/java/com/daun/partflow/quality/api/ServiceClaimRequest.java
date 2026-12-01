package com.daun.partflow.quality.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** lotNo는 선택 항목이다. 없으면 서버가 그 차·품목에 들어간 LOT 중에서 고른다. */
public record ServiceClaimRequest(@NotBlank String vin, @NotBlank String itemCode,
        @NotBlank @Size(max = 200) String symptom, String lotNo) {
}
