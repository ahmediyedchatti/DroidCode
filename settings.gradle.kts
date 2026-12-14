pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral(); maven("https://jitpack.io") }
}
rootProject.name = "CodeIDE"

include(":app")
include(":core:workspace", ":core:filesystem", ":core:process")
include(":editor", ":explorer", ":terminal", ":search", ":git", ":lsp", ":palette")
// Forked from Termux (copy the sources in, see README)
include(":terminal-emulator", ":terminal-view")
