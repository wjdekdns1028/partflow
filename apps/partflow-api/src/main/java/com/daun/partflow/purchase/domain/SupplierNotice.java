package com.daun.partflow.purchase.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** 협력사가 보낸 통보 기록. */
@Entity
@Table(name = "supplier_notice")
public class SupplierNotice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "supplier_id", nullable = false)
    private Long supplierId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.ENUM)
    @Column(name = "notice_type", nullable = false)
    private NoticeType noticeType;

    @Column(length = 200)
    private String message;

    @Column(name = "from_at", nullable = false)
    private LocalDateTime fromAt;

    @Column(name = "to_at")
    private LocalDateTime toAt;

    protected SupplierNotice() {
    }

    public static SupplierNotice of(Long supplierId, NoticeType type, String message, LocalDateTime fromAt,
            LocalDateTime toAt) {
        SupplierNotice notice = new SupplierNotice();
        notice.supplierId = supplierId;
        notice.noticeType = type;
        notice.message = message;
        notice.fromAt = fromAt;
        notice.toAt = toAt;
        return notice;
    }

    public Long getId() {
        return id;
    }
}
