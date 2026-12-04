// Shared configuration of the library modules. There are no convention plugins: one build, one place.
subprojects {
    apply(plugin = "java-library")
    apply(plugin = "maven-publish")

    group = "com.javanix.portal"
    // version: gradle.properties of the module; CI overrides it with -Pversion=X.Y.Z from the release tag

    extensions.configure<JavaPluginExtension> {
        toolchain.languageVersion = JavaLanguageVersion.of(25)
        withSourcesJar()
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.compilerArgs.add("-parameters")
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }

    extensions.configure<PublishingExtension> {
        publications {
            create<MavenPublication>("maven") {
                from(components["java"])
                pom {
                    name = project.name
                    description = "Shared code of the Javanix portal apps (${project.name})."
                    url = "https://github.com/davydov-vyacheslav/javanix-infrastructure/tree/main/shared/${project.name}"
                    licenses {
                        license {
                            name = "GNU Affero General Public License v3.0 or later"
                            url = "https://www.gnu.org/licenses/agpl-3.0.txt"
                        }
                    }
                    scm {
                        url = "https://github.com/davydov-vyacheslav/javanix-infrastructure"
                        connection = "scm:git:https://github.com/davydov-vyacheslav/javanix-infrastructure.git"
                    }
                }
            }
        }
        repositories {
            // -PpagesDir=<directory of the Maven repository on the GitHub Pages branch>; the default is for local trials
            maven {
                name = "pages"
                url = uri(providers.gradleProperty("pagesDir").orElse(rootProject.layout.buildDirectory.dir("pages-repo").map { it.asFile.absolutePath }))
            }
        }
    }
}
