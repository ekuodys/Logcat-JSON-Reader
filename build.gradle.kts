
plugins {
    id("org.jetbrains.kotlin.jvm") version "2.3.0"
    id("org.jetbrains.intellij.platform") version "2.16.0"
}

group = "com.logcatjsonreader"
version = "0.1.0"

repositories {
    mavenCentral()
    intellijPlatform { defaultRepositories() }
}

dependencies {
    intellijPlatform {
        // Build against the locally installed Android Studio (override with -PstudioPath=...)
        local(providers.gradleProperty("studioPath").orElse("/Users/ekuodys/Applications/Android Studio.app"))
    }
    implementation("com.google.code.gson:gson:2.11.0")
    testImplementation("junit:junit:4.13.2")
}

intellijPlatform {
    pluginConfiguration {
        name = "Logcat JSON Reader"
        ideaVersion {
            sinceBuild = "262"
        }
    }
}
