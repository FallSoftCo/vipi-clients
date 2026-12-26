plugins {
    id("org.jetbrains.kotlin.jvm")
    jacoco
}

jacoco { toolVersion = "0.8.14" }

kotlin {
    jvmToolchain(17)
    compilerOptions { allWarningsAsErrors.set(true) }
}

tasks.named<JacocoReport>("jacocoTestReport") {
    dependsOn(tasks.named("test"))
    reports {
        xml.required.set(true)
        html.required.set(false)
    }
}

tasks.named<Copy>("processResources") {
    from("../../data/mirror") {
        include("core-pack-v3.json.gz")
        into("mirror")
    }
    from("../../data/horizon") {
        include(
            "buildings-pack-v1.json.gz",
            "world-geo-biomes-v1.json.gz",
            "connectors-pack-v1.json.gz",
            "place-scenes-v1.json.gz",
            "place-scenes-manifest-v1.json",
            "place-scenes-shard-02.json.gz",
            "place-scenes-shard-03.json.gz",
            "place-scenes-shard-04.json.gz",
            "place-scenes-shard-05.json.gz",
        )
        into("horizon")
    }
}

tasks.named<Copy>("processTestResources") {
    from("../../data/readings") {
        include(
            "arabic-vocalized.tsv.gz",
            "thai-reading.tsv.gz",
            "persian-reading.tsv.gz",
            "urdu-reading.tsv.gz",
            "hebrew-reading.tsv.gz",
        )
        into("readings")
    }
}

dependencies { testImplementation("junit:junit:4.13.2") }
