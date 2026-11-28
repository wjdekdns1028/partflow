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
        tasks.withType<Test> {
            useJUnitPlatform()
        }
    }
}
