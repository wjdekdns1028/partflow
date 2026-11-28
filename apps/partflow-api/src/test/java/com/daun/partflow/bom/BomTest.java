package com.daun.partflow.bom;

import static org.assertj.core.api.Assertions.assertThat;

import com.daun.partflow.bom.domain.Bom;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** FR-BOM-02: 같은 부모·자식·옵션의 유효기간 겹침 판정. 기간은 [validFrom, validTo). */
class BomTest {

    static final LocalDate JAN = LocalDate.of(2026, 1, 1);
    static final LocalDate JUL = LocalDate.of(2026, 7, 1);
    static final LocalDate DEC = LocalDate.of(2026, 12, 1);

    @Test
    void 기간이_겹치면_겹침이다() {
        Bom bom = Bom.create(1L, 2L, 1, null, JAN, DEC);

        assertThat(bom.overlaps(null, JUL, Bom.OPEN_END)).isTrue();
        assertThat(bom.overlaps(null, JAN, JUL)).isTrue();
    }

    @Test
    void 종료일과_시작일이_같으면_겹치지_않는다() {
        Bom bom = Bom.create(1L, 2L, 1, null, JAN, JUL);

        assertThat(bom.overlaps(null, JUL, DEC)).isFalse();
    }

    @Test
    void 옵션이_다르면_겹치지_않는다() {
        Bom fabric = Bom.create(1L, 2L, 1, "FABRIC", JAN, Bom.OPEN_END);

        assertThat(fabric.overlaps("LEATHER", JAN, Bom.OPEN_END)).isFalse();
        assertThat(fabric.overlaps(null, JAN, Bom.OPEN_END)).isFalse();
        assertThat(fabric.overlaps("FABRIC", JUL, DEC)).isTrue();
    }

    @Test
    void 종료일을_주지_않으면_9999_12_31이다() {
        Bom bom = Bom.create(1L, 2L, 1, null, JAN, null);

        assertThat(bom.getValidTo()).isEqualTo(LocalDate.of(9999, 12, 31));
    }
}
