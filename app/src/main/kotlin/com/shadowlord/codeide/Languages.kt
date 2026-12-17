package com.shadowlord.codeide

import java.io.File

/** A compiler or runtime: how to tell it is installed, and how to install it. */
class Toolchain(
    val name: String,
    /** Any of these paths inside Linux means it is installed. A "*" stands for part of one folder name. */
    val checks: List<String>,
    /** Root shell script for a distro (id, package manager), or null if unsupported there. */
    val install: (String, String) -> String?
)

/** What the Run button does: [command] is run inside [dir] once all [tools] are installed. */
class RunPlan(val dir: File, val command: String, val tools: List<Toolchain>)

/** A language offered in the Extensions screen: the tools that are downloaded for it. */
class LanguagePack(val name: String, val description: String, val tools: List<Toolchain>)

/** Picks a run command from the file type and the project files around it. */
object Languages {
    /** Exported before every run; also added to the shell by droidcode.bashrc. */
    const val ENV = "export RUSTUP_HOME=/opt/rustup PATH=\"\$PATH:/opt/cargo/bin\" " +
            "DOTNET_GCHeapHardLimit=1C0000000 DOTNET_CLI_TELEMETRY_OPTOUT=1 DOTNET_NOLOGO=1 " +
            "DOTNET_CLI_USE_MSBUILD_SERVER=0 UseSharedCompilation=false"

    private fun pkg(pm: String, names: String) = when (pm) {
        "apt" -> "apt-get -o DPkg::Lock::Timeout=180 update\napt-get -o DPkg::Lock::Timeout=180 install -y $names"
        "apk" -> "apk add $names"
        "pacman" -> "pacman -Sy --needed --noconfirm $names"
        "dnf" -> "dnf install -y $names"
        else -> "zypper --non-interactive install $names"
    }

    private fun packages(name: String, checks: List<String>, byPm: Map<String, String>) =
        Toolchain(name, checks) { _, pm -> byPm[pm]?.let { pkg(pm, it) } }

    private fun all(names: String) = mapOf("apt" to names, "apk" to names, "pacman" to names, "dnf" to names, "zypper" to names)

    /** Git, with the SSH client and certificates it needs to talk to GitHub. */
    val GIT = packages(
        "Git", listOf("/usr/bin/git", "/usr/local/bin/git"),
        mapOf("apt" to "git openssh-client ca-certificates", "apk" to "git openssh-client ca-certificates",
            "pacman" to "git openssh ca-certificates", "dnf" to "git openssh-clients ca-certificates",
            "zypper" to "git openssh ca-certificates")
    )

    val JAVA = packages(
        "Java", listOf("/usr/bin/javac"),
        mapOf("apt" to "default-jdk-headless", "apk" to "openjdk21", "pacman" to "jdk-openjdk",
            "dnf" to "java-latest-openjdk-devel", "zypper" to "java-21-openjdk-devel")
    )
    val JDTLS = Toolchain("Eclipse JDT Language Server (Java LSP)", listOf("/opt/jdtls/bin/jdtls", "/opt/jdtls/plugins/org.eclipse.equinox.launcher_*.jar")) { _, pm ->
        (JAVA.install("", pm) ?: "") + "\n" + pkg(pm, "curl ca-certificates tar python3") + "\n" +
                """rm -rf /opt/jdtls && mkdir -p /opt/jdtls
curl -fL https://download.eclipse.org/jdtls/snapshots/jdt-language-server-latest.tar.gz -o /tmp/jdtls.tar.gz
tar -xzf /tmp/jdtls.tar.gz -C /opt/jdtls
rm /tmp/jdtls.tar.gz"""
    }
    val MAVEN = packages("Maven", listOf("/usr/bin/mvn"), all("maven"))

