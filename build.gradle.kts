buildscript {
    repositories { google(); mavenCentral() }
    dependencies {
        // O Android Gradle Plugin 9 já traz o Kotlin; aqui só se fixa a versão, igual à do plugin do Compose.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
    }
}

plugins {
    id("com.android.application") version "9.5.1" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
