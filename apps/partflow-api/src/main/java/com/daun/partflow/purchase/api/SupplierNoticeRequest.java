package com.daun.partflow.purchase.api;

import com.daun.partflow.purchase.domain.NoticeType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDateTime;

/** toAt과 message는 선택 항목이다. */
public record SupplierNoticeRequest(@NotNull NoticeType type, @NotNull LocalDateTime fromAt, LocalDateTime toAt,
        @Size(max = 200) String message) {
}
