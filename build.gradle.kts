plugins {
    java
    id("xyz.jpenilla.run-paper") version "3.2.0"
    id("com.gradleup.shadow") version "9.6.1"
    id("xyz.wagyourtail.jvmdowngrader") version "2.0.1"
}

group = "br.com.terralix"
version = "1.8.0"

// Versões fixas: o mesmo código gera sempre o mesmo resultado.
// Para atualizar, veja os builds em https://papermc.io/downloads/paper
val paperApi = "26.3.build.258-stable"
val spigotApi = "26.3-R0.1-20261208.093510-12"
// A mesma versão que o Paper 26.3 já traz.
val adventure = "5.2.0"
val minecraft = "26.3"
// A mais antiga que o servidor aceita aqui. A 1.8 à 1.12 não leem esta linha do plugin.yml.
val oldestApi = "1.13"

repositories {
    mavenCentral {
        content { excludeGroup("org.spigotmc") }
    }
    // Tem as duas APIs, a do Paper e a do Spigot.
    maven("https://repo.papermc.io/repository/maven-public/") { name = "papermc" }
    // Cada um só para a API do plugin dele.
    exclusiveContent {
        forRepository { maven("https://jitpack.io") { name = "jitpack" } }
        filter { includeGroupByRegex("com\\.github\\.(MilkBowl|PlaceholderAPI|BlueMap-Minecraft)") }
    }
    exclusiveContent {
        forRepository { maven("https://maven.playpro.com") { name = "coreprotect" } }
        filter { includeGroup("net.coreprotect") }
    }
}

// O código em src/main só usa a API do Spigot, então funciona nos dois servidores. O que só existe no
// Paper fica em src/paper, e só é carregado quando o servidor é Paper.
val paper = sourceSets.create("paper")
// Os textos do Paper ficam à parte porque só ali vale o Adventure dele, e não a cópia do plugin.
val paperText = sourceSets.create("paperText")

/** O que vai dentro do jar, porque o Spigot não traz. */
val bundled = configurations.create("bundled")

configurations {
    compileOnly { extendsFrom(bundled) }
}

dependencies {
    compileOnly("org.spigotmc:spigot-api:$spigotApi")
    bundled("net.kyori:adventure-text-minimessage:$adventure")
    bundled("net.kyori:adventure-text-serializer-gson:$adventure") {
        // Os dois servidores já trazem.
        exclude("com.google.code.gson")
    }
    bundled("net.kyori:adventure-text-serializer-legacy:$adventure")
    bundled("net.kyori:adventure-text-serializer-plain:$adventure")
    // Os servidores trazem desde a 1.13, e a deles é usada antes desta. Por isso o pacote não muda de nome.
    // A cópia da 1.13 é antiga e não tem o LongArgumentType, então os números dos comandos são inteiros comuns.
    // shortcut: até a 1.12 outro plugin que use o Brigadier pode achar esta cópia, trocar se algum reclamar
    bundled("com.mojang:brigadier:1.3.11")
    compileOnly("org.jspecify:jspecify:1.0.0")
    // Opcionais: o plugin funciona sem eles e só usa o que estiver instalado.
    compileOnly("com.github.MilkBowl:VaultAPI:1.7.1") { isTransitive = false }
    compileOnly("com.github.PlaceholderAPI:PlaceholderAPI:2.11.6") { isTransitive = false }
    compileOnly("net.coreprotect:coreprotect:25.0") { isTransitive = false }
    compileOnly("xyz.jpenilla:squaremap-api:1.4.4") { isTransitive = false }
    compileOnly("com.github.BlueMap-Minecraft:BlueMapAPI:v2.8.4") { isTransitive = false }
    // O BlueMap usa os vetores dela nos nomes dos métodos.
    compileOnly("com.flowpowered:flow-math:1.0.3") { isTransitive = false }

    "paperCompileOnly"("io.papermc.paper:paper-api:$paperApi")
    "paperCompileOnly"(sourceSets.main.map { it.output })
    "paperCompileOnly"(paperText.output)
    "paperTextCompileOnly"("io.papermc.paper:paper-api:$paperApi")

    testImplementation("io.papermc.paper:paper-api:$paperApi")
    testImplementation(paper.output)
    testImplementation(paperText.output)
    testImplementation("com.github.MilkBowl:VaultAPI:1.7.1") { isTransitive = false }
    testImplementation("org.mockbukkit.mockbukkit:mockbukkit-v26.3:4.134.1")
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    // Mesma versão do driver que o servidor Paper 26.3 já traz.
    testRuntimeOnly("org.xerial:sqlite-jdbc:3.49.1.0")
}

