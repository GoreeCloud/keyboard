buildscript {
    dependencies {
        // Build tools only; none of these ship in the keyboard. The Android plugin
        // still requests versions with published advisories, so require fixed ones.
        // Remove an entry once the plugin itself requests a fixed version.
        constraints {
            listOf("buffer", "codec", "codec-http", "codec-http2", "codec-socks", "common", "handler",
                "handler-proxy", "resolver", "transport", "transport-native-unix-common").forEach {
                add("classpath", "io.netty:netty-$it:4.1.142.Final")
            }
            listOf("bcprov", "bcpkix", "bcutil").forEach { add("classpath", "org.bouncycastle:$it-jdk18on:1.87") }
            add("classpath", "org.bitbucket.b_c:jose4j:0.9.7")
            add("classpath", "org.jdom:jdom2:2.0.6.1")
            add("classpath", "org.apache.commons:commons-compress:1.28.0")
            add("classpath", "com.google.guava:guava:33.8.0-jre")
        }
    }
}
plugins {
    id("com.android.application") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
