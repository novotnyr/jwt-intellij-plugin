import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType

plugins {
    id("java")
    id("org.jetbrains.kotlin.jvm") version "2.4.21"
    id("org.jetbrains.intellij.platform") version "2.20.1"
}

group = "com.github.novotnyr"
version = "0.31-SNAPSHOT"

repositories {
    mavenCentral()
    intellijPlatform {
        defaultRepositories()
    }
}

dependencies {
    implementation("org.jspecify:jspecify:1.0.0")
    implementation("com.fasterxml.jackson.core:jackson-databind:2.21.2")
    implementation("com.auth0:java-jwt:4.5.1")
    implementation("org.ocpsoft.prettytime:prettytime:4.0.2.Final")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.83")

    testImplementation("junit:junit:4.13.2")
    testUiImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testUiRuntimeOnly("org.junit.platform:junit-platform-launcher")

    intellijPlatform {
        intellijIdeaCommunity("2024.3")
        bundledPlugin("com.intellij.modules.json")
        testFramework(TestFrameworkType.Platform)
    }
}

intellijPlatform {
    pluginConfiguration {
        changeNotes = """
            <ul>
                <li>Improved the payload claim context menu</li>
                <li>Provide a proper plugin icon</li>
            </ul>
        """.trimIndent()
    }
    publishing {
        token = project.property("intellijPublishToken") as String
    }
    buildSearchableOptions = false
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

tasks.named<Test>("testUi") {
    systemProperty("allure.results.directory", layout.buildDirectory.dir("allure-results/testUi").get().asFile)
}

intellijPlatformTesting {
    runIde {
        register("runIde261") {
            type = IntelliJPlatformType.IntellijIdea
            version = "2026.1"
        }
        register("runIde263") {
            type = IntelliJPlatformType.IntellijIdea
            version = "2026.3"
        }
    }
    testIde {
        register("testIde263") {
            type = IntelliJPlatformType.IntellijIdea
            version = "2026.3"
            testFramework(TestFrameworkType.Platform)
        }
    }
}
