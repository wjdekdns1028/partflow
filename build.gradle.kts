plugins {
    java
    alias(libs.plugins.spring.boot) apply false
    alias(libs.plugins.spring.dependency.management) apply false
}

// 앱 사이 공유 코드는 두지 않는다(요구사항 2.3). 여기에는 공통 빌드 설정만 둔다.
subprojects {
    group = "com.daun"
    version = "0.1.0"

    repositories {
        mavenCentral()
    }

    plugins.withType<JavaPlugin> {
        extensions.configure<JavaPluginExtension> {
            toolchain {
                languageVersion.set(JavaLanguageVersion.of(21))
            }
        }
        // 커버리지(요구사항 8.1): 테스트 뒤에 build/reports/jacoco/에 리포트를 만든다. 빌드를 실패시키는 기준은 걸지 않는다.
        apply(plugin = "jacoco")
        tasks.withType<Test> {
            useJUnitPlatform()
            finalizedBy(tasks.withType<JacocoReport>())
        }
        tasks.withType<JacocoReport> {
            reports {
                xml.required.set(true)
                html.required.set(true)
            }
        }
    }
}