    val PYTHON = packages(
        "Python", listOf("/usr/bin/python3"),
        mapOf("apt" to "python3", "apk" to "python3", "pacman" to "python", "dnf" to "python3", "zypper" to "python3")
    )
    val VENV = packages(
        "Python venv", listOf("/usr/lib/python3*/ensurepip/__init__.py", "/usr/lib64/python3*/ensurepip/__init__.py"),
        mapOf("apt" to "python3 python3-venv", "apk" to "python3 py3-pip", "pacman" to "python",
            "dnf" to "python3 python3-pip", "zypper" to "python3 python3-pip")
    )
    val PYLSP = packages(
        "Python Language Server (pylsp)", listOf("/usr/local/bin/pylsp", "/usr/bin/pylsp"),
        mapOf("apt" to "python3-lsp-server", "apk" to "py3-lsp-server", "pacman" to "python-lsp-server")
    )

    /** Jupyter Notebook (which also brings JupyterLab). Needs pip; PEP 668 is bypassed with an env var. */
    val JUPYTER = Toolchain("Jupyter Notebook", listOf("/usr/local/bin/jupyter", "/usr/bin/jupyter")) { _, pm ->
        val deps = when (pm) {
            "apt" -> pkg(pm, "python3 python3-pip python3-venv")
            "apk" -> pkg(pm, "python3 py3-pip")
            "pacman" -> pkg(pm, "python python-pip")
            "dnf" -> pkg(pm, "python3 python3-pip")
            "zypper" -> pkg(pm, "python3 python3-pip")
            else -> null
        }
        deps?.let {
            it + "\nPIP_BREAK_SYSTEM_PACKAGES=1 python3 -m pip install --no-cache-dir notebook"
        }
    }

    val CC = packages(
        "C/C++ compiler", listOf("/usr/bin/g++"),
        mapOf("apt" to "build-essential", "apk" to "build-base", "pacman" to "base-devel",
            "dnf" to "gcc gcc-c++ make", "zypper" to "gcc gcc-c++ make")
    )
    val CLANGD = packages(
        "Clangd C/C++ LSP", listOf("/usr/bin/clangd", "/usr/local/bin/clangd"),
        mapOf("apt" to "clangd", "apk" to "clang-extra-tools", "pacman" to "clang", "dnf" to "clang-tools-extra")
    )

    val RUBY = packages("Ruby", listOf("/usr/bin/ruby"), all("ruby"))
    val SOLARGRAPH = Toolchain("Solargraph Ruby LSP", listOf("/usr/local/bin/solargraph", "/usr/bin/solargraph")) { _, pm ->
        (RUBY.install("", pm) ?: "") + "\ngem install --no-document -n /usr/local/bin solargraph"
    }

    val PHP = packages(
        "PHP", listOf("/usr/bin/php"),
        mapOf("apt" to "php-cli", "pacman" to "php", "dnf" to "php-cli", "zypper" to "php8")
    )

    val LUA = packages(
        "Lua", listOf("/usr/bin/lua5.4", "/usr/bin/lua"),
        mapOf("apt" to "lua5.4", "apk" to "lua5.4", "pacman" to "lua", "dnf" to "lua", "zypper" to "lua54")
    )

    val NODE = Toolchain("Node.js", listOf("/usr/local/bin/node", "/usr/bin/node")) { _, pm ->
        if (pm == "apk") pkg(pm, "nodejs npm") else pkg(pm, "curl ca-certificates " + (if (pm == "apt") "xz-utils" else "xz")) + "\n" +
                """base=https://nodejs.org/dist/latest-v24.x
curl -fsSL "${'$'}base/SHASUMS256.txt" -o /tmp/node.sums
file=${'$'}(grep -o 'node-v[0-9.]*-linux-arm64.tar.xz' /tmp/node.sums)
curl -fL "${'$'}base/${'$'}file" -o "/tmp/${'$'}file"
(cd /tmp && grep " ${'$'}file\${'$'}" node.sums | sha256sum -c -)
rm -rf /opt/node && mkdir -p /opt/node
tar -xJf "/tmp/${'$'}file" -C /opt/node --strip-components=1
ln -sf /opt/node/bin/node /opt/node/bin/npm /opt/node/bin/npx /usr/local/bin/
rm "/tmp/${'$'}file" /tmp/node.sums"""
    }
    val TSSERVER = Toolchain("JS/TS Language Server", listOf("/usr/local/bin/typescript-language-server", "/opt/node/bin/typescript-language-server")) { _, pm ->
        (NODE.install("", pm) ?: "") + "\nnpm install -g typescript-language-server typescript"
    }

