plugins {
    java
    id("xyz.jpenilla.run-paper") version "3.2.0"
}

group = "br.com.terralix"
version = "1.6.0"

// Versão fixa: o mesmo código gera sempre o mesmo resultado.
// Para atualizar, veja os builds em https://papermc.io/downloads/paper
val paperApi = "26.3.build.258-stable"
val minecraft = "26.3"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/") {
        name = "papermc"
    }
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

dependencies {
    compileOnly("io.papermc.paper:paper-api:$paperApi")
    // Opcionais: o plugin funciona sem eles e só usa o que estiver instalado.
    compileOnly("com.github.MilkBowl:VaultAPI:1.7.1") { isTransitive = false }
    compileOnly("com.github.PlaceholderAPI:PlaceholderAPI:2.11.6") { isTransitive = false }
    compileOnly("net.coreprotect:coreprotect:25.0") { isTransitive = false }
    compileOnly("xyz.jpenilla:squaremap-api:1.4.4") { isTransitive = false }
    compileOnly("com.github.BlueMap-Minecraft:BlueMapAPI:v2.8.4") { isTransitive = false }
    // O BlueMap usa os vetores dela nos nomes dos métodos.
    compileOnly("com.flowpowered:flow-math:1.0.3") { isTransitive = false }

    testImplementation("io.papermc.paper:paper-api:$paperApi")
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
        val properties = mapOf("version" to project.version, "apiVersion" to minecraft)
        inputs.properties(properties)
        filteringCharset = "UTF-8"
        filesMatching("plugin.yml") { expand(properties) }
    }

    // Os testes carregam o TestPlugin com o mesmo plugin.yml do plugin.
    processTestResources {
        from(processResources) {
            include("plugin.yml")
            filter { line -> line.replace("terralix.TerraliX", "terralix.TestPlugin") }
        }
    }

    test {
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
    }
}
