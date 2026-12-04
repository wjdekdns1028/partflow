package com.daun.datagen;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** 요구사항 8.2: 대량 데이터 생성기. 부품다있소의 마이그레이션으로 만든 실제 MySQL 8에 작은 규모로 넣어 본다. */
@Testcontainers
class GeneratorTest {

    @Container
    static final MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    static JdbcTemplate jdbc;
    static Generator generator;

    @BeforeAll
    static void migrate() {
        Flyway.configure().dataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword())
                .locations("classpath:db/migration").load().migrate();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(mysql.getJdbcUrl() + "?rewriteBatchedStatements=true",
                mysql.getUsername(), mysql.getPassword()));
        generator = new Generator(jdbc);
        itemsBefore = count("SELECT COUNT(*) FROM item");
        trees = generator.products(45, 3);      // 트리 하나에 15개 → 3개
    }

    static int itemsBefore;
    static int trees;

    private static int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }

    @Test
    void 깊이_3_가지_2개인_제품_트리를_만든다() {
        assertThat(Generator.itemsPerTree(6)).isEqualTo(127);
        assertThat(trees).isEqualTo(3);
        assertThat(count("SELECT COUNT(*) FROM item") - itemsBefore).isEqualTo(45);
        assertThat(count("SELECT COUNT(*) FROM item WHERE item_code LIKE 'V-G%' AND item_type = 'FG'")).isEqualTo(3);
        assertThat(count("SELECT COUNT(*) FROM item WHERE item_code LIKE 'P-G%' AND procurement_type = 'BUY'"))
                .isEqualTo(24);
        assertThat(count("SELECT COUNT(*) FROM bom b JOIN item c ON c.id = b.child_item_id WHERE c.item_code LIKE '_-G%'"))
                .isEqualTo(42);
        // 정전개와 같은 재귀로 내려가면 한 트리의 14개가 모두 나오고 가장 깊은 레벨이 3이다
        assertThat(jdbc.queryForMap("""
                WITH RECURSIVE tree (child_item_id, lvl) AS (
                    SELECT b.child_item_id, 1 FROM bom b JOIN item p ON p.id = b.parent_item_id
                    WHERE p.item_code = 'V-G00000-1'
                    UNION ALL
                    SELECT b.child_item_id, t.lvl + 1 FROM tree t JOIN bom b ON b.parent_item_id = t.child_item_id
                )
                SELECT COUNT(*) AS nodes, MAX(lvl) AS depth FROM tree
                """)).containsEntry("nodes", 14L).containsEntry("depth", 3L);
        // low_level_code는 트리의 레벨과 같다
        assertThat(count("SELECT low_level_code FROM item WHERE item_code = 'P-G00000-8'")).isEqualTo(3);
        // BUY 품목에는 재고 행, 단가, 기본 협력사가 있다(MRP 자동 발주의 조건)
        assertThat(count("""
                SELECT COUNT(*) FROM item i JOIN inventory v ON v.item_id = i.id
                JOIN item_supplier s ON s.item_id = i.id AND s.supplier_id = i.default_supplier_id
                WHERE i.item_code LIKE 'P-G%'
                """)).isEqualTo(24);
        assertThat(count("SELECT COUNT(*) FROM spec WHERE spec_code LIKE 'SPEC-G%'")).isEqualTo(3);
    }

    @Test
    void 계획을_만든_사양에_고르게_넣는다() {
        int specs = count("SELECT COUNT(*) FROM spec WHERE spec_code LIKE 'SPEC-G%'");

        generator.plans(10);

        assertThat(count("SELECT COUNT(*) FROM production_plan WHERE plan_no LIKE 'PP-GEN-0%' AND status = 'OPEN'"))
                .isEqualTo(10);
        assertThat(count("SELECT COUNT(DISTINCT spec_id) FROM production_plan WHERE plan_no LIKE 'PP-GEN-0%'"))
                .isEqualTo(specs);
        // 모두 MRP가 보는 72시간 안에 납기가 온다
        assertThat(count("""
                SELECT COUNT(*) FROM production_plan WHERE plan_no LIKE 'PP-GEN-0%'
                  AND due_at BETWEEN '2026-12-01 06:00:00' AND '2026-12-04 06:00:00'
                """)).isEqualTo(10);
    }

    @Test
    void 차량과_LOT_사용_이력을_만들고_현재고는_건드리지_않는다() {
        int onHandBefore = count("SELECT SUM(on_hand_qty) FROM inventory");

        generator.trace(1_000, 200);

        assertThat(count("SELECT COUNT(*) FROM vehicle WHERE vin LIKE 'KGEN%'")).isEqualTo(1_000);
        assertThat(count("SELECT COUNT(*) FROM lot WHERE lot_no LIKE 'GEN-_-%'")).isEqualTo(40);
        assertThat(count("SELECT COUNT(*) FROM lot_consumption")).isEqualTo(8_000);
        // LOT 하나는 200대에 쓰였다
        assertThat(count("""
                SELECT COUNT(DISTINCT lc.vehicle_id) FROM lot_consumption lc JOIN lot l ON l.id = lc.lot_id
                WHERE l.lot_no = 'GEN-5-0000001'
                """)).isEqualTo(200);
        assertThat(count("SELECT SUM(on_hand_qty) FROM inventory")).isEqualTo(onHandBefore);
    }

    @Test
    void 생산용_재고를_넣어도_현재고는_AVAILABLE_LOT_잔량_합과_같다() {
        generator.stock(100);

        assertThat(count("SELECT on_hand_qty FROM inventory v JOIN item i ON i.id = v.item_id WHERE i.item_code = 'P-MTR'"))
                .isEqualTo(10 + 400);
        assertThat(count("""
                SELECT COUNT(*) FROM inventory v
                WHERE v.on_hand_qty <> (SELECT COALESCE(SUM(l.remaining_qty), 0) FROM lot l
                                        WHERE l.item_id = v.item_id AND l.status = 'AVAILABLE')
                """)).isZero();
        assertThat(count("SELECT qty FROM production_plan WHERE plan_no = 'PP-GEN-PROD-1'")).isEqualTo(100);
    }
}