    val RUST = Toolchain("Rust", listOf("/opt/cargo/bin/cargo", "/usr/bin/cargo")) { _, pm ->
        if (pm == "apk") pkg(pm, "rust cargo build-base") else
            (CC.install("", pm) ?: "") + "\n" + pkg(pm, "curl ca-certificates") + "\n" +
                    """curl --proto '=https' --tlsv1.2 -sSf https://sh.rustup.rs -o /tmp/rustup.sh
RUSTUP_HOME=/opt/rustup CARGO_HOME=/opt/cargo sh /tmp/rustup.sh -y --profile minimal --no-modify-path
RUSTUP_HOME=/opt/rustup CARGO_HOME=/opt/cargo /opt/cargo/bin/rustup component add rust-analyzer
rm /tmp/rustup.sh"""
    }

    val GO = Toolchain("Go", listOf("/usr/local/bin/go", "/usr/bin/go")) { _, pm ->
        if (pm == "apk") pkg(pm, "go") else pkg(pm, "curl ca-certificates") + "\n" +
                """version=${'$'}(curl -fsSL 'https://go.dev/VERSION?m=text' | head -n 1)
curl -fL "https://go.dev/dl/${'$'}version.linux-arm64.tar.gz" -o /tmp/go.tar.gz
rm -rf /usr/local/go
tar -xzf /tmp/go.tar.gz -C /usr/local
ln -sf /usr/local/go/bin/go /usr/local/go/bin/gofmt /usr/local/bin/
/usr/local/go/bin/go install golang.org/x/tools/gopls@latest
ln -sf ~/go/bin/gopls /usr/local/bin/gopls 2>/dev/null || true
rm /tmp/go.tar.gz"""
    }

    val DOTNET = Toolchain(".NET", listOf("/usr/local/bin/dotnet", "/usr/bin/dotnet", "/usr/sbin/dotnet")) { id, pm ->
        when {
            id == "ubuntu" -> pkg(pm, "dotnet-sdk-10.0")
            pm == "apk" -> pkg(pm, "dotnet10-sdk")
            pm == "pacman" -> pkg(pm, "dotnet-sdk")
            pm == "dnf" -> pkg(pm, "dotnet-sdk-10.0")
            else -> pkg(pm, "curl ca-certificates " + (if (pm == "apt") "libicu-dev" else "libicu")) + "\n" +
                    """curl -fsSL https://dot.net/v1/dotnet-install.sh -o /tmp/dotnet-install.sh
bash /tmp/dotnet-install.sh --channel 10.0 --install-dir /opt/dotnet
ln -sf /opt/dotnet/dotnet /usr/local/bin/dotnet
rm /tmp/dotnet-install.sh"""
        }
    }

    val DART = Toolchain("Dart", listOf("/usr/local/bin/dart", "/usr/bin/dart")) { _, pm ->
        if (pm == "apk") null else pkg(pm, "curl ca-certificates unzip") + "\n" +
                """curl -fL https://storage.googleapis.com/dart-archive/channels/stable/release/latest/sdk/dartsdk-linux-arm64-release.zip -o /tmp/dart.zip
rm -rf /opt/dart-sdk
unzip -q /tmp/dart.zip -d /opt
ln -sf /opt/dart-sdk/bin/dart /usr/local/bin/dart
rm /tmp/dart.zip"""
    }

    /**
     * The Flutter SDK, cloned with Git (there is no ready-made ARM64 download). Used here for web apps.
     * It writes into its own folder while running, so every user gets write access to it.
     */
    val FLUTTER = Toolchain("Flutter", listOf("/opt/flutter/.droidcode-ready")) { _, pm ->
        if (pm == "apk") null else pkg(pm, "curl ca-certificates git unzip zip " + (if (pm == "apt") "xz-utils" else "xz")) + "\n" +
                """rm -rf /opt/flutter
git clone --filter=blob:none -b stable https://github.com/flutter/flutter.git /opt/flutter
git config --system --replace-all safe.directory /opt/flutter '^/opt/flutter${'$'}'
/opt/flutter/bin/flutter config --no-analytics --enable-web
/opt/flutter/bin/flutter precache --web
ln -sf /opt/flutter/bin/flutter /usr/local/bin/flutter
chmod -R a+rwX /opt/flutter
touch /opt/flutter/.droidcode-ready"""
    }

