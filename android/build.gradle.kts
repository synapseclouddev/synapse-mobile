plugins {
    id("com.android.application") version "9.5.3" apply false
}

val release = Regex("""(?m)^version = "((\d+)\.(\d+)\.(\d+)(?:-rc\.(\d+))?)"""")
    .find(rootDir.resolve("../Cargo.toml").readText())!!
    .groupValues

val candidate = release[5].toIntOrNull() ?: 99

extra["release"] = release[1]
extra["number"] = (release[2].toInt() * 1_000_000 + release[3].toInt() * 1_000 + release[4].toInt()) * 100 + candidate
