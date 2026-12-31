plugins { id("com.android.application"); kotlin("android"); id("org.jetbrains.kotlin.plugin.compose") }
android {
    namespace = "com.jchuang.big2"
    compileSdk = 35
    defaultConfig { applicationId = "com.jchuang.big2"; minSdk = 26; targetSdk = 35; versionCode = 5; versionName = "0.2.0" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { compose = true; buildConfig = true }
    buildTypes {
        getByName("debug") { buildConfigField("String", "TEST_HOST", "\"${providers.gradleProperty("big2TestHost").getOrElse("127.0.0.1")}\"") }
        getByName("release") { buildConfigField("String", "TEST_HOST", "\"\"") }
    }
    sourceSets.getByName("debug").res.srcDir(layout.buildDirectory.dir("generated/debug-network"))
}
val debugNetwork = tasks.register("generateDebugNetwork") {
    val host = providers.gradleProperty("big2TestHost").getOrElse("127.0.0.1")
    inputs.property("host", host)
    val output = layout.buildDirectory.file("generated/debug-network/xml/debug_network.xml")
    outputs.file(output)
    doLast {
        require(host.matches(Regex("[A-Za-z0-9.-]+")))
        output.get().asFile.apply { parentFile.mkdirs(); writeText("<network-security-config><base-config cleartextTrafficPermitted=\"false\"/><domain-config cleartextTrafficPermitted=\"true\"><domain includeSubdomains=\"false\">127.0.0.1</domain><domain includeSubdomains=\"false\">localhost</domain><domain includeSubdomains=\"false\">10.0.2.2</domain><domain includeSubdomains=\"false\">$host</domain></domain-config></network-security-config>") }
    }
}
tasks.matching { it.name == "preDebugBuild" }.configureEach { dependsOn(debugNetwork) }
kotlin { jvmToolchain(17) }
dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation(project(":game-core"))
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.3")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("io.ktor:ktor-client-okhttp-jvm:2.3.13")
    implementation("io.ktor:ktor-client-websockets-jvm:2.3.13")
    implementation("com.google.code.gson:gson:2.11.0")
}
