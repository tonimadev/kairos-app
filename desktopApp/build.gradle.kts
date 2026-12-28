import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.jetbrains.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(project(":shared"))
}

compose.desktop {
    application {
        mainClass = "digital.tonima.kairos.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb)
            packageName = "Kairos"
            packageVersion =
                (
                    System.getenv("APP_VERSION_NAME")?.takeIf { it.isNotBlank() }
                        ?: findProperty("APP_VERSION_NAME")?.toString()
                        ?: rootProject.extra["APP_VERSION_NAME"].toString()
                )
            vendor = "Tonima Digital"
            description = "Kairós - Calendar Alarms & AI Assistant"
            modules(
                "java.desktop",
                "java.logging",
                "java.naming",
                "java.net.http",
                "java.prefs",
                "jdk.crypto.ec",
                "jdk.httpserver",
            )

            macOS {
                bundleID = "digital.tonima.kairos"
                dockName = "Kairós"
                iconFile.set(project.file("icons/kairos.icns"))
                infoPlist {
                    extraKeysRawXml =
                        """
                        <key>NSCalendarsUsageDescription</key>
                        <string>Kairos reads your calendars to schedule unmissable event alarms.</string>
                        <key>NSCalendarsFullAccessUsageDescription</key>
                        <string>Kairos reads and creates calendar events to schedule alarms.</string>
                        """.trimIndent()
                }
            }
            windows {
                iconFile.set(project.file("icons/kairos.ico"))
                menuGroup = "Kairos"
                perUserInstall = true
                upgradeUuid = "8f4b2c1a-9d3e-4e5a-b6f7-1a2b3c4d5e6f"
            }
            linux {
                iconFile.set(project.file("icons/kairos.png"))
                shortcut = true
                menuGroup = "Office;Calendar;"
            }
        }
    }
}

val generatedOAuthDir = layout.buildDirectory.dir("generated/oauth-resources")

val generateOAuthConfig =
    tasks.register("generateOAuthConfig") {
        val outputDir = generatedOAuthDir
        val localFile = rootProject.file("local.properties")
        val envClientId = providers.environmentVariable("GOOGLE_DESKTOP_CLIENT_ID")
        val envClientSecret = providers.environmentVariable("GOOGLE_DESKTOP_CLIENT_SECRET")
        outputs.dir(outputDir)

        doLast {
            val localProps = Properties()
            if (localFile.exists()) {
                FileInputStream(localFile).use { localProps.load(it) }
            }
            val clientId =
                envClientId.orNull?.takeIf { it.isNotBlank() }
                    ?: localProps.getProperty("GOOGLE_DESKTOP_CLIENT_ID").orEmpty()
            val clientSecret =
                envClientSecret.orNull?.takeIf { it.isNotBlank() }
                    ?: localProps.getProperty("GOOGLE_DESKTOP_CLIENT_SECRET").orEmpty()

            val outFile = outputDir.get().file("kairos-oauth.properties").asFile
            outFile.parentFile.mkdirs()
            outFile.writeText(
                "google.desktop.client.id=$clientId\ngoogle.desktop.client.secret=$clientSecret\n",
                Charsets.UTF_8,
            )
        }
    }

sourceSets["main"].resources.srcDir(generatedOAuthDir)

tasks.named("processResources") {
    dependsOn(generateOAuthConfig)
}
