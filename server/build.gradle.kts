plugins { kotlin("jvm"); application }
kotlin { jvmToolchain(17) }
application { mainClass.set("com.jchuang.big2.server.ServerKt") }
dependencies {
    implementation(project(":game-core"))
    implementation("io.ktor:ktor-server-netty-jvm:2.3.13")
    implementation("io.ktor:ktor-server-websockets-jvm:2.3.13")
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("ch.qos.logback:logback-classic:1.4.14")
    testImplementation("junit:junit:4.13.2")
}
