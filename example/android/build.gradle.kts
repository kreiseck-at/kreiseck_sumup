// Tap to Pay auf Android: -PkreiseckSumupTapToPay=true plus Zugang (siehe README).
val tapToPay = (findProperty("kreiseckSumupTapToPay") as String?) == "true"

allprojects {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://maven.sumup.com/releases") }
        if (tapToPay) {
            maven {
                url = uri("https://tap-to-pay-sdk.fleet.live.sumup.net/")
                credentials {
                    username = findProperty("kreiseckSumupTtpMavenUser") as String?
                    password = findProperty("kreiseckSumupTtpMavenPassword") as String?
                }
                content {
                    includeGroup("com.sumup.tap-to-pay")
                    includeGroup("ca.amadis.agnos")
                }
            }
        }
    }
}

val newBuildDir: Directory =
    rootProject.layout.buildDirectory
        .dir("../../build")
        .get()
rootProject.layout.buildDirectory.value(newBuildDir)

subprojects {
    val newSubprojectBuildDir: Directory = newBuildDir.dir(project.name)
    project.layout.buildDirectory.value(newSubprojectBuildDir)
}
subprojects {
    project.evaluationDependsOn(":app")
}

tasks.register<Delete>("clean") {
    delete(rootProject.layout.buildDirectory)
}