    /**
     * Builds debug APKs on the device. Google ships its Android build tools and NDK for x86 computers only,
     * so these are community ARM64 builds (github.com/HomuHomu833), checked against a fixed SHA-256.
     * Needs [FLUTTER] to be installed first.
     */
    val ANDROID = Toolchain("Android APK tools", listOf("/opt/android-sdk/.droidcode-ready")) { _, pm ->
        if (pm != "apt") null else (ANDROID_INSTALL + "\n" +
                "cat > /usr/local/bin/droidcode-apk <<'DROIDCODE_APK'\n" + APK_SCRIPT + "\nDROIDCODE_APK\n" +
                "chmod 755 /usr/local/bin/droidcode-apk\n" +
                "touch /opt/android-sdk/.droidcode-ready").replace('§', '$')
    }

    // In the two scripts below "§" stands for "$", which Kotlin would otherwise read itself.
    private const val ANDROID_INSTALL = """[ "§(uname -m)" = aarch64 ] || { echo "Building APKs needs an ARM64 device."; exit 1; }
apt-get update
apt-get install -y curl ca-certificates xz-utils unzip openjdk-17-jdk-headless cmake ninja-build
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64
SDK=/opt/android-sdk
TMP=/opt/android-download
rm -rf §SDK §TMP && mkdir -p §TMP
curl -fL -o §TMP/sdk.tar.xz https://github.com/HomuHomu833/android-sdk-custom/releases/download/36.0.0/android-sdk-aarch64-linux-musl.tar.xz
echo "65842a532c56968535063992c0f8e86a9eed3cd5ffd31c21e448686d3dbff752  §TMP/sdk.tar.xz" | sha256sum -c -
tar -xf §TMP/sdk.tar.xz -C §TMP && mv §TMP/android-sdk §SDK && rm §TMP/sdk.tar.xz
FLUTTER_VERSIONS=/opt/flutter/packages/flutter_tools/lib/src/android/gradle_utils.dart
API=§(sed -n "s/^const.* compileSdkVersion = '\([0-9.]*\)'.*/\1/p" §FLUTTER_VERSIONS)
NDK=§(sed -n "s/^const.* ndkVersion = '\([0-9.]*\)'.*/\1/p" §FLUTTER_VERSIONS)
[ -n "§API" ] && [ -n "§NDK" ] || { echo "Could not read the Android versions this Flutter needs."; exit 1; }
yes | §SDK/cmdline-tools/latest/bin/sdkmanager --sdk_root=§SDK "platforms;android-§API"
# The Android Gradle plugin asks for build tools 36.0.0; without this it downloads the x86 ones.
if [ ! -d §SDK/build-tools/36.0.0 ]; then
    cp -a §SDK/build-tools/36.1.0 §SDK/build-tools/36.0.0
    sed -i 's/^Pkg.Revision.*/Pkg.Revision=36.0.0/' §SDK/build-tools/36.0.0/source.properties
    rm -f §SDK/build-tools/36.0.0/package.xml
fi
curl -fL -o §TMP/ndk.tar.xz https://github.com/HomuHomu833/android-ndk-custom/releases/download/r30/android-ndk-r30-aarch64-linux-musl.tar.xz
echo "c2a82ec7860c7047203daa7cc40a332526f07dcf648b911b276f60087b0ed287  §TMP/ndk.tar.xz" | sha256sum -c -
tar -xf §TMP/ndk.tar.xz -C §TMP
# Put it where Flutter looks for its NDK version.
mkdir -p §SDK/ndk && mv §TMP/android-ndk-r30 §SDK/ndk/§NDK
sed -i "s/^Pkg.Revision.*/Pkg.Revision = §NDK/" §SDK/ndk/§NDK/source.properties
rm -f §SDK/ndk/§NDK/package.xml
rm -rf §TMP
ANDROID_HOME=§SDK /opt/flutter/bin/flutter precache --android
chmod -R a+rwX /opt/flutter §SDK"""

