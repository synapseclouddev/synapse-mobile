import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.maven.MavenModule
import org.gradle.maven.MavenPomArtifact

plugins {
    id("com.android.application") version "9.5.3" apply false
    id("com.android.library") version "9.5.3" apply false
}

val release = Regex("""(?m)^version = "((\d+)\.(\d+)\.(\d+)(?:-rc\.(\d+))?)"""")
    .find(rootDir.resolve("../Cargo.toml").readText())!!
    .groupValues

val candidate = release[5].toIntOrNull() ?: 99

extra["release"] = release[1]
extra["number"] = (release[2].toInt() * 1_000_000 + release[3].toInt() * 1_000 + release[4].toInt()) * 100 + candidate

abstract class Notices @Inject constructor(private val processes: ExecOperations) : DefaultTask() {
    @get:Input
    abstract val crates: ListProperty<String>

    @get:Internal
    abstract val libraries: ListProperty<List<String>>

    @get:InputFile
    abstract val script: RegularFileProperty

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun write() {
        val arguments = mutableListOf("python3", "-B", script.get().asFile.path)

        arguments += listOf("--output", output.file("open-source-notices.txt").get().asFile.path)
        crates.get().forEach { arguments += listOf("--crate", it) }
        libraries.get().forEach { arguments += listOf("--library") + it }

        processes.exec { commandLine(arguments) }
    }
}

fun Project.libraries(classpath: Configuration): List<List<String>> {
    val pending = mutableListOf<ResolvedComponentResult>(classpath.incoming.resolutionResult.root)
    val seen = mutableSetOf<ResolvedComponentResult>()

    while (pending.isNotEmpty()) {
        val component = pending.removeLast()

        if (seen.add(component)) {
            pending += component.dependencies.filterIsInstance<ResolvedDependencyResult>().map { it.selected }
        }
    }

    val modules = seen.map { it.id }.filterIsInstance<ModuleComponentIdentifier>()

    val poms = dependencies.createArtifactResolutionQuery()
        .forComponents(modules)
        .withArtifacts(MavenModule::class.java, MavenPomArtifact::class.java)
        .execute()
        .resolvedComponents
        .associate { component ->
            component.id to component.getArtifacts(MavenPomArtifact::class.java)
                .filterIsInstance<ResolvedArtifactResult>()
                .single()
                .file
                .path
        }

    val files = classpath.incoming
        .artifactView {
            attributes.attribute(Attribute.of("artifactType", String::class.java), "android-classes-jar")
            componentFilter { it is ModuleComponentIdentifier }
        }
        .artifacts
        .associate { it.id.componentIdentifier to it.file.path }

    return modules
        .sortedBy { it.displayName }
        .map { listOf(it.displayName, poms.getValue(it), files[it].orEmpty()) }
}

val apps = mapOf(
    ":app" to listOf("synapse-mobile"),
    ":linux" to listOf("synapse-mobile", "synapse-linux"),
)

subprojects {
    val project = this

    pluginManager.withPlugin("com.android.application") {
        val components = extensions.getByType(ApplicationAndroidComponentsExtension::class.java)

        components.onVariants { variant ->
            val notices = tasks.register<Notices>("${variant.name}Notices") {
                crates.set(apps.getValue(project.path))
                libraries.set(provider { project.libraries(variant.runtimeConfiguration) })
                script.set(rootProject.file("notices/notices.py"))
                outputs.upToDateWhen { false }
            }

            variant.sources.assets?.addGeneratedSourceDirectory(notices, Notices::output)
        }
    }
}
