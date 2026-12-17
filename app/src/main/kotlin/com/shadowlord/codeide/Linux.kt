package com.shadowlord.codeide

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.system.Os
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.File
import com.shadowlord.codeide.git.ExecResult
import com.shadowlord.codeide.git.ProcessRunner
import java.io.IOException
import java.util.zip.GZIPInputStream

/** Unpacks a downloaded rootfs and builds the proot command that runs a shell inside it. */
object Linux {
    private val main = Handler(Looper.getMainLooper())

    @Volatile var installing = false
        private set

    fun rootfs(ctx: Context, d: Distro) = File(DistroStore.dir(ctx), d.id)

    /**
     * The user's home folder on the device. It lives next to the unpacked systems, not inside one,
     * so every distro shares it and reinstalling a distro keeps your projects.
     */
    fun homeDir(ctx: Context, asRoot: Boolean = false): File {
        val name = if (asRoot) "" else Prefs.user(ctx).orEmpty()
        return File(ctx.filesDir, "home/" + name.ifEmpty { "root" })
    }

    private fun proot(ctx: Context) = File(ctx.applicationInfo.nativeLibraryDir, "libproot.so")

    /** The distro chosen by the user, if it has been unpacked. */
    fun ready(ctx: Context): Distro? =
        Catalog.byId(Prefs.distro(ctx))?.takeIf { rootfs(ctx, it).isDirectory }

    /** Unpacks in the background. [done] runs on the main thread with an error message, or null on success. */
    fun install(ctx: Context, d: Distro, done: (String?) -> Unit) {
        if (installing) return
        installing = true
        val app = ctx.applicationContext
        Thread {
            val error = try {
                unpack(app, d)
                null
            } catch (e: Exception) {
                e.message ?: e.javaClass.simpleName
            }
            installing = false
            main.post { done(error) }
        }.start()
    }

    private fun unpack(ctx: Context, d: Distro) {
        val tmp = File(DistroStore.dir(ctx), d.id + ".tmp")
        delete(tmp)
        if (!tmp.mkdirs()) throw IOException("Cannot create " + tmp)

        val archive = DistroStore.archive(ctx, d)
        BufferedInputStream(archive.inputStream()).use { raw ->
            raw.mark(2)
            val gzip = raw.read() == 0x1f && raw.read() == 0x8b
            raw.reset()
            val stream = if (gzip) GZIPInputStream(raw, 64 * 1024) else XZInputStream(raw)
            RootfsTar.extract(BufferedInputStream(stream, 64 * 1024), tmp, object : RootfsTar.Fs {
                override fun symlink(target: String, link: File) = Os.symlink(target, link.path)
                override fun chmod(file: File, mode: Int) = Os.chmod(file.path, mode)
            })
        }

        // Some archives (Kali) wrap everything in one top-level folder.
        val root = if (File(tmp, "etc").isDirectory) {
            tmp
        } else {
            tmp.listFiles()?.singleOrNull { File(it, "etc").isDirectory }
                ?: throw IOException("This archive does not contain a Linux system")
        }
        configure(root)

        val target = rootfs(ctx, d)
        delete(target)
        if (!root.renameTo(target)) throw IOException("Could not finish the installation")
        if (tmp.exists()) delete(tmp)
    }