    private const val APK_SCRIPT = """#!/bin/sh
# Builds a debug APK of the Flutter project in the current folder.
set -e
[ -f pubspec.yaml ] || { echo "Run this inside a Flutter project."; exit 1; }
case "§(pwd -P)" in
    /sdcard*|/storage*) echo "Move the project into ~/projects: shared storage cannot run build tools."; exit 1 ;;
esac
export ANDROID_HOME=/opt/android-sdk
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64
mkdir -p "§HOME/.gradle"
if ! grep -qs '^# DroidCode' "§HOME/.gradle/gradle.properties"; then
    cat >> "§HOME/.gradle/gradle.properties" <<END

# DroidCode: Android build settings for this device
android.aapt2FromMavenOverride=§ANDROID_HOME/build-tools/36.0.0/aapt2
org.gradle.jvmargs=-Xmx2g -XX:MaxMetaspaceSize=768m
org.gradle.daemon=false
org.gradle.vfs.watch=false
kotlin.compiler.execution.strategy=in-process
END
fi
name=§(sed -n 's/^name:[[:space:]]*\([a-z0-9_]*\).*/\1/p' pubspec.yaml)
flutter config --android-sdk "§ANDROID_HOME" > /dev/null
[ -d android ] || flutter create --platforms=android --project-name "§name" .
# Use the Linux CMake instead of the x86 one Gradle would download.
grep -qs '^cmake.dir=' android/local.properties || printf '
cmake.dir=/usr
' >> android/local.properties
flutter build apk --debug --target-platform android-arm64
apk=build/app/outputs/flutter-apk/app-debug.apk
if cp "§apk" "/sdcard/Download/§name-debug.apk" 2> /dev/null; then
    echo "APK copied to Download/§name-debug.apk. Open it in your Files app to install it."
else
    echo "APK: §(pwd)/§apk"
fi"""

    /** ASP.NET Core: part of the SDK on most distros, a separate package on some. Needed by web and Blazor projects. */
    val ASPNET = Toolchain(
        "ASP.NET Core",
        listOf(
            "/usr/lib/dotnet/shared/Microsoft.AspNetCore.App", "/usr/share/dotnet/shared/Microsoft.AspNetCore.App",
            "/opt/dotnet/shared/Microsoft.AspNetCore.App", "/usr/lib64/dotnet/shared/Microsoft.AspNetCore.App",
        ),
    ) { id, pm ->
        when {
            pm == "apk" -> pkg(pm, "dotnet10-sdk aspnetcore10-runtime")
            pm == "pacman" -> pkg(pm, "dotnet-sdk aspnet-runtime aspnet-targeting-pack")
            else -> DOTNET.install(id, pm) // the SDK from Microsoft's script or the distro includes it
        }
    }

    /** Composer and the PHP extensions Laravel and Symfony need. Only on distros where those are one package away. */
    val COMPOSER = Toolchain("Composer", listOf("/usr/local/bin/composer")) { _, pm ->
        val php = when (pm) {
            "apt" -> pkg(pm, "php-cli php-mbstring php-xml php-curl php-zip php-sqlite3 unzip curl ca-certificates git")
            "dnf" -> pkg(pm, "php-cli php-mbstring php-xml php-pdo php-pecl-zip unzip curl ca-certificates git")
            "pacman" -> pkg(pm, "php unzip curl ca-certificates git") + "\n" +
                    "sed -i -E 's/^;(extension=(iconv|zip|curl|openssl|pdo_sqlite|sqlite3|mbstring|xml|dom))/\\1/' /etc/php/php.ini"
            else -> null
        }
        php?.let {
            it + "\n" + """curl -fsSL https://getcomposer.org/installer -o /tmp/composer-setup.php
php /tmp/composer-setup.php --install-dir=/usr/local/bin --filename=composer
rm /tmp/composer-setup.php"""
        }
    }

