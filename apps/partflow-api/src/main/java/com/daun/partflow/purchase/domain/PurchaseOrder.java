package com.daun.partflow.purchase.domain;

import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/** 발주. 상태는 엔티티 메서드로만 바꾼다(요구사항 8.4). */
@Entity
@Table(name = "purchase_order")
@EntityListeners(AuditingEntityListener.class)
public class PurchaseOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "po_no", nullable = false, unique = true, length = 30)
    private String poNo;

    @Column(name = "supplier_id", nullable = false)
    private Long supplierId;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(nullable = false)
    private int qty;

    @Column(name = "received_qty", nullable = false)
    private int receivedQty;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.ENUM)
    @Column(nullable = false)
    private PoStatus status;

    @Column(name = "mrp_run_id")
    private Long mrpRunId;

    @Column(nullable = false)
    private boolean urgent;

    @Column(nullable = false)
    private boolean late;

    @Column(name = "order_by", nullable = false)
    private LocalDateTime orderBy;

    @Column(name = "need_by", nullable = false)
    private LocalDateTime needBy;

    @Version
    @Column(nullable = false)
    private Long version;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected PurchaseOrder() {
    }

    /** 수동 발주로 만든다(FR-PO-03). 상태는 CREATED. */
    public static PurchaseOrder createManual(String poNo, Long supplierId, Long itemId, int qty,
            BigDecimal unitPrice, LocalDateTime orderBy, LocalDateTime needBy, boolean late, boolean urgent) {
        PurchaseOrder po = createFromMrp(poNo, supplierId, itemId, qty, unitPrice, null, orderBy, needBy, late);
        po.urgent = urgent;
        return po;
    }

    /** MRP 자동 발주로 만든다. 상태는 CREATED. */
    public static PurchaseOrder createFromMrp(String poNo, Long supplierId, Long itemId, int qty,
            BigDecimal unitPrice, Long mrpRunId, LocalDateTime orderBy, LocalDateTime needBy, boolean late) {
        PurchaseOrder po = new PurchaseOrder();
        po.poNo = poNo;
        po.supplierId = supplierId;
        po.itemId = itemId;
        po.qty = qty;
        po.receivedQty = 0;
        po.unitPrice = unitPrice;
        po.status = PoStatus.CREATED;
        po.mrpRunId = mrpRunId;
        po.urgent = false;
        po.late = late;
        po.orderBy = orderBy;
        po.needBy = needBy;
        return po;
    }

    /** CREATED → SENT (발주 전송). */
    public void send() {
        transitionTo(PoStatus.SENT, "전송");
    }

    /**
     * 전송 이벤트. id가 담기므로 저장된 발주에서 부른다. 방송(PO_SENT)이 커밋 후에 다시 조회하지 않도록
     * 협력사·품목 코드를 부르는 쪽이 넘긴다(발주는 id만 갖고 있다).
     */
    public PurchaseOrderSentEvent sentEvent(String supplierCode, String itemCode) {
        return new PurchaseOrderSentEvent(id, poNo, supplierId, supplierCode, itemId, itemCode, qty, needBy);
    }

    /** SENT → ACKED (협력사 확인). */
    public void ack() {
        transitionTo(PoStatus.ACKED, "확인");
    }

    /** ACKED·PARTIAL → SHIPPED (납품 등록). 운송 중(SHIPPED)에는 또 등록할 수 없다. */
    public void ship() {
        transitionTo(PoStatus.SHIPPED, "납품 등록");
    }

    /** 납품을 등록할 수 있는 상태인지만 확인한다(상태는 바꾸지 않는다). 아니면 409 INVALID_STATE. */
    public void requireShippable() {
        requireTransition(PoStatus.SHIPPED, "납품 등록");
    }

    /** 입고: 합격 수량만 더하고, 잔량이 0이면 RECEIVED, 남으면 PARTIAL. */
    public void receive(int passQty) {
        PoStatus next = receivedQty + passQty >= qty ? PoStatus.RECEIVED : PoStatus.PARTIAL;
        transitionTo(next, "입고");
        receivedQty += passQty;
    }

    /** CREATED·SENT → CANCELED. SENT에서 취소했으면 ERP에 알릴 이벤트를 돌려준다. */
    public Optional<PurchaseOrderCanceledEvent> cancel() {
        boolean wasSent = status == PoStatus.SENT;
        transitionTo(PoStatus.CANCELED, "취소");
        return wasSent
                ? Optional.of(new PurchaseOrderCanceledEvent(id, poNo, supplierId, itemId, qty))
                : Optional.empty();
    }

    /** 전이표에 있는 전이만 한다. 없으면 409 INVALID_STATE. */
    private void transitionTo(PoStatus next, String action) {
        requireTransition(next, action);
        status = next;
    }

    private void requireTransition(PoStatus next, String action) {
        if (!status.canTransitionTo(next)) {
            throw new BusinessException(ErrorCode.INVALID_STATE,
                    "발주 " + poNo + "은(는) " + status + " 상태라 " + action + "할 수 없습니다");
        }
    }

    /** 아직 입고되지 않은 수량. */
    public int remainingQty() {
        return qty - receivedQty;
    }

    public Long getId() {
        return id;
    }

    public String getPoNo() {
        return poNo;
    }

    public Long getSupplierId() {
        return supplierId;
    }

    public Long getItemId() {
        return itemId;
    }

    public int getQty() {
        return qty;
    }

    public int getReceivedQty() {
        return receivedQty;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public PoStatus getStatus() {
        return status;
    }

    public Long getMrpRunId() {
        return mrpRunId;
    }

    public boolean isUrgent() {
        return urgent;
    }

    public boolean isLate() {
        return late;
    }

    public LocalDateTime getOrderBy() {
        return orderBy;
    }

    public LocalDateTime getNeedBy() {
        return needBy;
    }
}