    private fun configure(root: File) {
        val etc = File(root, "etc")
        fun write(name: String, text: String) {
            val f = File(etc, name)
            f.delete() // may be a dangling symlink
            f.writeText(text)
        }
        write("resolv.conf", "nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
        write("hosts", "127.0.0.1 localhost\n::1 localhost\n")
        // apt cannot switch to its _apt user under proot.
        if (File(etc, "apt/apt.conf.d").isDirectory) {
            write("apt/apt.conf.d/99droidcode", "APT::Sandbox::User \"root\";\n")
        }
        File(root, "root").mkdirs()
        File(root, "tmp").mkdirs()
    }

    /** Deletes a tree without following symlinks. */
    private fun delete(f: File) {
        val isLink = runCatching { android.system.OsConstants.S_ISLNK(Os.lstat(f.path).st_mode) }.getOrDefault(false)
        if (!isLink && f.isDirectory) f.listFiles()?.forEach { delete(it) }
        f.delete()
    }

    class Command(val exe: String, val args: Array<String>, val env: Array<String>)

    private class Account(val name: String, val uid: Int, val gid: Int, val home: String)

    private val ROOT = Account("root", 0, 0, "/root")
    private const val MARK = "DroidCode user"

    /** Adds the chosen user to /etc/passwd and /etc/group, or returns root. */
    private fun account(root: File, name: String): Account {
        if (name.isEmpty() || name == "root") return ROOT
        val passwd = File(root, "etc/passwd")
        val group = File(root, "etc/group")
        val users = passwd.readLines().filter { it.isNotBlank() }
        users.map { it.split(':') }.firstOrNull { it.size >= 6 && it[0] == name }?.let {
            return Account(name, it[2].toInt(), it[3].toInt(), it[5])
        }
        // Drop the user we added earlier (renamed), then pick a free id.
        val old = users.filter { it.split(':').getOrNull(4) == MARK }.map { it.substringBefore(':') }.toSet()
        val keptUsers = users.filter { it.substringBefore(':') !in old }
        val keptGroups = group.readLines().filter { it.isNotBlank() && it.substringBefore(':') !in old && it.substringBefore(':') != name }
        val taken = (keptUsers + keptGroups).mapNotNull { it.split(':').getOrNull(2)?.toIntOrNull() }.toSet()
        val id = generateSequence(1000) { it + 1 }.first { it !in taken }
        val shell = if (File(root, "bin/bash").exists() || File(root, "usr/bin/bash").exists()) "/bin/bash" else "/bin/sh"
        passwd.writeText((keptUsers + "$name:x:$id:$id:$MARK:/home/$name:$shell").joinToString("\n", postfix = "\n"))
        group.writeText((keptGroups + "$name:x:$id:").joinToString("\n", postfix = "\n"))
        return Account(name, id, id, "/home/$name")
    }

    /** Home folder, prompt and helper commands. Safe to run before every session. */
    private fun prepare(ctx: Context, root: File, a: Account, home: File) {
        File(root, a.home.removePrefix("/")).mkdirs() // the empty folder the real home is mounted on
        home.mkdirs()
        File(home, "projects").mkdirs()

        val profile = File(home, ".profile")
        if (!profile.exists()) profile.writeText("[ -f ~/.bashrc ] && . ~/.bashrc\n")
        val rc = File(home, ".bashrc")
        if (!rc.exists()) File(root, "etc/skel/.bashrc").let { if (it.isFile) it.copyTo(rc) }
        val text = if (rc.exists()) rc.readText() else ""
        if (!text.contains("/etc/droidcode.bashrc")) {
            rc.writeText(text + "\n[ -f /etc/droidcode.bashrc ] && . /etc/droidcode.bashrc\n")
        }
        File(root, "etc/droidcode.bashrc").writeText(asset(ctx, "droidcode.bashrc"))
        // Written once, so the user's edits are kept.
        val config = File(home, ".config/starship.toml")
        if (!config.exists()) {
            config.parentFile?.mkdirs()
            config.writeText(asset(ctx, "starship.toml"))
        }
        nameAndroidGroups(root)

        script(root, "run-java", "javac \"\$1\" && exec java \"\${1%.java}\"")
        script(
            root, "sudo",
            "[ \"\$(id -u)\" = 0 ] && exec \"\$@\"\n" +
                "echo 'sudo does not work here. Tap the TERMINAL header and open a root shell.' >&2\nexit 1",
        )
    }

    private fun asset(ctx: Context, name: String) = ctx.assets.open(name).bufferedReader().use { it.readText() }

    /** Android adds its own groups to the app; name them so `groups` stops warning. */
    private fun nameAndroidGroups(root: File) {
        val file = File(root, "etc/group")
        val lines = file.readLines().filter { it.isNotBlank() }
        val known = lines.mapNotNull { it.split(':').getOrNull(2)?.toIntOrNull() }.toSet()
        val missing = File("/proc/self/status").readLines()
            .firstOrNull { it.startsWith("Groups:") }
            ?.removePrefix("Groups:")?.trim()?.split(Regex("\\s+"))
            ?.mapNotNull { it.toIntOrNull() }
            ?.filter { it !in known }
            .orEmpty()
        if (missing.isNotEmpty()) {
            file.writeText((lines + missing.map { "android_$it:x:$it:" }).joinToString("\n", postfix = "\n"))
        }
    }

    /** True if the Run button can use the quiet __dc helper in this distro. */
    fun hasBash(ctx: Context, d: Distro) =
        File(rootfs(ctx, d), "bin/bash").exists() || File(rootfs(ctx, d), "usr/bin/bash").exists()

    /** Saves what the Run button should do; the shell function __dc executes it. */
    fun writeRunScript(ctx: Context, d: Distro, title: String, command: String) {
        val quoted = "'" + title.replace("'", "'\\''") + "'"
        File(rootfs(ctx, d), "tmp/.droidcode-run")
            .writeText("${Languages.ENV}\nprintf '\\033[2m▶ %s\\033[0m\\n' $quoted\n$command\n")
    }

    private fun script(root: File, name: String, body: String) {
        val f = File(root, "usr/local/bin/$name")
        f.parentFile?.mkdirs()
        f.writeText("#!/bin/sh\n$body\n")
        Os.chmod(f.path, 493) // 0755
    }

    fun has(ctx: Context, d: Distro, tool: Toolchain): Boolean = tool.checks.any { path ->
        Languages.exists(rootfs(ctx, d), path) { f -> runCatching { Os.readlink(f.path) }.getOrNull() }
    }

    fun installScriptPath(scriptId: String = ""): String =
        if (scriptId.isEmpty()) "/tmp/.droidcode-install" else "/tmp/.droidcode-install-$scriptId"

    /** Writes the root script that installs [tools]. Returns a tool the distro cannot install, or null. */
    fun writeInstallScript(ctx: Context, d: Distro, tools: List<Toolchain>, scriptId: String = ""): Toolchain? {
        val steps = tools.map { it.install(d.id, d.packageManager) ?: return it }
        val filename = installScriptPath(scriptId).removePrefix("/")
        File(rootfs(ctx, d), filename)
            .writeText("set -ex\nexport DEBIAN_FRONTEND=noninteractive\n" + steps.joinToString("\n") + "\n")
        return null
    }

    /** Runs [script] in the Linux environment as the current user and returns what it printed. Blocks: call it off the main thread. */
    fun exec(ctx: Context, d: Distro, script: String, timeoutSeconds: Int = 180): ExecResult {
        val c = try { command(ctx, d, asRoot = false, script = script) } catch (e: Exception) { return ExecResult(-1, e.message ?: "Cannot start Linux") }
        return ProcessRunner.run(c.args.toList(), c.env, timeoutSeconds)
    }

    /** With [script] the shell runs that one command and exits, instead of staying open for typing. */
    fun command(ctx: Context, d: Distro, asRoot: Boolean, script: String? = null): Command {
        val exe = proot(ctx)
        if (!exe.canExecute()) throw IOException("proot is missing from this build. Run fetch-proot.py, then rebuild.")
        val lib = ctx.applicationInfo.nativeLibraryDir
        val root = rootfs(ctx, d)

        // Android only packages lib*.so names, but proot asks for libtalloc.so.2.
        val links = File(ctx.filesDir, "lib").apply { mkdirs() }
        val talloc = File(links, "libtalloc.so.2")
        talloc.delete() // nativeLibraryDir moves on every app update
        Os.symlink("$lib/libtalloc.so", talloc.path)
        val prootTmp = File(ctx.cacheDir, "proot").apply { mkdirs() }

        val account = if (asRoot) ROOT else account(root, Prefs.user(ctx).orEmpty())
        val hostHome = homeDir(ctx, asRoot).apply { mkdirs() }
        prepare(ctx, root, account, hostHome)

        val args = mutableListOf(
            exe.path,
            "--kill-on-exit", "--link2symlink", "--sysvipc", "-L",
            "-i", "${account.uid}:${account.gid}",
            "-r", root.path,
            "-b", "/dev", "-b", "/proc", "-b", "/sys",
            "-b", "${root.path}/tmp:/dev/shm",
            // Same path inside and outside, so "cd <project>" works unchanged.
            "-b", ctx.filesDir.path,
            "-b", "${hostHome.path}:${account.home}",
        )
        val starship = File(lib, "libstarship.so")
        if (starship.canExecute()) {
            File(root, "usr/local/bin/starship").apply { if (!exists()) createNewFile() }
            args += listOf("-b", "${starship.path}:/usr/local/bin/starship")
        }
        if (File("/storage/emulated/0").canRead()) args += listOf("-b", "/storage", "-b", "/storage/emulated/0:/sdcard")
        val shell = if (File(root, "bin/bash").exists() || File(root, "usr/bin/bash").exists()) "/bin/bash" else "/bin/sh"
        args += listOf(
            "-w", account.home,
            "/usr/bin/env", "-i",
            "HOME=${account.home}",
            "USER=${account.name}",
            "LOGNAME=${account.name}",
            "TERM=xterm-256color",
            "COLORTERM=truecolor",
            "LANG=C.UTF-8",
            "TMPDIR=/tmp",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
        ) + if (script == null) listOf(shell, "-l") else listOf(shell, "-lc", script)
        val env = arrayOf(
            "TERM=xterm-256color",
            "LD_LIBRARY_PATH=${links.path}:$lib",
            "PROOT_LOADER=$lib/libproot-loader.so",
            "PROOT_TMP_DIR=${prootTmp.path}",
        )
        return Command(exe.path, args.toTypedArray(), env)
    }
}
