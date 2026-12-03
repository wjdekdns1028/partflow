plugins {
    java
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.spring.dependency.management)
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-actuator")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    // 완주 테스트에서만 부품다있소를 같은 JVM에 띄운다. 운영 코드(main)는 부품다있소를 모르고 HTTP로만 통신한다.
    // 여기를 implementation으로 바꾸지 않는다(시뮬레이터는 부품다있소의 클래스와 DB에 의존하지 않는다).
    testImplementation(project(":apps:partflow-api"))
    testImplementation("org.testcontainers:mysql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// 실행용 jar 이름을 고정한다(Dockerfile이 이 이름으로 복사한다).
tasks.named<org.springframework.boot.gradle.tasks.bundling.BootJar>("bootJar") {
    archiveFileName.set("simulator.jar")
}

tasks.named<Jar>("jar") {
    enabled = false
}

tasks.named<Test>("test") {
    // 완주 테스트의 결과(에러 건수, 생산 대수, 라인 정지 횟수 등)를 빌드 로그에도 남긴다.
    testLogging {
        showStandardStreams = false
        events("failed")
    }
}
