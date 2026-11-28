package com.daun.partflow.purchase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import com.daun.partflow.purchase.domain.PoStatus;
import com.daun.partflow.purchase.domain.PurchaseOrder;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

/** 발주 상태는 엔티티 메서드로만 바뀐다(요구사항 8.4). 허용되지 않은 전이는 409 INVALID_STATE. */
class PurchaseOrderTest {

    @Test
    void 정상_흐름은_CREATED에서_RECEIVED까지_간다() {
        PurchaseOrder po = newOrder(58);
        assertThat(po.getStatus()).isEqualTo(PoStatus.CREATED);

        po.send();
        assertThat(po.getStatus()).isEqualTo(PoStatus.SENT);
        po.ack();
        assertThat(po.getStatus()).isEqualTo(PoStatus.ACKED);
        po.ship();
        assertThat(po.getStatus()).isEqualTo(PoStatus.SHIPPED);
        po.receive(58);
        assertThat(po.getStatus()).isEqualTo(PoStatus.RECEIVED);
        assertThat(po.getReceivedQty()).isEqualTo(58);
        assertThat(po.remainingQty()).isZero();
    }

    @Test
    void 합격_수량이_모자라면_PARTIAL이고_보충_납품으로_SHIPPED를_거쳐_RECEIVED가_된다() {
        PurchaseOrder po = shipped(58);

        po.receive(56);   // 58개 중 2개 불합격
        assertThat(po.getStatus()).isEqualTo(PoStatus.PARTIAL);
        assertThat(po.getReceivedQty()).isEqualTo(56);
        assertThat(po.remainingQty()).isEqualTo(2);

        po.ship();        // 보충 납품 등록
        assertThat(po.getStatus()).isEqualTo(PoStatus.SHIPPED);

        po.receive(2);
        assertThat(po.getStatus()).isEqualTo(PoStatus.RECEIVED);
        assertThat(po.getReceivedQty()).isEqualTo(58);
    }

    @Test
    void 합격_0건이면_받은_수량은_그대로이고_PARTIAL이다() {
        PurchaseOrder po = shipped(10);

        po.receive(0);

        assertThat(po.getStatus()).isEqualTo(PoStatus.PARTIAL);
        assertThat(po.getReceivedQty()).isZero();
        assertThat(po.remainingQty()).isEqualTo(10);
    }

    @Test
    void 보충_납품도_일부만_합격하면_다시_PARTIAL이다() {
        PurchaseOrder po = shipped(10);
        po.receive(6);
        po.ship();

        po.receive(3);

        assertThat(po.getStatus()).isEqualTo(PoStatus.PARTIAL);
        assertThat(po.remainingQty()).isEqualTo(1);
    }

    @Test
    void CREATED에서_취소하면_ERP_이벤트가_없다() {
        PurchaseOrder po = newOrder(10);

        assertThat(po.cancel()).isEmpty();
        assertThat(po.getStatus()).isEqualTo(PoStatus.CANCELED);
    }

    @Test
    void SENT에서_취소하면_ERP에_알릴_이벤트가_나온다() {
        PurchaseOrder po = newOrder(10);
        po.send();

        assertThat(po.cancel()).hasValueSatisfying(event -> assertThat(event.poNo()).isEqualTo("PO-261201-0001"));
        assertThat(po.getStatus()).isEqualTo(PoStatus.CANCELED);
    }

    @Test
    void 협력사가_확인한_뒤에는_취소할_수_없다() {
        PurchaseOrder po = newOrder(10);
        po.send();
        po.ack();

        assertInvalidState(po::cancel);
        assertThat(po.getStatus()).isEqualTo(PoStatus.ACKED);
    }

    @Test
    void 순서를_건너뛰는_전이는_INVALID_STATE다() {
        assertInvalidState(() -> newOrder(10).ack());          // CREATED → ACKED
        assertInvalidState(() -> newOrder(10).ship());         // CREATED → SHIPPED
        assertInvalidState(() -> newOrder(10).receive(1));     // CREATED 상태에서 입고

        PurchaseOrder sent = newOrder(10);
        sent.send();
        assertInvalidState(sent::send);                        // SENT → SENT
        assertInvalidState(sent::ship);                        // SENT → SHIPPED (확인 전 출하)
    }

    @Test
    void 운송_중인_발주에_또_납품을_등록할_수_없다() {
        PurchaseOrder po = shipped(10);

        assertInvalidState(po::ship);   // 한 발주에 운송 중 납품은 1건
        assertThat(po.getStatus()).isEqualTo(PoStatus.SHIPPED);
    }

    @Test
    void 끝난_발주는_더_바꿀_수_없다() {
        PurchaseOrder received = shipped(10);
        received.receive(10);
        assertInvalidState(received::ship);
        assertInvalidState(() -> received.receive(1));
        assertInvalidState(received::cancel);

        PurchaseOrder canceled = newOrder(10);
        canceled.cancel();
        assertInvalidState(canceled::send);
        assertInvalidState(canceled::cancel);
    }

    private static PurchaseOrder newOrder(int qty) {
        LocalDateTime needBy = LocalDateTime.of(2026, 12, 2, 22, 0);
        return PurchaseOrder.createFromMrp("PO-261201-0001", 4L, 8L, qty, new BigDecimal("60000.00"), 1L,
                needBy.minusHours(16), needBy, false);
    }

    private static PurchaseOrder shipped(int qty) {
        PurchaseOrder po = newOrder(qty);
        po.send();
        po.ack();
        po.ship();
        return po;
    }

    private static void assertInvalidState(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).code())
                .isEqualTo(ErrorCode.INVALID_STATE);
    }
}
