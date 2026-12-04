plugins {
    java
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.dependency.management)
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-websocket")
    implementation(libs.springdoc.webmvc.ui)
    implementation(libs.mybatis.spring.boot)
    implementation("org.springframework.boot:spring-boot-starter-batch")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-mysql")
    runtimeOnly("com.mysql:mysql-connector-j")
    // 지표를 Prometheus 형식으로 내보낸다(/actuator/prometheus, 요구사항 8.3)
    runtimeOnly("io.micrometer:micrometer-registry-prometheus")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:junit-jupiter")
    testImplementation("org.testcontainers:mysql")
    testImplementation("org.springframework.batch:spring-batch-test")
    // 연계 테스트에서만 가상 ERP를 같은 JVM에 띄운다. 운영 코드는 mock-erp를 모르고 HTTP로만 통신한다.
    testImplementation(project(":apps:mock-erp"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// 실행용 jar 이름을 고정한다(Dockerfile이 이 이름으로 복사한다).
tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar") {
    archiveFileName.set("partflow-api.jar")
}

// 일반 jar도 만든다: 시뮬레이터의 완주 테스트가 테스트에서만 이 앱을 같은 JVM에 띄운다.
tasks.named<Jar>("jar") {
    archiveClassifier.set("plain")
}
