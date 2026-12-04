package com.daun.datagen;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 대량 데이터 생성 CLI(요구사항 8.2). 부품다있소가 스키마를 만든 DB에 성능 측정용 데이터를 넣는다.
 *
 * <pre>
 * java -jar datagen.jar --items=50000 --depth=6          제품 트리(품목·BOM·사양·재고 행)
 *                       --plans=1000                     생산계획(만든 사양에 고르게)
 *                       --vehicles=125000                차량과 LOT 사용 이력(차 1대에 8행)
 *                       --stock-cars=20000               DA1-STD를 그만큼 만들 수 있는 재고와 계획
 * </pre>
 * 접속 정보: DATAGEN_DB_URL, DATAGEN_DB_USER, DATAGEN_DB_PASSWORD (URL에는 rewriteBatchedStatements=true를 붙인다).
 */
@SpringBootApplication
public class DatagenApplication {

    public static void main(String[] args) {
        new SpringApplicationBuilder(DatagenApplication.class).properties("spring.config.name=datagen").run(args);
    }

    @Bean
    ApplicationRunner run(JdbcTemplate jdbc) {
        return args -> {
            Generator generator = new Generator(jdbc);
            int items = number(args, "items", 0);
            if (items > 0) {
                generator.products(items, number(args, "depth", 6));
            }
            int plans = number(args, "plans", 0);
            if (plans > 0) {
                generator.plans(plans);
            }
            int vehicles = number(args, "vehicles", 0);
            if (vehicles > 0) {
                generator.trace(vehicles, number(args, "vehicles-per-lot", 200));
            }
            int stockCars = number(args, "stock-cars", 0);
            if (stockCars > 0) {
                generator.stock(stockCars);
            }
            if (items + plans + vehicles + stockCars == 0) {
                System.out.println("아무것도 만들지 않았습니다. 예: --items=50000 --depth=6 --plans=1000 "
                        + "--vehicles=125000 --stock-cars=20000");
            }
        };
    }

    private static int number(ApplicationArguments args, String name, int fallback) {
        if (!args.containsOption(name) || args.getOptionValues(name).isEmpty()) {
            return fallback;
        }
        int value = Integer.parseInt(args.getOptionValues(name).get(0));
        if (value < 0) {
            throw new IllegalArgumentException("--" + name + "은 0 이상이어야 합니다: " + value);
        }
        return value;
    }
}
