package com.daun.partflow.purchase;

import static com.daun.partflow.purchase.domain.PoStatus.ACKED;
import static com.daun.partflow.purchase.domain.PoStatus.CANCELED;
import static com.daun.partflow.purchase.domain.PoStatus.CREATED;
import static com.daun.partflow.purchase.domain.PoStatus.PARTIAL;
import static com.daun.partflow.purchase.domain.PoStatus.RECEIVED;
import static com.daun.partflow.purchase.domain.PoStatus.SENT;
import static com.daun.partflow.purchase.domain.PoStatus.SHIPPED;
import static org.assertj.core.api.Assertions.assertThat;

import com.daun.partflow.purchase.domain.PoStatus;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 요구사항 4.4의 발주 상태 전이표. 표에 있는 전이만 되고 나머지는 전부 안 된다.
 *
 * <pre>
 * CREATED → SENT, CANCELED     (발주 전송, 취소)
 * SENT    → ACKED, CANCELED    (협력사 확인, 취소)
 * ACKED   → SHIPPED            (납품 등록)
 * SHIPPED → PARTIAL, RECEIVED  (입고: 잔량 있음 / 없음)
 * PARTIAL → SHIPPED, RECEIVED  (보충 납품 등록, 입고로 잔량 0)
 * </pre>
 */
class PoStatusTest {

    static final Map<PoStatus, Set<PoStatus>> TABLE = Map.of(
            CREATED, Set.of(SENT, CANCELED),
            SENT, Set.of(ACKED, CANCELED),
            ACKED, Set.of(SHIPPED),
            SHIPPED, Set.of(PARTIAL, RECEIVED),
            PARTIAL, Set.of(SHIPPED, RECEIVED),
            RECEIVED, Set.of(),
            CANCELED, Set.of());

    @Test
    void 일곱_상태의_모든_조합_49가지가_전이표와_같다() {
        for (PoStatus from : PoStatus.values()) {
            for (PoStatus to : PoStatus.values()) {
                assertThat(from.canTransitionTo(to))
                        .as("%s → %s", from, to)
                        .isEqualTo(TABLE.get(from).contains(to));
            }
        }
    }

    @Test
    void 끝난_상태에서는_어디로도_갈_수_없다() {
        for (PoStatus to : PoStatus.values()) {
            assertThat(RECEIVED.canTransitionTo(to)).isFalse();
            assertThat(CANCELED.canTransitionTo(to)).isFalse();
        }
    }
}