    /** The Rails gem, plus the compilers and headers its dependencies are built with. */
    val RAILS = Toolchain("Rails", listOf("/usr/local/bin/rails")) { _, pm ->
        val deps = when (pm) {
            "apt" -> pkg(pm, "ruby-full build-essential libyaml-dev libffi-dev libssl-dev zlib1g-dev libsqlite3-dev git curl ca-certificates")
            "dnf" -> pkg(pm, "ruby ruby-devel gcc gcc-c++ make redhat-rpm-config libyaml-devel openssl-devel zlib-devel libffi-devel sqlite-devel git")
            "pacman" -> pkg(pm, "ruby base-devel sqlite libyaml git")
            else -> null
        }
        deps?.let { it + "\ngem install --no-document -n /usr/local/bin rails" }
    }

    /** Everything the Extensions screen can download. The same tools the Run button installs when needed. */
    val PACKS: List<LanguagePack> = listOf(
        LanguagePack("Git", "Version control, with GitHub sign-in in the Git screen", listOf(GIT)),
        LanguagePack("Java", "JDK, Maven and Java Language Server (JDT.LS)", listOf(JAVA, MAVEN, JDTLS)),
        LanguagePack("Python", "Python 3, venv and Python Language Server (pylsp)", listOf(PYTHON, VENV, PYLSP)),
        LanguagePack("Jupyter Notebook", "Jupyter server for notebooks in the browser (very large download)", listOf(PYTHON, JUPYTER)),
        LanguagePack("JavaScript / TypeScript", "Node.js, npm and TypeScript Language Server", listOf(NODE, TSSERVER)),
        LanguagePack("C / C++", "gcc, g++, make and Clangd LSP", listOf(CC, CLANGD)),
        LanguagePack("C# / .NET", ".NET SDK", listOf(DOTNET)),
        LanguagePack("Rust", "rustc, cargo and rust-analyzer LSP", listOf(RUST)),
        LanguagePack("Go", "Go compiler, tools and gopls LSP", listOf(GO)),
        LanguagePack("Dart", "Dart SDK with built-in Dart LSP", listOf(DART)),
        LanguagePack("Flutter", "Flutter SDK (very large download)", listOf(FLUTTER)),
        LanguagePack("Android APK", "Build debug APKs from Flutter apps (very large download)", listOf(FLUTTER, ANDROID)),
        LanguagePack("PHP", "PHP command line", listOf(PHP)),
        LanguagePack("Ruby", "Ruby interpreter and Solargraph LSP", listOf(RUBY, SOLARGRAPH)),
        LanguagePack("Ruby on Rails", "Rails and the tools its gems are built with", listOf(RUBY, RAILS, SOLARGRAPH)),
        LanguagePack("PHP frameworks", "Composer, for Laravel and Symfony", listOf(PHP, COMPOSER)),
        LanguagePack("Lua", "Lua 5.4", listOf(LUA)),
    )

    /** Single-quotes a string for the shell. */
    fun q(s: String) = "'" + s.replace("'", "'\\''") + "'"

    /** The nearest folder, from the file's own up to [stop], that contains a match. */
    private fun find(file: File, stop: File, match: (String) -> Boolean): File? {
        var dir: File? = file.absoluteFile.parentFile
        while (dir != null && dir != stop.absoluteFile) {
            val hit = dir.listFiles()?.filter { it.isFile && match(it.name) }?.minByOrNull { it.name }
            if (hit != null) return hit
            dir = dir.parentFile
        }
        return null
    }

    private fun named(vararg names: String): (String) -> Boolean = { it in names }

