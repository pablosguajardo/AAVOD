pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.10.0"
}
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        // GeckoView (motor de Firefox): solo para la prueba de Netflix en modo desarrollador.
        // Gradle no confia en el certificado de maven.mozilla.org en esta red (Zscaler, PKIX), asi que los archivos
        // (pom, module, aar) se bajaron con curl a ~/.m2/repository/org/mozilla/geckoview/geckoview/<version>/.
        mavenLocal {
            content { includeGroup("org.mozilla.geckoview") }
        }
    }
}
rootProject.name = "AA Video on Demand"
include(":app")
