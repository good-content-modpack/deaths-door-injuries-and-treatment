import groovy.json.JsonSlurper
import java.util.zip.ZipFile
import java.util.UUID
import java.util.jar.Manifest as JarManifest

plugins {
    idea
    jacoco
    `maven-publish`
    id("net.minecraftforge.gradle") version "6.0.54"
    id("org.spongepowered.mixin") version "0.7.38"
}

group = property("mod_group_id") as String
version = property("mod_version") as String

base {
    archivesName.set("deaths-door-injuries-and-treatment")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(17))
    withSourcesJar()
}

// Exact pack Mantle input, kept raw for the bytecode/SHA-1 contract.
val mantleNative by configurations.creating { isTransitive = false }
val epicNative by configurations.creating { isTransitive = false }
val epicFight = "curse.maven:epic-fight-mod-405076:10509594"
val includeEpicNative = providers.gradleProperty("injuryEpicTests").orNull == "true"
val mantleCoordinate = "curse.maven:mantle-74924:9446748"
val heartProfile = providers.gradleProperty("injuryHeartProfile").orNull
require(heartProfile == null || heartProfile in setOf("WITH_MAX", "NO_MAX", "DISABLE", "absent")) {
    "injuryHeartProfile must be WITH_MAX, NO_MAX, DISABLE or absent"
}

// Pin local compilation/review resolution too; JarJar's compatibility metadata remains ranged.
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "io.github.llamalad7" && requested.name == "mixinextras-forge") useVersion("0.5.4")
    }
}

// Actual Minecraft client review, excluded from the deployed runtime JAR.
val injuryReviewProtocol = "src/injuryReviewProtocol/java"
val injuryVisual by sourceSets.creating {
    java.srcDir(injuryReviewProtocol)
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}
sourceSets.test.get().java.srcDir(injuryReviewProtocol)
configurations[injuryVisual.implementationConfigurationName].extendsFrom(configurations.implementation.get())
configurations[injuryVisual.compileOnlyConfigurationName].extendsFrom(configurations.compileOnly.get())
configurations[injuryVisual.runtimeOnlyConfigurationName].extendsFrom(configurations.runtimeOnly.get())

// Dedicated retained native attempts never reset the shared client run/saves.
val nativeRunDirectory = project.file("run-gametest/attempts/${UUID.randomUUID()}")

minecraft {
    mappings("official", property("minecraft_version") as String)
    copyIdeResources = true
    jarJar.enable()

    runs {
        configureEach {
            workingDirectory(project.file("run"))
            property("forge.logging.console.level", "info")
            property("mixin.env.remapRefMap", "true")
            property("mixin.env.refMapRemappingFile", "${projectDir}/build/createSrgToMcp/output.srg")
            property("forge.enabledGameTestNamespaces", property("mod_id") as String)
            mods {
                create(property("mod_id") as String) {
                    source(sourceSets.main.get())
                }
            }
        }
        val baseClient = create("client")
        create("injuryVisual") {
            parent(baseClient)
            workingDirectory(project.file(if (heartProfile == null) "build/injury-visual" else "build/heart-review-$heartProfile"))
            property("deathsdoor.client.allowReviewControls", "true")
            args("--mixin.config", "deaths_door.injury-review.mixins.json")
            if (heartProfile != null) {
                property("injury.review.hearts", heartProfile)
                args("--username", "HeartReview", "--mixin.config", "deaths_door.heart-review.mixins.json")
            }
            args("--width", providers.gradleProperty("injuryVisualWidth").orElse("1280").get(),
                "--height", providers.gradleProperty("injuryVisualHeight").orElse("720").get())
            mods { create("deaths_door_review_support") { source(injuryVisual) } }
        }
        create("injuryHelper") {
            parent(baseClient)
            workingDirectory(project.file("build/injury-helper"))
            args("--username", "InjuryHelper", "--width", "1280", "--height", "720")
            property("injury.review.helper", "true")
            property("deathsdoor.client.allowReviewControls", "true")
            mods { create("deaths_door_review_support") { source(injuryVisual) } }
        }
        create("server") { arg("--nogui") }
        create("gameTestServer") { workingDirectory(nativeRunDirectory) }
    }
}

