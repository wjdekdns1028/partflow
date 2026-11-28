package com.daun.partflow.master;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.daun.partflow.common.error.BusinessException;
import com.daun.partflow.common.error.ErrorCode;
import com.daun.partflow.master.domain.Item;
import com.daun.partflow.master.domain.ItemType;
import com.daun.partflow.master.domain.ProcurementType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ItemTest {

    @ParameterizedTest
    @CsvSource({"FG,V-NEW", "ASSY,A-NEW", "PART,P-NEW"})
    void 유형에_맞는_접두사면_만들어진다(ItemType type, String code) {
        Item item = Item.create(code, "NEW", "새 품목", type, ProcurementType.BUY, 1, 0, 1, null);

        assertThat(item.getItemCode()).isEqualTo(code);
        assertThat(item.isActive()).isTrue();
        assertThat(item.getLowLevelCode()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"FG,P-NEW", "ASSY,V-NEW", "PART,A-NEW", "PART,NEW"})
    void 유형과_접두사가_다르면_검증_실패다(ItemType type, String code) {
        assertThatThrownBy(() -> Item.create(code, "NEW", "새 품목", type, ProcurementType.BUY, 1, 0, 1, null))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).code())
                .isEqualTo(ErrorCode.VALIDATION_FAILED);
    }

    @Test
    void 비활성화하면_active가_false다() {
        Item item = Item.create("P-NEW", "NEW", "새 품목", ItemType.PART, ProcurementType.BUY, 1, 0, 1, null);

        item.deactivate();

        assertThat(item.isActive()).isFalse();
    }
}