java {
    toolchain.languageVersion = JavaLanguageVersion.of(25)
}

tasks {
    withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.compilerArgs.addAll(listOf("-Xlint:all,-processing,-classfile", "-Werror"))
    }

    processResources {
        val properties = mapOf("version" to project.version, "apiVersion" to oldestApi)
        inputs.properties(properties)
        filteringCharset = "UTF-8"
        filesMatching("plugin.yml") { expand(properties) }
    }

    // Partes do jar final, que não servem sozinhas.
    val parts = layout.buildDirectory.dir("tmp/partes")
    jar { destinationDirectory = parts }

    // O Adventure entra com outro nome de pacote. Com o nome original, os outros plugins do Spigot o
    // encontrariam aqui e pensariam que o servidor é Paper.
    shadowJar {
        destinationDirectory = parts
        configurations = listOf(bundled)
        from(paper.output)
        relocate("net.kyori", "br.com.terralix.libs.kyori")
        exclude("META-INF/maven/**", "META-INF/versions/**", "META-INF/services/**", "META-INF/proguard/**",
                "META-INF/LICENSE*", "**/module-info.class", "org/jetbrains/**", "org/intellij/**", "org/jspecify/**")
    }

    val pluginJar = register<Jar>("pluginJar") {
        destinationDirectory = parts
        archiveClassifier = "java25"
        from(zipTree(shadowJar.flatMap { it.archiveFile }))
        from(paperText.output)
    }

    // Os servidores antigos usam o Java 8. O código continua em Java 25, e o jar pronto é convertido.
    downgradeJar {
        inputFile = pluginJar.flatMap { it.archiveFile }
        destinationDirectory = parts
        downgradeTo = JavaVersion.VERSION_1_8
        classpath = files(sourceSets.main.get().compileClasspath, paper.compileClasspath)
    }

    shadeDowngradedApi {
        description = "Faz o jar que vai para a pasta plugins."
        group = "build"
        inputFile = downgradeJar.flatMap { it.archiveFile }
        downgradeTo = JavaVersion.VERSION_1_8
        shadePath = "br/com/terralix/libs/java"
        archiveClassifier = ""
    }

    assemble { dependsOn(shadeDowngradedApi) }

    // Os testes carregam o TestPlugin com o mesmo plugin.yml do plugin.
    processTestResources {
        from(processResources) {
            include("plugin.yml")
            filter { line -> line.replace("terralix.TerraliX", "terralix.TestPlugin") }
        }
    }

    // Os mesmos testes, agora com a parte do Spigot. O servidor simulado imita o Paper, que também tem essa API.
    val testSpigot = register<Test>("testSpigot") {
        description = "Roda os testes com a parte do Spigot."
        group = "verification"
        testClassesDirs = sourceSets.test.get().output.classesDirs
        classpath = sourceSets.test.get().runtimeClasspath
        systemProperty("terralix.spigot", true)
        filter {
            // O MockBukkit põe a mensagem da barra de ação junto com o chat e perde o texto ao passar o mouse.
            excludeTestsMatching("*.ClaimCommandsTest.listaOrdenaESeparaEmPaginas")
            excludeTestsMatching("*.ProtectionTest.soODonoQuebraEConstroi")
            excludeTestsMatching("*.RulesTest.explicacoesAparecemAoPassarOMouse")
            // Precisam do usercache.json, que só um servidor de verdade grava.
            excludeTestsMatching("*.MembersTest.conviteEsperaQuemEstaForaESobreviveAoReinicio")
            excludeTestsMatching("*.MailTest.mensagensEsperamQuemEstaFora")
        }
    }

    check { dependsOn(testSpigot) }

    withType<Test>().configureEach {
        useJUnitPlatform()
        // O driver do SQLite carrega uma biblioteca nativa.
        jvmArgs("--enable-native-access=ALL-UNNAMED")
        // O MockBukkit pula, sem falhar, o teste que chega a algo que ele não simula. Um teste
        // pulado não verificou nada, então aqui ele derruba a compilação.
        addTestListener(object : TestListener {
            override fun beforeSuite(suite: TestDescriptor) {}
            override fun beforeTest(test: TestDescriptor) {}
            override fun afterTest(test: TestDescriptor, result: TestResult) {}
            override fun afterSuite(suite: TestDescriptor, result: TestResult) {
                if (suite.parent == null && result.skippedTestCount > 0) {
                    throw GradleException("${result.skippedTestCount} teste(s) pulado(s). Veja o relatório em build/reports/tests.")
                }
            }
        })
    }

    runServer {
        minecraftVersion(minecraft)
        pluginJars(shadeDowngradedApi.flatMap { it.archiveFile })
    }
}
