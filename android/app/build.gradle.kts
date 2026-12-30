import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    jacoco
}

jacoco { toolVersion = "0.8.14" }

val qualifyRelease =
    providers
        .gradleProperty("vipiReleaseQualification")
        .map { it.toBooleanStrict() }
        .getOrElse(false)
val qualifySourceContext =
    providers
        .gradleProperty("vipiSourceContextQualification")
        .map { it.toBooleanStrict() }
        .getOrElse(false)
val qualifyGroups =
    providers
        .gradleProperty("vipiGroupsQualification")
        .map { it.toBooleanStrict() }
        .getOrElse(false)
val meshBootstrap =
    providers.gradleProperty("VIPI_MESH_BOOTSTRAP").map { it.toBooleanStrict() }.getOrElse(false)

if (meshBootstrap) {
    gradle.taskGraph.whenReady {
        val forbidden = allTasks.firstOrNull { task ->
            task.project == project &&
                (task.name.contains("release", ignoreCase = true) ||
                    task.name.equals("bundle", ignoreCase = true) ||
                    task.name.equals("bundleDebug", ignoreCase = true) ||
                    task.name.endsWith("Bundle") ||
                    task.name.equals("bundleDebugResources", ignoreCase = true) ||
                    task.name.endsWith("ForBundle"))
        }
        if (forbidden != null) {
            throw GradleException(
                "VIPI_MESH_BOOTSTRAP is strictly forbidden on release/bundle builds (task: ${forbidden.path})"
            )
        }
    }
}

val skipBergamotPacks =
    providers.gradleProperty("vipiSkipBergamotPacks").map { it.toBooleanStrict() }.getOrElse(false)
val bergamotManifestFile = rootProject.file("../data/translation/bergamot-v3-manifest.json")
val requestedBergamotPacks = providers.gradleProperty("vipiBergamotPacks").orNull?.trim().orEmpty()
@Suppress("UNCHECKED_CAST")
val bergamotManifestLanguages: List<Map<String, Any>> =
    if (bergamotManifestFile.isFile) {
        (groovy.json.JsonSlurper().parse(bergamotManifestFile) as Map<String, Any>)["languages"]
            as List<Map<String, Any>>
    } else emptyList()
val enabledBergamotLanguages: List<Map<String, Any>> =
    if (requestedBergamotPacks.isEmpty()) emptyList()
    else {
        val byCode = bergamotManifestLanguages.associateBy { it["vipi_code"].toString() }
        val selected =
            if (requestedBergamotPacks.equals("all", ignoreCase = true)) {
                byCode.keys.sorted()
            } else {
                requestedBergamotPacks
                    .split(",")
                    .map { it.trim().lowercase() }
                    .filter { it.isNotEmpty() }
                    .distinct()
            }
        selected.map { code ->
            byCode[code] ?: error("Unknown vipiBergamotPacks code '$code'")
        }
    }
val enabledBergamotPackPaths: List<String> = enabledBergamotLanguages.map {
    ":assetpacks:${it["pack_name"]}"
}

require(!qualifyGroups || qualifySourceContext) {
    "Groups qualification requires isolated debug configuration."
}

// Public auth configuration and private upload-key inputs are supplied by the release environment.
// Missing production inputs must never produce an apparently distributable blank-auth build.
fun releaseInput(property: String, environment: String) =
    providers.gradleProperty(property).orElse(providers.environmentVariable(environment))

val releaseWorkosClientId = releaseInput("vipiWorkosClientId", "VIPI_WORKOS_CLIENT_ID")
val releaseUploadStore = releaseInput("vipiUploadStoreFile", "VIPI_UPLOAD_STORE_FILE")
val releaseUploadStorePassword =
    releaseInput("vipiUploadStorePassword", "VIPI_UPLOAD_STORE_PASSWORD")