// Release builds supply the canonical staged provider; local builds use its sibling checkout.
val providerDirectory = providers.environmentVariable("BC_CUSTOM_MOD_JAR_DIR").orNull
require(providerDirectory == null || providerDirectory.isNotBlank()) { "BC_CUSTOM_MOD_JAR_DIR must not be blank" }
val survivalHudJar = if (providerDirectory == null) file("../auto-fading-survival-hud/build/libs/auto-fading-survival-hud-1.0.0.jar")
    else file(providerDirectory).resolve("auto-fading-survival-hud-1.0.0.jar")
require(survivalHudJar.isFile) { "Missing provider $survivalHudJar; stage auto-fading-survival-hud or set BC_CUSTOM_MOD_JAR_DIR" }
val noticeJar = if (providerDirectory == null) file("../hud-notification-library/build/libs/hud-notification-library-1.0.1.jar")
    else file(providerDirectory).resolve("hud-notification-library-1.0.1.jar")
require(noticeJar.isFile) { "Missing provider $noticeJar" }

repositories {
    maven("https://maven.minecraftforge.net")
    maven("https://www.cursemaven.com")
    ivy {
        name = "injuryVisualHud"
        url = survivalHudJar.parentFile.toURI()
        patternLayout { artifact("[artifact]-[revision].[ext]") }
        metadataSources { artifact() }
        content { includeGroup("goodcontent.visual") }
    }
    ivy {
        name = "injuryVisualNotices"
        url = noticeJar.parentFile.toURI()
        patternLayout { artifact("[artifact]-[revision].[ext]") }
        metadataSources { artifact() }
        content { includeGroup("goodcontent.notices") }
    }
    mavenCentral()
}

dependencies {
    minecraft("net.minecraftforge:forge:${property("minecraft_version")}-${property("forge_version")}")
    compileOnly(files(survivalHudJar))
    compileOnly(files(noticeJar))
    runtimeOnly(fg.deobf("goodcontent.notices:hud-notification-library:1.0.1"))
    annotationProcessor("org.spongepowered:mixin:0.8.5:processor")
    compileOnly(annotationProcessor("io.github.llamalad7:mixinextras-common:0.5.4")!!)
    val extras = implementation(jarJar("io.github.llamalad7:mixinextras-forge:[0.5.4,0.6.0)")!!)!!
    jarJar.pin(extras, "0.5.4")
    add(injuryVisual.annotationProcessorConfigurationName, "org.spongepowered:mixin:0.8.5:processor")
    add(injuryVisual.annotationProcessorConfigurationName, "io.github.llamalad7:mixinextras-common:0.5.4")
    compileOnly(fg.deobf(epicFight))
    // Opt-in repository-local compatibility verification; not a pack test or deployment.
    if (includeEpicNative) {
        runtimeOnly(fg.deobf(epicFight))
    }
    if (providers.gradleProperty("injuryVisualHud").orNull != "false") {
        add(injuryVisual.runtimeOnlyConfigurationName, fg.deobf("goodcontent.visual:auto-fading-survival-hud:1.0.0"))
    }
    add(epicNative.name, epicFight)
    add(mantleNative.name, mantleCoordinate)
    if (heartProfile != null && heartProfile != "absent") {
        add(injuryVisual.runtimeOnlyConfigurationName, fg.deobf(mantleCoordinate))
    }
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
    testImplementation("org.ow2.asm:asm-tree:9.7.1")
    testImplementation("org.ow2.asm:asm-analysis:9.7.1")
}

mixin {
    add(sourceSets.main.get(), "deaths_door.refmap.json")
    add(injuryVisual, "deaths_door.heart-review.refmap.json")
    config("deaths_door.mixins.json")
}

tasks.processResources {
    val props = mapOf(
        "minecraft_version" to project.property("minecraft_version"),
        "forge_version" to project.property("forge_version"),
        "mod_id" to project.property("mod_id"),
        "mod_name" to project.property("mod_name"),
        "mod_version" to project.property("mod_version")
    )
    inputs.properties(props)
    filesMatching(listOf("META-INF/mods.toml", "pack.mcmeta")) { expand(props) }
}

