// The shared Java libraries of the portal apps, one Gradle build, one module per purpose. Each module has its own
// version (gradle.properties of the module) and its own release tag (javanix-common-<name>-vX.Y.Z); see
// docs/decisions/shared-java-library.md and docs/runbooks/publish-java-libs.md.
rootProject.name = "javanix-shared"

include("javanix-common-identity", "javanix-common-web", "javanix-common-testkit")

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}
