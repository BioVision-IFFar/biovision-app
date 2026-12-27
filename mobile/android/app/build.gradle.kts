plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

val policySource = rootProject.layout.projectDirectory.file("../../politicas/app/POLITICA.md")
val ownLicense = rootProject.file("../../LICENSE")
val ownLicenseNotice = rootProject.file("../../politicas/app/BioVision-AVISO.txt")
val thirdPartyNotices = rootProject.file("../../politicas/app/Tecnologias Externas/licencas")
val photoCredits = rootProject.file("../../politicas/app/Fotos/creditos-runtime.json")
val cc0StagingDir = rootProject.file("../../scripts/cc0_pipeline/staging")
val cc0StagingCredits = cc0StagingDir.resolve("credits_inventory.json")
val generatedLegalAssets = layout.buildDirectory.dir("generated/legalAssets")
val generateLegalDocuments = tasks.register("generateLegalDocuments") {
    group = "documentation"
    description = "Generate bundled legal documents from the single BioVision policy source."
    inputs.file(policySource)
    inputs.file(ownLicense)
    inputs.file(ownLicenseNotice)
    inputs.file(photoCredits)
    inputs.file(cc0StagingCredits).optional()
    inputs.files(fileTree(thirdPartyNotices) { include("*.txt", "fontes.json") })
    outputs.dir(generatedLegalAssets)
    doLast {
        val source = policySource.asFile.readText(Charsets.UTF_8)
        val documents = listOf("pt", "en", "es").associateWith { language ->
            val start = "<!-- public:$language:start -->"
            val end = "<!-- public:$language:end -->"
            check(source.split(start).size == 2 && source.split(end).size == 2) {
                "POLITICA.md must contain exactly one public block for $language."
            }
            val startIndex = source.indexOf(start) + start.length
            val endIndex = source.indexOf(end)
            check(endIndex > startIndex) { "Invalid public block order for $language." }
            source.substring(startIndex, endIndex).trim().also {
                check(it.startsWith("# ") && it.contains("Cloudflare")) {
                    "Missing public policy content for $language."
                }
            }
        }
        val destination = generatedLegalAssets.get().asFile
        delete(destination)
        documents.forEach { (language, markdown) ->
            destination.resolve("legal/terms_$language.md").apply {
                parentFile.mkdirs()
                writeText(markdown + "\n", Charsets.UTF_8)
            }
        }
        copy {
            from(ownLicense)
            into(destination.resolve("legal/biovision"))
            rename { "BioVision-GPL-3.0.txt" }
        }
        copy {
            from(ownLicenseNotice)
            into(destination.resolve("legal/biovision"))
        }
        val noticeRows = groovy.json.JsonSlurper().parse(thirdPartyNotices.resolve("fontes.json")) as List<*>
        val noticeFiles = noticeRows.mapNotNull { row ->
            val fields = row as? Map<*, *> ?: return@mapNotNull null
            if (fields["status"] == "retrieval_failed") null else fields["file"] as? String
        }.filter { it.matches(Regex("[A-Za-z0-9._-]+\\.txt")) }
        copy {
            from(thirdPartyNotices)
            include(noticeFiles + listOf("fontes.json", "ESCOPO.txt", "BirdNET-modelo-AVISO.txt"))
            into(destination.resolve("legal/third_party"))
        }
        copy {
            from(photoCredits)
            into(destination.resolve("legal"))
            rename { "photo_credits.json" }
        }
        if (cc0StagingCredits.isFile) {
            val baseCredits = groovy.json.JsonSlurper().parse(photoCredits) as Map<*, *>
            val stagingCredits = groovy.json.JsonSlurper().parse(cc0StagingCredits) as Map<*, *>
            val verifiedCc0Only = linkedMapOf<String, Any?>()
            stagingCredits.forEach { (rawUrl, rawRow) ->
                val url = rawUrl as? String ?: return@forEach
                val row = rawRow as? Map<*, *> ?: return@forEach
                if (url !in baseCredits &&
                    url.startsWith("https://") &&
                    url.contains("/cc0/") &&
                    row["status"] == "direitos_verificados" &&
                    row["identityConfirmed"] == true
                ) {
                    verifiedCc0Only[url] = row
                }
            }
            destination.resolve("legal/photo_credits_cc0.json").apply {
                parentFile.mkdirs()
                writeText(groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(verifiedCc0Only)) + "\n", Charsets.UTF_8)
            }
        }
    }
}

tasks.named("preBuild") { dependsOn(generateLegalDocuments) }