val releaseUploadKeyAlias = releaseInput("vipiUploadKeyAlias", "VIPI_UPLOAD_KEY_ALIAS")
val releaseUploadKeyPassword = releaseInput("vipiUploadKeyPassword", "VIPI_UPLOAD_KEY_PASSWORD")
val productionClientId = releaseWorkosClientId.orNull.orEmpty()
val firebaseConfigFile = releaseInput("vipiFirebaseConfigFile", "VIPI_FIREBASE_CONFIG_FILE")
val firebaseConfig: Map<String, String> =
    if (qualifySourceContext || !firebaseConfigFile.isPresent) emptyMap()
    else {
        val document = groovy.json.JsonSlurper().parse(file(firebaseConfigFile.get())) as Map<*, *>
        val project = document["project_info"] as Map<*, *>
        val client =
            (document["client"] as List<*>)
                .map { it as Map<*, *> }
                .single {
                    (((it["client_info"] as Map<*, *>)["android_client_info"] as Map<*, *>)[
                        "package_name"]) == "co.fallsoft.vipi"
                }
        mapOf(
                "PROJECT_ID" to project["project_id"].toString(),
                "SENDER_ID" to project["project_number"].toString(),
                "APP_ID" to (client["client_info"] as Map<*, *>)["mobilesdk_app_id"].toString(),
                "API_KEY" to
                    ((client["api_key"] as List<*>).first() as Map<*, *>)["current_key"].toString(),
            )
            .also { values -> require(values.values.all { it.matches(Regex("[A-Za-z0-9:_-]+")) }) }
    }

require(productionClientId.isEmpty() || productionClientId.matches(Regex("client_[A-Za-z0-9]+"))) {
    "Vipi production WorkOS client ID must be a public client_ identifier."
}

