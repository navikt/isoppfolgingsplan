import com.adarshr.gradle.testlogger.theme.ThemeType

group = "no.nav.syfo"
version = "0.0.1"

val isyfoBackendCommonVersion = "1.3.3"
val budstikkaKontraktVersion = "0.7.0"

val confluentVersion = "8.4.0"
val flywayVersion = "13.15.0"
val hikariVersion = "7.1.0"
val postgresVersion = "42.7.15"
val postgresEmbeddedVersion = "2.2.3"
val postgresRuntimeVersion = "17.9.0"
val kafkaVersion = "4.4.0"
val logbackVersion = "1.6.10"
val logstashEncoderVersion = "9.0"
val micrometerRegistryVersion = "1.18.1"
val jacksonDatatypeVersion = "2.23.1"
val jacksonDatabindVersion = "3.3.1"
val ktorVersion = "3.6.3"
val mockkVersion = "1.14.13"
val nimbusJoseJwtVersion = "10.11.1"

plugins {
    kotlin("jvm") version "2.5.0"
    id("com.gradleup.shadow") version "8.3.8"
    id("org.jlleitschuh.gradle.ktlint") version "15.0.1"
    id("com.adarshr.test-logger") version "4.0.0"
}

repositories {
    mavenCentral()
    maven(url = "https://packages.confluent.io/maven/")
    maven {
        url = uri("https://github-package-registry-mirror.gc.nav.no/cached/maven-release")
    }
}

ktlint {
    version.set("1.0.1")
}

configurations.all {
    exclude(group = "log4j")
    exclude(group = "org.apache.logging.log4j")
}

dependencies {
    implementation(kotlin("stdlib"))
    implementation(kotlin("reflect"))

    implementation("no.nav.syfo:isyfo-backend-common:$isyfoBackendCommonVersion")
    implementation("no.nav.syfo:budstikka-kontrakt:$budstikkaKontraktVersion")

    implementation("io.ktor:ktor-client-apache5:$ktorVersion")
    implementation("io.ktor:ktor-client-content-negotiation:$ktorVersion")
    implementation("io.ktor:ktor-serialization-jackson:$ktorVersion")
    implementation("io.ktor:ktor-server-auth-jwt:$ktorVersion")
    implementation("io.ktor:ktor-server-call-id:$ktorVersion")
    implementation("io.ktor:ktor-server-content-negotiation:$ktorVersion")
    implementation("io.ktor:ktor-server-netty:$ktorVersion")
    implementation("io.ktor:ktor-server-status-pages:$ktorVersion")

    // Logging
    implementation("ch.qos.logback:logback-classic:$logbackVersion")
    implementation("net.logstash.logback:logstash-logback-encoder:$logstashEncoderVersion")

    // Metrics and Prometheus
    implementation("io.ktor:ktor-server-metrics-micrometer:$ktorVersion")
    implementation("io.micrometer:micrometer-registry-prometheus:$micrometerRegistryVersion")

    // Database
    implementation("org.postgresql:postgresql:$postgresVersion")
    implementation("com.zaxxer:HikariCP:$hikariVersion")
    implementation("org.flywaydb:flyway-database-postgresql:$flywayVersion")
    testImplementation("io.zonky.test:embedded-postgres:$postgresEmbeddedVersion")
    testImplementation(platform("io.zonky.test.postgres:embedded-postgres-binaries-bom:$postgresRuntimeVersion"))

    // Kafka
    implementation("org.apache.kafka:kafka_2.13:$kafkaVersion")
    constraints {
        implementation("at.yawk.lz4:lz4-java") {
            version {
                require("1.11.4")
            }
        }
    }

    // (De-)serialization
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-jsr310:$jacksonDatatypeVersion")
    implementation("tools.jackson.core:jackson-databind:$jacksonDatabindVersion")

    implementation("io.confluent:kafka-avro-serializer:$confluentVersion")
    constraints {
        implementation("com.google.guava:guava") {
            version {
                require("33.8.0-jre")
            }
        }
    }

    // Tests
    testImplementation(testFixtures("no.nav.syfo:isyfo-backend-common:$isyfoBackendCommonVersion"))
    testImplementation(kotlin("test"))
    testImplementation("io.ktor:ktor-server-test-host:$ktorVersion")
    testImplementation("io.mockk:mockk:$mockkVersion")
    testImplementation("io.ktor:ktor-client-mock:$ktorVersion")
    testImplementation("com.nimbusds:nimbus-jose-jwt:$nimbusJoseJwtVersion")
}

kotlin {
    jvmToolchain(25)
}

tasks {
    jar {
        manifest.attributes(
            "Main-Class" to "no.nav.syfo.AppKt",
            "Enable-Native-Access" to "ALL-UNNAMED",
        )
    }

    register("printVersion") {
        doLast {
            println(project.version)
        }
    }

    shadowJar {
        mergeServiceFiles()
        archiveBaseName.set("app")
        archiveClassifier.set("")
        archiveVersion.set("")
    }

    test {
        jvmArgs("--enable-native-access=ALL-UNNAMED")
        useJUnitPlatform()
        testlogger {
            theme = ThemeType.STANDARD_PARALLEL
            showFullStackTraces = true
            showPassed = false
        }
    }
}