    /** Returns null if there is no runner for this file. */
    fun plan(file: File, stop: File): RunPlan? {
        val here = file.absoluteFile.parentFile ?: return null
        val name = q(file.name)
        val binary = "/tmp/droidcode-bin-\$(id -u)"
        fun one(tool: Toolchain, command: String, dir: File = here) = RunPlan(dir, command, listOf(tool))

        return when (file.extension.lowercase()) {
            "java", "kt" -> javaProject(file, stop)
                ?: if (file.extension.lowercase() == "java") one(JAVA, "run-java $name") else null
            // Run on a Flutter project's pubspec.yaml builds the APK.
            "yaml" ->
                if (file.name == "pubspec.yaml" && isFlutter(file)) RunPlan(here, "droidcode-apk", listOf(FLUTTER, ANDROID))
                else null
            "rs" -> {
                val cargo = find(file, stop, named("Cargo.toml"))
                if (cargo != null) one(RUST, "cargo run", cargo.parentFile!!)
                else one(RUST, "rustc $name -o $binary && $binary")
            }
            "cs", "razor", "cshtml" -> {
                val project = find(file, stop) { it.endsWith(".csproj") }
                if (project != null) {
                    val web = project.readText().contains("Microsoft.NET.Sdk.Web")
                    one(if (web) ASPNET else DOTNET, "dotnet run --project " + q(project.name), project.parentFile!!)
                }
                else one(DOTNET, "dotnet run $name")
            }
            "go" -> {
                val mod = find(file, stop, named("go.mod"))
                if (mod != null) one(GO, "go run .", here) else one(GO, "go run $name")
            }
            "c" -> one(CC, "gcc $name -o $binary -lm && $binary")
            "cpp", "cc", "cxx" -> one(CC, "g++ $name -o $binary && $binary")
            "py" -> python(file, stop)
            "js", "mjs", "cjs", "ts", "jsx", "tsx", "vue", "svelte", "astro", "html", "css" -> node(file, stop)
            "dart" -> {
                val pubspec = find(file, stop, named("pubspec.yaml"))
                if (pubspec != null && isFlutter(pubspec)) {
                    flutter(pubspec)
                } else if (pubspec != null) {
                    val relative = file.absolutePath.removePrefix(pubspec.parentFile!!.absolutePath + "/")
                    one(DART, "dart pub get && dart run " + q(relative), pubspec.parentFile!!)
                } else one(DART, "dart run $name")
            }
            "rb", "erb" -> ruby(file, stop)
            "php" -> php(file, stop)
            "lua" -> one(LUA, "if command -v lua5.4 >/dev/null; then lua5.4 $name; else lua $name; fi")
            "sh" -> RunPlan(here, "sh $name", emptyList())
            else -> null
        }
    }

    private fun isFlutter(pubspec: File) = pubspec.readText().contains(Regex("""sdk:\s*flutter"""))

    /** Serves a Flutter app as a web page. A project without a web folder gets one first. */
    private fun flutter(pubspec: File): RunPlan {
        val name = Regex("(?m)^name:\\s*([a-z0-9_]+)").find(pubspec.readText())?.groupValues?.get(1) ?: "app"
        val command = "{ [ -d web ] || flutter create --platforms=web --project-name $name . ; } && " +
                "flutter run -d web-server --web-hostname=localhost --web-port=8081"
        return RunPlan(pubspec.parentFile!!, command, listOf(FLUTTER))
    }

    private fun javaProject(file: File, stop: File): RunPlan? {
        val build = find(file, stop, named("gradlew", "pom.xml")) ?: return null
        val root = build.parentFile!!
        if (build.name == "gradlew") {
            val spring = listOf("build.gradle", "build.gradle.kts").map { File(root, it) }
                .any { it.isFile && it.readText().contains("org.springframework.boot") }
            return RunPlan(root, "sh gradlew " + (if (spring) "bootRun" else "run"), listOf(JAVA))
        }
        val goal = if (build.readText().contains("spring-boot")) "spring-boot:run" else "compile exec:java"
        return RunPlan(root, "mvn $goal", listOf(JAVA, MAVEN))
    }