android {
    namespace = "br.edu.iffar.biovision"
    compileSdk = 36

    defaultConfig {
        applicationId = "br.edu.iffar.biovision"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "0.9.1"
        val contributionsApiUrl = (
            providers.gradleProperty("BIOVISION_CONTRIBUTIONS_API_URL").orNull
                ?: providers.environmentVariable("BIOVISION_CONTRIBUTIONS_API_URL").orNull
                ?: ""
            ).trim()
        val escapedContributionsApiUrl = contributionsApiUrl
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        buildConfigField("String", "CONTRIBUTIONS_API_BASE_URL", "\"$escapedContributionsApiUrl\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    val uploadKey = providers.environmentVariable("BIOVISION_UPLOAD_KEYSTORE").orNull
    if (!uploadKey.isNullOrBlank()) {
        signingConfigs.create("teamUpload") {
            storeFile = file(uploadKey)
            storePassword = providers.environmentVariable("BIOVISION_UPLOAD_STORE_PASSWORD").orNull
            keyAlias = providers.environmentVariable("BIOVISION_UPLOAD_KEY_ALIAS").orNull
            keyPassword = providers.environmentVariable("BIOVISION_UPLOAD_KEY_PASSWORD").orNull
        }
    }

    buildTypes {
        release {
            if (!uploadKey.isNullOrBlank()) signingConfig = signingConfigs.getByName("teamUpload")
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    sourceSets.getByName("main").assets.srcDir(generatedLegalAssets)
    testOptions {
        unitTests.all {
            it.dependsOn(generateLegalDocuments)
            it.systemProperty("biovision.legalAssetsDir", generatedLegalAssets.get().asFile.absolutePath)
            it.systemProperty("biovision.policySource", policySource.asFile.absolutePath)
            it.systemProperty("biovision.cc0StagingDir", cc0StagingDir.absolutePath)
        }
    }
    androidResources {
        // Permite que o TensorFlow Lite mapeie o modelo sem copia-lo inteiro para a RAM.
        noCompress += "tflite"
        // O classificador de imagens usa ONNX Runtime e e copiado para o cache privado
        // na primeira execucao. Evita compressao inutil dentro do APK.
        noCompress += "onnx"
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.1"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

tasks.register("exportPolicyRuntimeDependencies") {
    group = "documentation"
    description = "Export resolved Android runtime components without treating test libraries as shipped."
    val output = layout.buildDirectory.file("policy-audit/runtime-components.json")
    val declarationsOutput = layout.buildDirectory.file("policy-audit/declarations.json")
    outputs.file(output)
    outputs.file(declarationsOutput)
    outputs.upToDateWhen { false }
    doLast {
        val components = configurations.getByName("releaseRuntimeClasspath")
            .incoming.resolutionResult.allComponents.mapNotNull { component ->
                component.moduleVersion?.let { version ->
                    mapOf("group" to version.group, "artifact" to version.name, "version" to version.version)
                }
            }.distinct().sortedWith(compareBy({ it.getValue("group") }, { it.getValue("artifact") }))
        output.get().asFile.apply {
            parentFile.mkdirs()
            writeText(groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(components)), Charsets.UTF_8)
        }
        val declarations = listOf("implementation", "debugImplementation", "testImplementation", "androidTestImplementation", "ksp")
            .flatMap { scope ->
                configurations.findByName(scope)?.dependencies.orEmpty().mapNotNull { dependency ->
                    val module = dependency as? org.gradle.api.artifacts.ModuleDependency ?: return@mapNotNull null
                    mapOf("scope" to scope, "group" to module.group.orEmpty(), "artifact" to module.name,
                        "version" to module.version.orEmpty())
                }
            }
        declarationsOutput.get().asFile.writeText(
            groovy.json.JsonOutput.prettyPrint(groovy.json.JsonOutput.toJson(declarations)), Charsets.UTF_8)
    }
}

dependencies {
    implementation("io.noties.markwon:core:4.6.2")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.7.7")

    // Catalogo local de especies, disponivel mesmo sem internet.
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    
    implementation("com.google.code.gson:gson:2.11.0")
    
    // Coil para carregamento de imagens
    implementation("io.coil-kt:coil-compose:2.6.0")

    // Leitura local de EXIF: câmera, lente, ISO, exposição, data e GPS da foto.
    implementation("androidx.exifinterface:exifinterface:1.4.2")

    // Interpretador local do BirdNET.
    implementation("com.google.ai.edge.litert:litert:1.4.2")

    // Inferencia local do classificador de imagens BioVision.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.23.2")
    implementation("androidx.media3:media3-transformer:1.5.1")
    implementation("androidx.media3:media3-effect:1.5.1")

    // FFT real para o espectrograma tempo x frequencia no dispositivo.
    implementation("com.github.wendykierp:JTransforms:3.2")

    // Localização
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    // CameraX
    val cameraxVersion = "1.4.2"
    implementation("androidx.camera:camera-core:$cameraxVersion")
    implementation("androidx.camera:camera-camera2:$cameraxVersion")
    implementation("androidx.camera:camera-lifecycle:$cameraxVersion")
    implementation("androidx.camera:camera-video:$cameraxVersion")
    implementation("androidx.camera:camera-view:$cameraxVersion")
    implementation("androidx.camera:camera-extensions:$cameraxVersion")
    
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.06.00"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