android {
    namespace = "co.fallsoft.vipi"
    compileSdk { version = release(37) { minorApiLevel = 0 } }
    ndkVersion = "29.0.14206865"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    defaultConfig {
        applicationId = "co.fallsoft.vipi"
        minSdk = 29
        targetSdk = 36
        versionCode = 71
        versionName = "1.2.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        externalNativeBuild { cmake { arguments += "-DANDROID_STL=c++_static" } }
        buildConfigField("boolean", "GROUPS_QUALIFICATION", "false")
        buildConfigField("boolean", "FIREBASE_CONFIGURED", firebaseConfig.isNotEmpty().toString())
        buildConfigField(
            "boolean",
            "DEFAULT_FULL_IMMERSION",
            providers
                .gradleProperty("vipiFullImmersionReview")
                .map { it.toBooleanStrict() }
                .getOrElse(false)
                .toString(),
        )
        for (key in listOf("PROJECT_ID", "SENDER_ID", "APP_ID", "API_KEY")) buildConfigField(
            "String",
            "FIREBASE_$key",
            "\"${firebaseConfig[key].orEmpty()}\"",
        )
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    signingConfigs {
        create("productionUpload") {
            releaseUploadStore.orNull?.takeIf { it.isNotBlank() }?.let { storeFile = file(it) }
            storePassword = releaseUploadStorePassword.orNull
            keyAlias = releaseUploadKeyAlias.orNull
            keyPassword = releaseUploadKeyPassword.orNull
        }
    }
    // Opt-in, separately installed qualification of the optimized release path.
    // The local debug certificate is never configured for a normal release.
    buildTypes {
        getByName("debug") {
            val enableCoverage =
                providers.gradleProperty("vipiCoverage").map { it.toBoolean() }.getOrElse(false)
            enableUnitTestCoverage = enableCoverage
            enableAndroidTestCoverage = enableCoverage
            buildConfigField("boolean", "GROUPS_QUALIFICATION", qualifyGroups.toString())
            buildConfigField("boolean", "VIPI_MESH_BOOTSTRAP", meshBootstrap.toString())
            if (qualifySourceContext)
                applicationIdSuffix =
                    when {
                        qualifyGroups -> ".groupsqa"
                        providers
                            .gradleProperty("vipiTutorialQualification")
                            .map { it.toBooleanStrict() }
                            .getOrElse(false) -> ".tutorialqa"
                        else -> ".sourcecontextqa"
                    }
            buildConfigField(
                "String",
                "WORKOS_CLIENT_ID",
                "\"${productionClientId.ifBlank { "client_01M5S2CDSQ8F7FEX26G3CY9VS1" }}\"",
            )
            providers.gradleProperty("vipiQaAbi").orNull?.let {
                require(it in setOf("x86_64", "arm64-v8a"))
                ndk.abiFilters.add(it)
            }
        }
        getByName("release") {
            // Optional phone-delivery slice; normal release/store builds retain all ABIs.
            providers.gradleProperty("vipiReleaseAbi").orNull?.let {
                require(it == "arm64-v8a") { "Only the reviewed arm64 phone slice is supported." }
                ndk.abiFilters.add(it)
            }
            buildConfigField("String", "WORKOS_CLIENT_ID", "\"$productionClientId\"")
            buildConfigField("boolean", "VIPI_MESH_BOOTSTRAP", "false")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
            signingConfig = signingConfigs.getByName("productionUpload")
            if (qualifyRelease) {
                applicationIdSuffix = ".qualification"
                signingConfig = signingConfigs.getByName("debug")
                providers.gradleProperty("vipiQaAbi").orNull?.let {
                    require(it in setOf("x86_64", "arm64-v8a"))
                    ndk.abiFilters.add(it)
                }
            }
        }
    }
    sourceSets.getByName("androidTest").assets.srcDir("../../qa/backup")
    sourceSets.getByName("androidTest").assets.srcDir("../../qa/protocol")
    if (enabledBergamotPackPaths.isNotEmpty()) {
        assetPacks += enabledBergamotPackPaths
    }
    packaging {
        // Upstream ships JNI testing binaries and desktop natives alongside the
        // mobile implementation. They are not part of the Android runtime.
        jniLibs.excludes += "**/libsignal_jni_testing.so"
        resources.excludes += setOf("**/*.dll", "**/*.dylib", "**/*.so")
        resources.merges +=
            setOf("META-INF/LICENSE.md", "META-INF/NOTICE.md", "META-INF/CONTRIBUTORS.md")
        resources.merges += setOf("META-INF/LICENSE", "META-INF/NOTICE", "META-INF/DEPENDENCIES")
    }
    lint {
        abortOnError = true
        // Callback-scoped LocalContext string lookups and the non-AppCompat platform TextView
        // (StableImmersionText) are intentional; keep MissingTranslation, StringFormatInvalid,
        // security, manifest, WorkManager, and resource correctness checks fatal.
        disable += setOf("LocalContextGetResourceValueCall", "AppCompatCustomView")
    }
    testCoverage { jacocoVersion = "0.8.14" }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

// ML Kit handles personal text. Keep historical lookup catalogs out of the translation path.
// The separate tour uses an authored multilingual lesson and local speech.
val clientResourceOutput =
    objects.directoryProperty().apply {
        set(layout.buildDirectory.dir("generated/clientResources"))
    }
val stageClientResources =
    tasks.register<Sync>("stageClientResources") {
        // Live pinyin transliteration data, not a message translation catalog.
        from("../../data/tutorial/coffee-lesson.json") { into("tutorial") }
        from("../../data/readings") {
            include(
                "chinese-ordinary.json",
                "arabic-vocalized.tsv.gz",
                "thai-reading.tsv.gz",
                "persian-reading.tsv.gz",
                "urdu-reading.tsv.gz",
                "hebrew-reading.tsv.gz",
            )
            into("readings")
        }
        from("../../data/scriptcore") {
            include(
                "indicxlit-encoder.int8.onnx",
                "indicxlit-decoder.int8.onnx",
                "indicxlit-vocab.json",
                "indic-lexicon.tsv.gz",
                "slavic-greek-lexicon.tsv.gz",
                "scriptcore-rules.json",
            )
            into("scriptcore")
        }
        from("../../data/vision") {
            include(
                "vocab-packs.json",
                "provenance.json",
                "core.fp16.bin",
                "food.fp16.bin",
                "animals_nature.fp16.bin",
                "clothing_carry.fp16.bin",
                "hobbies_sports.fp16.bin",
            )
            into("vision")
        }
        from("../../data/translation") {
            include("bergamot-v3-manifest.json")
            into("translation")
        }
        from("../../data/grammar") {
            include("grammar-catalog-v1.json")
            into("grammar")
        }
        from("../../data/slang") {
            include("slang-catalog-v1.json")
            into("slang")
        }
        from("../../data/browser") {
            include("vipi-immersion-dom.js")
            into("browser")
        }
        from(rootProject.file("LICENSE")) { into("licenses/vipi") }
        from(rootProject.file("NOTICE")) { into("licenses/vipi") }
        into(clientResourceOutput)
    }

abstract class StageSpeechResourcesTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val manifestFile: RegularFileProperty

    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun stage() {
        val target = outputDir.file("speech/neural-voices.json").get().asFile
        target.parentFile.mkdirs()
        manifestFile.get().asFile.copyTo(target, overwrite = true)
    }
}

val stageSpeechResources =
    tasks.register<StageSpeechResourcesTask>("stageSpeechResources") {
        manifestFile.set(rootProject.file("../data/speech/neural-voices.json"))
        outputDir.set(layout.buildDirectory.dir("generated/speechResources"))
    }

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(stageClientResources) {
        clientResourceOutput
    }
    variant.sources.resources?.addGeneratedSourceDirectory(
        stageSpeechResources,
        StageSpeechResourcesTask::outputDir,
    )
}