    private fun python(file: File, stop: File): RunPlan {
        val here = file.absoluteFile.parentFile!!
        val django = if (file.name == "manage.py") " runserver" else ""
        val requirements = find(file, stop, named("requirements.txt"))
            ?: return RunPlan(here, "python3 " + q(file.name) + django, listOf(PYTHON))
        // Distros block system-wide pip, so projects with requirements get their own .venv.
        val root = requirements.parentFile!!
        val setup = "{ [ -f .venv/.ready ] || { python3 -m venv .venv && .venv/bin/pip install -r requirements.txt && touch .venv/.ready; }; }"
        // Inside a Django project, any file starts the server (the other files are not scripts).
        if (File(root, "manage.py").isFile) {
            return RunPlan(root, "$setup && .venv/bin/python manage.py runserver", listOf(VENV))
        }
        val relative = file.absolutePath.removePrefix(root.absolutePath + "/")
        return RunPlan(root, "$setup && .venv/bin/python " + q(relative) + django, listOf(VENV))
    }

    /** Rails apps start the Rails server. Anything else is run as a script. */
    private fun ruby(file: File, stop: File): RunPlan {
        val here = file.absoluteFile.parentFile!!
        val gemfile = find(file, stop, named("Gemfile"))
        if (gemfile != null && gemfile.readText().contains(Regex("""gem\s+["']rails["']"""))) {
            return RunPlan(gemfile.parentFile!!, "bin/rails server", listOf(RUBY, RAILS))
        }
        return RunPlan(here, "ruby " + q(file.name), listOf(RUBY))
    }

    /** Laravel and Symfony start their web servers. Anything else is run as a script. */
    private fun php(file: File, stop: File): RunPlan {
        val here = file.absoluteFile.parentFile!!
        val artisan = find(file, stop, named("artisan"))
        if (artisan != null) return RunPlan(artisan.parentFile!!, "php artisan serve", listOf(PHP, COMPOSER))
        val symfony = find(file, stop, named("symfony.lock"))
        if (symfony != null) return RunPlan(symfony.parentFile!!, "php -S 127.0.0.1:8000 -t public", listOf(PHP, COMPOSER))
        return RunPlan(here, "php " + q(file.name), listOf(PHP))
    }

    private fun node(file: File, stop: File): RunPlan? {
        val here = file.absoluteFile.parentFile!!
        val manifest = find(file, stop, named("package.json"))
        if (manifest != null) {
            val text = manifest.readText()
            val scripts = Regex("\"scripts\"\\s*:\\s*\\{((?:\"(?:\\\\.|[^\"\\\\])*\"|[^}\"])*)\\}").find(text)?.groupValues?.get(1) ?: ""
            val script = listOf("dev", "start").firstOrNull { Regex("\"$it\"\\s*:").containsMatchIn(scripts) }
            if (script != null) {
                return RunPlan(manifest.parentFile!!, "{ [ -d node_modules ] || npm install; } && npm run $script", listOf(NODE))
            }
        }
        return when (file.extension.lowercase()) {
            "js", "mjs", "cjs", "ts" -> RunPlan(here, "node " + q(file.name), listOf(NODE))
            else -> null
        }
    }

    /**
     * True if [path] exists inside the Linux folder [root]. Links are followed as Linux would see
     * them (absolute targets start at [root]). [readlink] returns null for anything but a link.
     */
    fun exists(root: File, path: String, readlink: (File) -> String?): Boolean {
        val todo = path.split('/').filter { it.isNotEmpty() }.toMutableList()
        var current = root
        var hops = 0
        while (todo.isNotEmpty()) {
            val part = todo.removeAt(0)
            if (part == ".") continue
            if (part == "..") {
                if (current != root) current = current.parentFile!!
                continue
            }
            if (part.contains('*')) {
                val pattern = Regex(part.split('*').joinToString(".*") { Regex.escape(it) })
                val rest = todo.joinToString("/")
                val base = current.path.removePrefix(root.path)
                return current.list()?.any { pattern.matches(it) && exists(root, "$base/$it/$rest", readlink) } == true
            }
            val next = File(current, part)
            val target = readlink(next)
            if (target == null) {
                current = next
            } else {
                if (++hops > 40) return false
                if (target.startsWith("/")) current = root
                todo.addAll(0, target.split('/').filter { it.isNotEmpty() })
            }
        }
        return current.exists()
    }
}