val generatedRefmap = layout.buildDirectory.file("tmp/compileJava/compileJava-refmap.json")
tasks.named<JavaCompile>("compileJava") {
    outputs.file(generatedRefmap)
    outputs.file(layout.buildDirectory.file("tmp/compileJava/compileJava-mappings.tsrg"))
    options.isIncremental = false
}

tasks.named<Jar>("jarJar") {
    dependsOn(tasks.named("compileJava"))
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(generatedRefmap) { rename { "deaths_door.refmap.json" } }
    exclude("deaths_door.heart-review.refmap.json")
    finalizedBy("reobfJarJar")
}

tasks.named<Jar>("jar") {
    destinationDirectory.set(layout.buildDirectory.dir("intermediate-jars"))
    dependsOn(tasks.named("compileJava"))
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(generatedRefmap) { rename { "deaths_door.refmap.json" } }
    // MixinGradle adds every source set's refmap to Jar tasks by default.
    exclude("deaths_door.heart-review.refmap.json")
    finalizedBy("reobfJar")
}

val verifyRuntimeRefmap by tasks.registering {
    group = "verification"
    description = "Validates all production Minecraft references in the final JarJar artifact."
    dependsOn(tasks.named("reobfJarJar"))
    val runtimeJar = layout.buildDirectory.file("reobfJarJar/output.jar")
    inputs.file(runtimeJar)
    doLast {
        val expected = mapOf(
            "ToastClockMixin" to mapOf(
                "net.minecraft.client.gui.components.toasts.ToastComponent\$ToastInstance" to "net/minecraft/client/gui/components/toasts/ToastComponent\$ToastInstance",
                "Lnet/minecraft/Util;getMillis()J" to "Lnet/minecraft/Util;m_137550_()J", "render" to "Lnet/minecraft/client/gui/components/toasts/ToastComponent\$ToastInstance;m_280442_(ILnet/minecraft/client/gui/GuiGraphics;)Z"),
            "ServerDeathMixin" to mapOf("die" to "Lnet/minecraft/server/level/ServerPlayer;m_6667_(Lnet/minecraft/world/damagesource/DamageSource;)V"),
            "LifePlacementMixin" to mapOf("place" to "Lnet/minecraft/world/item/BlockItem;m_40576_(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/InteractionResult;"),
            "LifeNativeStatsMixin" to mapOf("setValue" to "Lnet/minecraft/stats/ServerStatsCounter;m_6085_(Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/stats/Stat;I)V"),
            "LifeNativePlayerMixin" to mapOf("eat" to "Lnet/minecraft/world/entity/player/Player;m_5584_(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;", "giveExperiencePoints" to "Lnet/minecraft/world/entity/player/Player;m_6756_(I)V", "giveExperienceLevels" to "Lnet/minecraft/world/entity/player/Player;m_6749_(I)V"),
            "LifeNativeCakeMixin" to mapOf("eat" to "Lnet/minecraft/world/level/block/CakeBlock;m_51185_(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/InteractionResult;",
                "Lnet/minecraft/world/food/FoodData;eat(IF)V" to "Lnet/minecraft/world/food/FoodData;m_38707_(IF)V"),
            "LifeNativeServerPlayerMixin" to mapOf("setExperienceLevels" to "Lnet/minecraft/server/level/ServerPlayer;m_9174_(I)V", "setExperiencePoints" to "Lnet/minecraft/server/level/ServerPlayer;m_8985_(I)V",
                "setGameMode" to "Lnet/minecraft/server/level/ServerPlayer;m_143403_(Lnet/minecraft/world/level/GameType;)Z", "giveExperienceLevels" to "Lnet/minecraft/server/level/ServerPlayer;m_6749_(I)V"),
            "DeathCauseAccessor" to mapOf("causeOfDeath" to "f_95907_:Lnet/minecraft/network/chat/Component;"),
            "HealthDataItemCommitMixin" to mapOf(
                "setValue(Ljava/lang/Object;)V" to "Lnet/minecraft/network/syncher/SynchedEntityData\$DataItem;m_135397_(Ljava/lang/Object;)V",
                "Lnet/minecraft/network/syncher/SynchedEntityData\$DataItem;value:Ljava/lang/Object;" to "Lnet/minecraft/network/syncher/SynchedEntityData\$DataItem;f_135391_:Ljava/lang/Object;"),
            "SynchedEntityDataCommitMixin" to mapOf(
                "Lnet/minecraft/network/syncher/SynchedEntityData\$DataItem;setValue(Ljava/lang/Object;)V" to "Lnet/minecraft/network/syncher/SynchedEntityData\$DataItem;m_135397_(Ljava/lang/Object;)V",
                "set(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;Z)V" to "Lnet/minecraft/network/syncher/SynchedEntityData;m_276349_(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;Z)V",
                "assignValue(Lnet/minecraft/network/syncher/SynchedEntityData\$DataItem;Lnet/minecraft/network/syncher/SynchedEntityData\$DataValue;)V" to "Lnet/minecraft/network/syncher/SynchedEntityData;m_135375_(Lnet/minecraft/network/syncher/SynchedEntityData\$DataItem;Lnet/minecraft/network/syncher/SynchedEntityData\$DataValue;)V"),
            "FoodDataRawAccess" to mapOf("saturationLevel" to "f_38697_:F", "foodLevel" to "f_38696_:I"),
            "ToastVisibilityMixin" to mapOf("render" to "Lnet/minecraft/client/gui/components/toasts/ToastComponent;m_94920_(Lnet/minecraft/client/gui/GuiGraphics;)V"),
            "PlayerDamageMixin" to mapOf("actuallyHurt" to "Lnet/minecraft/world/entity/player/Player;m_6475_(Lnet/minecraft/world/damagesource/DamageSource;F)V",
                "Lnet/minecraft/world/entity/player/Player;setHealth(F)V" to "Lnet/minecraft/world/entity/player/Player;m_21153_(F)V",
                "Lnet/minecraft/world/entity/player/Player;setAbsorptionAmount(F)V" to "Lnet/minecraft/world/entity/player/Player;m_7911_(F)V"),
            "MantleHealthMixin" to mapOf("Lnet/minecraft/world/entity/player/Player;getHealth()F" to "Lnet/minecraft/world/entity/player/Player;m_21223_()F"),
            "LivingHealthMixin" to mapOf("heal" to "Lnet/minecraft/world/entity/LivingEntity;m_5634_(F)V", "setHealth" to "Lnet/minecraft/world/entity/LivingEntity;m_21153_(F)V",
                "Lnet/minecraft/world/entity/LivingEntity;setHealth(F)V" to "Lnet/minecraft/world/entity/LivingEntity;m_21153_(F)V",
                "Lnet/minecraft/network/syncher/SynchedEntityData;set(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;)V" to "Lnet/minecraft/network/syncher/SynchedEntityData;m_135381_(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;)V"),
            "PlayerMeleeBonusMixin" to mapOf("attack" to "Lnet/minecraft/world/entity/player/Player;m_5706_(Lnet/minecraft/world/entity/Entity;)V",
                "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;getDamageBonus(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/MobType;)F" to "Lnet/minecraft/world/item/enchantment/EnchantmentHelper;m_44833_(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/MobType;)F",
                "Lnet/minecraft/world/entity/LivingEntity;hurt(Lnet/minecraft/world/damagesource/DamageSource;F)Z" to "Lnet/minecraft/world/entity/LivingEntity;m_6469_(Lnet/minecraft/world/damagesource/DamageSource;F)Z")
        )
        // These source-spike mixins compile into the JAR but are deliberately not registered.
        // Validate their generated mappings without treating them as active runtime hooks.
        val dormant = setOf("HealthDataItemCommitMixin", "SynchedEntityDataCommitMixin", "FoodDataRawAccess")
        val unmappedNative = setOf("EpicColliderMixin", "EpicPhaseMixin", "EpicReachMixin", "ForgeHealthMixin", "LifeForgePlacementMixin")
        val namespace = "com.goodcontent.deathsdoor.mixin"
        ZipFile(runtimeJar.get().asFile).use { zip ->
            fun json(name: String): Map<*, *> {
                val entry = zip.getEntry(name) ?: throw GradleException("Runtime JAR is missing $name")
                return zip.getInputStream(entry).reader().use { JsonSlurper().parse(it) } as Map<*, *>
            }
            val config = json("deaths_door.mixins.json")
            check(config["required"] == true && config["package"] == namespace
                    && config["refmap"] == "deaths_door.refmap.json"
                    && config["plugin"] == "$namespace.MantleCompatibilityPlugin") { "Invalid runtime mixin/refmap metadata" }
            val expectedClient = setOf("DeathCauseAccessor", "ForgeHealthMixin", "MantleHealthMixin", "ToastVisibilityMixin", "ToastClockMixin")
            val expectedCommon = (expected.keys - dormant) + unmappedNative - expectedClient
            fun requireSide(side: String, names: Set<String>): List<*> {
                val actual = if (config.containsKey(side)) config[side] as? List<*> ?: error("Malformed mixin side $side") else emptyList<Any>()
                check(actual.size == names.size && actual.toSet() == names) { "Wrong $side mixin set: $actual, expected $names" }
                return actual
            }
            val registered = requireSide("mixins", expectedCommon) + requireSide("client", expectedClient) + requireSide("server", emptySet())
            check(registered.size == registered.toSet().size && registered.toSet() == (expected.keys - dormant) + unmappedNative) {
                "Registered mixins must all be covered by the runtime refmap contract: $registered"
            }
            val prefix = namespace.replace('.', '/') + "/"
            registered.forEach { check(zip.getEntry(prefix + it + ".class") != null) { "Registered runtime mixin $it is missing" } }
            check(zip.getEntry("deaths_door.heart-review.refmap.json") == null) { "Review-only refmap leaked into production" }
            listOf("heartreview/LifeVisualReview", "heartreview/LifeVisualClient", "review/DeathPresentationObservation").forEach {
                check(zip.getEntry("com/goodcontent/deathsdoor/$it.class") == null) { "Life-review fixture leaked into production: $it" }
            }
            val manifest = zip.getEntry("META-INF/MANIFEST.MF") ?: throw GradleException("Runtime manifest is missing")
            val configs = zip.getInputStream(manifest).use { JarManifest(it) }.mainAttributes.getValue("MixinConfigs")
            check(configs?.split(',')?.map(String::trim)?.contains("deaths_door.mixins.json") == true)
            val refmap = json("deaths_door.refmap.json")
            val data = refmap["data"] as? Map<*, *> ?: throw GradleException("Runtime refmap has no environments")
            check(refmap["mappings"] == data["searge"]) { "Default and production searge mappings must agree" }
            for (table in listOf(refmap["mappings"], data["searge"])) {
                val types = table as? Map<*, *> ?: throw GradleException("Runtime refmap lacks default/searge mappings")
                check(types.keys == expected.keys.map { prefix + it }.toSet()) { "Runtime refmap coverage is incomplete/stale" }
                expected.forEach { (name, selectors) ->
                    val mappings = types[prefix + name] as? Map<*, *> ?: throw GradleException("Missing $name mappings")
                    check(mappings.keys == selectors.keys) { "Incomplete/stale $name reference selectors: $mappings" }
                    selectors.forEach { (selector, exactReference) ->
                        val mapped = mappings[selector] as? String ?: throw GradleException("Missing $name.$selector")
                        check(mapped == exactReference) { "Incorrect production reference for $name.$selector: $mapped (expected $exactReference)" }
                    }
                }
            }
        }
    }
}

