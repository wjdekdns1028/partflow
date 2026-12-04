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

// 효과 비교(FR-KPI-11): 시드마다 BASELINE(배수 1.1, 1.3)과 PARTFLOW를 돌려 reports/compare.md를 만든다.
// 부품다있소와 테스트용 MySQL을 같은 JVM에 띄우므로 테스트 클래스패스를 쓰고, Docker가 필요하다. CI에서는 돌리지 않는다.
//   ./gradlew compare                       기본: 시드 42~51, 가상 30일
//   ./gradlew compare -Pseeds=42 -Pdays=7   짧게
//   ./gradlew compare -Pbundle              기본 시드의 BASELINE 리포트를 시뮬레이터에 동봉(src/main/resources/baseline)
tasks.register<JavaExec>("compare") {
    group = "verification"
    description = "BASELINE과 PARTFLOW를 같은 시드로 돌려 KPI를 비교한다"
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.daun.simulator.compare.CompareRunner")
    workingDir = rootDir
    val commit = providers.exec { commandLine("git", "rev-parse", "--short", "HEAD") }.standardOutput.asText
    val bundleDir = layout.projectDirectory.dir("src/main/resources/baseline").asFile.absolutePath
    val bundle = providers.gradleProperty("bundle").isPresent
    args(
        "--seeds=" + (providers.gradleProperty("seeds").orNull ?: "42-51"),
        "--days=" + (providers.gradleProperty("days").orNull ?: "30"),
        "--out=reports",
    )
    argumentProviders.add(CommandLineArgumentProvider {
        listOf("--commit=" + commit.get().trim()) + if (bundle) listOf("--bundle=$bundleDir") else emptyList()
    })
}