val verifyBergamotAssetPacks =
    tasks.register("verifyBergamotAssetPacks") {
        group = "verification"
        description =
            "Verify every enabled Play Asset Delivery Bergamot pack contains its manifest files."
        doLast {
            if (enabledBergamotLanguages.isEmpty()) return@doLast
            for (entry in enabledBergamotLanguages) {
                val code = entry["vipi_code"].toString()
                val packName = entry["pack_name"].toString()
                val packAssets =
                    rootProject.file("assetpacks/$packName/src/main/assets/bergamot/$code")
                @Suppress("UNCHECKED_CAST")
                val directions = entry["directions"] as Map<String, Map<String, Any>>
                for ((dirKey, dirSpec) in directions) {
                    @Suppress("UNCHECKED_CAST")
                    val files = dirSpec["files"] as List<Map<String, Any>>
                    for (fileSpec in files) {
                        val fileName = fileSpec["name"].toString()
                        val expectedBytes = (fileSpec["decompressed_bytes"] as Number).toLong()
                        val expectedSha256 =
                            fileSpec["decompressed_sha256"].toString().trim().lowercase()
                        require(expectedSha256.length == 64) {
                            "Invalid manifest SHA-256 for Bergamot PAD file $code/$dirKey/$fileName"
                        }
                        val target = packAssets.resolve("$dirKey/$fileName")
                        check(target.isFile && target.length() == expectedBytes) {
                            "Missing or incomplete Bergamot PAD file ${target.path} " +
                                "(expected $expectedBytes bytes). Run " +
                                "scripts/fetch-bergamot-packs.py --fetch --languages $code first."
                        }
                        val digest = MessageDigest.getInstance("SHA-256")
                        target.inputStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                digest.update(buffer, 0, read)
                            }
                        }
                        val actualSha256 = digest.digest().joinToString("") { "%02x".format(it) }
                        check(actualSha256 == expectedSha256) {
                            "Corrupt Bergamot PAD file ${target.path}: SHA-256 mismatch " +
                                "(expected $expectedSha256, actual $actualSha256). Re-run " +
                                "scripts/fetch-bergamot-packs.py --fetch --languages $code."
                        }
                    }
                }
            }
        }
    }

tasks.named("preBuild") {
    dependsOn(stageClientResources, stageSpeechResources)
    if (enabledBergamotLanguages.isNotEmpty()) {
        dependsOn(verifyBergamotAssetPacks)
    }
}

val verifyProductionRelease =
    tasks.register("verifyProductionRelease") {
        group = "verification"
        description =
            "Reject production release builds without explicit auth and upload signing configuration."
        doLast {
            check(!qualifySourceContext) {
                "Source-context qualification is a debug-only isolated package."
            }
            check(!qualifyGroups) { "Groups qualification is never a release configuration." }
            check(!meshBootstrap) {
                "VIPI_MESH_BOOTSTRAP is strictly forbidden on release/bundle builds."
            }
            if (qualifyRelease) return@doLast
            check(productionClientId.isNotBlank()) {
                "Set VIPI_WORKOS_CLIENT_ID (or vipiWorkosClientId) to the production public WorkOS client ID."
            }
            // Existing legacy sessions keep their own authority. New sign-ins must use the
            // shared production client that the deployed service accepts.
            check(productionClientId == "client_01M7N9Y2DGSJJVT1ZV6TY7DTZ4") {
                "Select the shared Fallible Software Vipi production sign-in client."
            }
            check(!providers.gradleProperty("vipiQaAbi").isPresent) {
                "vipiQaAbi is a qualification-only option; omit it for production release."
            }
            check(firebaseConfig["PROJECT_ID"] == "mambo-vipi-4f569") {
                "Set VIPI_FIREBASE_CONFIG_FILE to Vipi's registered Android Firebase configuration."
            }
            val store = releaseUploadStore.orNull?.takeIf { it.isNotBlank() }?.let { file(it) }
            check(store != null && store.isFile && store.canRead()) {
                "Set VIPI_UPLOAD_STORE_FILE (or vipiUploadStoreFile) to the readable production upload keystore."
            }
            check(
                listOf(releaseUploadStorePassword, releaseUploadKeyAlias, releaseUploadKeyPassword)
                    .all { !it.orNull.isNullOrBlank() }
            ) {
                "Supply the production upload keystore password, key alias and key password through the release environment."
            }
            if (!skipBergamotPacks) {
                check(
                    enabledBergamotLanguages.size == bergamotManifestLanguages.size &&
                        bergamotManifestLanguages.isNotEmpty()
                ) {
                    "Production release bundles must include all ${bergamotManifestLanguages.size} " +
                        "Bergamot Play Asset Delivery packs (-PvipiBergamotPacks=all), or explicitly " +
                        "pass -PvipiSkipBergamotPacks=true."
                }
            }
        }
    }

tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(verifyProductionRelease) }

val jacocoClassExcludes =
    listOf("**/R.class", "**/R$*.class", "**/BuildConfig.*", "**/Manifest*.*", "**/*Test*.*")

fun registerAppJacocoReport(taskName: String, includeAndroidTestEc: Boolean) {
    tasks.register<JacocoReport>(taskName) {
        dependsOn("compileDebugKotlin", "compileDebugJavaWithJavac")
        mustRunAfter("testDebugUnitTest")
        group = "verification"
        description =
            if (includeAndroidTestEc)
                "Generate merged unit + instrumented JaCoCo coverage report for debug."
            else "Generate JVM unit test JaCoCo coverage report for debug."
        reports {
            xml.required.set(true)
            html.required.set(false)
        }
        val kotlinClasses =
            layout.buildDirectory.dir(
                "intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes"
            )
        val javaClasses =
            layout.buildDirectory.dir("intermediates/javac/debug/compileDebugJavaWithJavac/classes")
        classDirectories.setFrom(
            files(
                kotlinClasses.map { dir ->
                    fileTree(dir) { exclude(jacocoClassExcludes) }
                },
                javaClasses.map { dir ->
                    fileTree(dir) { exclude(jacocoClassExcludes) }
                },
            )
        )
        sourceDirectories.setFrom(files("src/main/java"))
        executionData.setFrom(
            fileTree(layout.buildDirectory) {
                include("outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec")
                if (includeAndroidTestEc) {
                    include("outputs/code_coverage/debugAndroidTest/connected/**/*.ec")
                }
            }
        )
    }
}

registerAppJacocoReport("jacocoDebugUnitTestReport", includeAndroidTestEc = false)

registerAppJacocoReport("jacocoDebugMergedReport", includeAndroidTestEc = true)

dependencies {
    implementation("com.android.installreferrer:installreferrer:2.2")
    implementation("com.android.billingclient:billing-ktx:9.1.0")
    implementation("com.google.android.play:review:2.0.2")
    implementation("com.google.android.play:asset-delivery:2.3.0")
    implementation("com.google.android.play:integrity:1.6.0")
    implementation("com.google.firebase:firebase-messaging:26.0.1")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation("androidx.lifecycle:lifecycle-process:2.10.0")
    implementation("com.atilika.kuromoji:kuromoji-ipadic:0.9.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    implementation(project(":core"))
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.google.mlkit:genai-prompt:1.0.0")
    implementation("com.google.mlkit:language-id:17.0.6")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-chinese:16.0.1")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-japanese:16.0.1")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-korean:16.0.1")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-devanagari:16.0.1")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.24.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.workos:workos-android:0.4.0")
    implementation("androidx.browser:browser:1.9.0")
    implementation("androidx.webkit:webkit:1.12.1")
    val cameraxVersion = "1.6.2"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-video:$cameraxVersion")
    implementation("androidx.camera:camera-compose:$cameraxVersion")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.11.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    implementation("org.signal:libsignal-android:0.105.0")
    implementation("io.getstream:stream-webrtc-android:1.3.10")
}