val stageRuntimeJar by tasks.registering(Copy::class) {
    group = "build"
    description = "Stages the reobfuscated runtime jar under its canonical release filename."
    dependsOn(verifyRuntimeRefmap)
    from(layout.buildDirectory.file("reobfJarJar/output.jar"))
    into(layout.buildDirectory.dir("libs"))
    rename { "${base.archivesName.get()}-$version.jar" }
}

// Independently reobfuscated support mod for stock-Forge production launch checks.
val heartReviewSupportJar by tasks.registering(Jar::class) {
    destinationDirectory.set(layout.buildDirectory.dir("heart-review-support-dev"))
    exclude("deaths_door.refmap.json")
    from(injuryVisual.output)
    archiveClassifier.set("heart-review-support")
    manifest.attributes["MixinConfigs"] = "deaths_door.heart-review.mixins.json"
}
reobf { create("heartReviewSupportJar") }
val stageHeartReviewSupportJar by tasks.registering(Copy::class) {
    dependsOn(tasks.named("reobfHeartReviewSupportJar"))
    from(layout.buildDirectory.file("reobfHeartReviewSupportJar/output.jar"))
    into(layout.buildDirectory.dir("heart-review-control"))
    rename { "deaths-door-injuries-and-treatment-heart-review-support.jar" }
}

