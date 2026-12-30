plugins { kotlin("jvm") version "2.4.21"; application }
repositories { mavenCentral(); google() }
dependencies { implementation("org.json:json:20240303") }
application { mainClass.set("MainKt") }
kotlin { sourceSets["main"].kotlin.srcDir("build/shims") }
