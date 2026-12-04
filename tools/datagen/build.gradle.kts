plugins {
    java
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.dependency.management)
}

// 대량 데이터 생성 CLI(요구사항 8.2). 성능 측정용 DB에 품목·BOM·계획·차량·LOT 사용 이력을 JDBC batch insert로 넣는다.
// 부품다있소의 코드를 쓰지 않고 테이블에 직접 넣는다. 스키마는 부품다있소가 먼저 만들어 둔 것(Flyway)을 쓴다.
dependencies {
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    runtimeOnly("com.mysql:mysql-connector-j")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:mysql")
    // 테스트에서만: 부품다있소의 마이그레이션(db/migration)으로 빈 DB에 스키마와 시드를 만든다.
    testImplementation(project(":apps:partflow-api"))
    testImplementation("org.flywaydb:flyway-core")
    testImplementation("org.flywaydb:flyway-mysql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar") {
    archiveFileName.set("datagen.jar")
}

tasks.named<Jar>("jar") {
    enabled = false
}