tasks.named("assemble") { dependsOn(stageRuntimeJar) }
tasks.withType<JavaCompile>().configureEach { options.release.set(17) }
tasks.test {
    useJUnitPlatform()
    inputs.files(mantleNative, epicNative)
    inputs.file(layout.projectDirectory.file("build.gradle.kts"))
    inputs.file(generatedRefmap).withPathSensitivity(PathSensitivity.RELATIVE)
    dependsOn(tasks.named("compileJava"))
    doFirst {
        systemProperty("injury.epic.native", epicNative.singleFile.absolutePath)
        systemProperty("injury.mantle.native", mantleNative.singleFile.absolutePath)
        systemProperty("injury.main.refmap", generatedRefmap.get().asFile.absolutePath)
    }
}

// Prepare only the opt-in isolated review configuration, never the pack configuration.
tasks.matching { it.name == "prepareRunInjuryVisual" }.configureEach {
    if (heartProfile != null) dependsOn(tasks.test)
    doLast {
        if (heartProfile != null && heartProfile != "absent") {
            val config = layout.buildDirectory.file("heart-review-$heartProfile/config/mantle-client.toml").get().asFile
            config.parentFile.mkdirs()
            config.writeText("heartRenderer = \"$heartProfile\"\n")
        }
    }
}

tasks.register("headlessGameTest") {
    group = "verification"
    dependsOn(tasks.named("runGameTestServer"))
}

val syncGameTestStructures by tasks.registering(Copy::class) {
    from(layout.projectDirectory.dir("src/main/resources/gameteststructures"))
    into(nativeRunDirectory.resolve("gameteststructures"))
}

tasks.matching { it.name == "prepareRunGameTestServer" }.configureEach {
    dependsOn(syncGameTestStructures)
}

val verifyNativeSetup by tasks.registering(Exec::class) {
    commandLine("python3", "-B", "-m", "unittest", "discover", "-s", "scripts", "-p", "test_native_*.py")
}
val prepareNativeProperties by tasks.registering(Exec::class) {
    commandLine("python3", "-B", "scripts/ensure_native_properties.py", nativeRunDirectory.absolutePath)
}
tasks.matching { it.name == "runGameTestServer" }.configureEach {
    // The retained attempt path is allocated during configuration and must never be replayed.
    notCompatibleWithConfigurationCache("Native attempts require a fresh configuration-scoped directory")
    dependsOn(prepareNativeProperties)
}
val verifyNativeDiagnostics by tasks.registering {
    dependsOn("headlessGameTest")
    doLast {
        val log = nativeRunDirectory.resolve("logs/latest.log")
        check(log.isFile) { "Missing actual native fixture diagnostics: $log" }
        val text = log.readText()
        exec {
            commandLine("python3", "-B", "scripts/native_counts.py", includeEpicNative.toString(), log.absolutePath)
        }
        val failures = text.lineSequence().filter { line ->
            listOf("/ERROR]", "/FATAL]", "[ERROR]", "[FATAL]", "Mixin apply failed").any(line::contains)
        }.toList()
        check(failures.isEmpty()) { "Native failed-operation diagnostics: ${failures.take(8)}" }
    }
}
tasks.register("verifyFast") {
    group = "verification"
    dependsOn(tasks.named("check"), verifyRuntimeRefmap, verifyNativeSetup)
}

tasks.register("verifyFull") {
    group = "verification"
    dependsOn(tasks.named("verifyFast"), verifyNativeDiagnostics)
}
