package com.shadowlord.codeide

import android.content.Context
import android.graphics.Color
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

enum class Kind {
    /** images.linuxcontainers.org: a = distro folder, b = release folder or "@highest". */
    LXC,

    /** A directory with a SHA256SUMS file: a = base URL, b = file name regex, c = optional "|"-separated SHA256SUMS URLs. */
    SUMS,
}

class Distro(
    val id: String,
    val name: String,
    val blurb: String,
    val packageManager: String,
    val sizeHint: String?,
    val accent: Int,
    val kind: Kind,
    val a: String,
    val b: String,
    val c: String = "",
)

object Catalog {
    val all = listOf(
        Distro(
            "ubuntu", "Ubuntu 24.04 LTS",
            "The most popular choice. Huge package selection and the most tutorials.",
            "apt", "28 MB", Color.parseColor("#E95420"), Kind.SUMS,
            "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/",
            "ubuntu-base-.*-base-arm64\\.tar\\.gz",
        ),
        Distro(
            "debian", "Debian 13 (trixie)",
            "Stable and lean. Many other distros are built on it.",
            "apt", null, Color.parseColor("#D70A53"), Kind.LXC, "debian", "trixie",
        ),
        Distro(
            "kali", "Kali Linux (minimal)",
            "Security and penetration-testing tools, added on demand.",
            "apt", "137 MB", Color.parseColor("#367BF0"), Kind.SUMS,
            "https://kali.download/nethunter-images/current/rootfs/",
            "kali-nethunter-rootfs-minimal-arm64\\.tar\\.xz",
            "https://kali.download/nethunter-images/current/rootfs/SHA256SUMS|https://kali.download/nethunter-images/current/SHA256SUMS",
        ),
        Distro(
            "alpine", "Alpine Linux",
            "Tiny and fast. A good fit when storage is tight.",
            "apk", null, Color.parseColor("#0D597F"), Kind.LXC, "alpine", "@highest",
        ),
        Distro(
            "arch", "Arch Linux",
            "Rolling release with the newest packages.",
            "pacman", null, Color.parseColor("#1793D1"), Kind.LXC, "archlinux", "current",
        ),
        Distro(
            "fedora", "Fedora",
            "Fresh, upstream-first packages from the Fedora community.",
            "dnf", null, Color.parseColor("#3C6EB4"), Kind.LXC, "fedora", "@highest",
        ),
        Distro(
            "opensuse", "openSUSE Tumbleweed",
            "Rolling release with strong system tooling.",
            "zypper", null, Color.parseColor("#73BA25"), Kind.LXC, "opensuse", "tumbleweed",
        ),
    )

    fun byId(id: String?): Distro? = all.firstOrNull { it.id == id }
}

object DistroStore {
    fun dir(ctx: Context): File = File(ctx.filesDir, "distros").apply { mkdirs() }
    fun archive(ctx: Context, d: Distro) = File(dir(ctx), d.id + ".rootfs")
    fun partial(ctx: Context, d: Distro) = File(dir(ctx), d.id + ".rootfs.part")
    fun isDownloaded(ctx: Context, d: Distro) = archive(ctx, d).isFile
}

object Http {
    fun open(url: String, from: Long = 0): HttpURLConnection {
        if (!url.startsWith("https://")) throw IOException("Only https:// links are allowed")
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000
        c.readTimeout = 30_000
        c.setRequestProperty("User-Agent", "DroidCode/0.1")
        if (from > 0) c.setRequestProperty("Range", "bytes=$from-")
        return c
    }

    fun text(url: String, maxBytes: Int = 2_000_000): String {
        val c = open(url)
        try {
            if (c.responseCode != 200) throw IOException("HTTP ${c.responseCode} for $url")
            val out = java.io.ByteArrayOutputStream()
            c.inputStream.use { ins ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > maxBytes) throw IOException("Response is too large")
                }
            }
            return out.toString("UTF-8")
        } finally {
            c.disconnect()
        }
    }
}

class Resolved(val url: String, val sha256: String)

/** Works out the current download link and its published SHA-256 at download time (builds rotate often). */
object Resolver {
    private val SUM_LINE = Regex("^([0-9a-fA-F]{64})\\s+\\*?(.+)$")

    fun resolve(d: Distro): Resolved = when (d.kind) {
        Kind.LXC -> lxc(d)
        Kind.SUMS -> sums(d)
    }

    private fun parseSums(text: String): List<Pair<String, String>> =
        text.lines().mapNotNull { line ->
            SUM_LINE.matchEntire(line.trim())?.let { it.groupValues[1].lowercase() to it.groupValues[2].trim() }
        }

    private fun sums(d: Distro): Resolved {
        val candidates = if (d.c.isBlank()) listOf(d.a + "SHA256SUMS") else d.c.split("|")
        val re = Regex(d.b)
        var last: Exception? = null
        for (u in candidates) {
            try {
                val hit = parseSums(Http.text(u)).firstOrNull { re.matches(it.second.substringAfterLast('/')) }
                if (hit != null) return Resolved(d.a + hit.second.substringAfterLast('/'), hit.first)
            } catch (e: IOException) {
                last = e
            }
        }
        throw IOException("No verified download found for ${d.name}" + (last?.message?.let { " ($it)" } ?: ""))
    }

    private fun lxc(d: Distro): Resolved {
        val root = "https://images.linuxcontainers.org/images/${d.a}/"
        val release = if (d.b == "@highest") highest(root, d) else d.b
        val dir = "$root$release/arm64/default/"
        val builds = Regex("href=\"(\\d{8}_\\d{2}(?:%3A|:)\\d{2})/?\"")
            .findAll(Http.text(dir)).map { it.groupValues[1] }.toList()
        val latest = builds.maxOrNull() ?: throw IOException("No arm64 build of ${d.name} is published right now")
        val build = "$dir$latest/"
        val hash = parseSums(Http.text(build + "SHA256SUMS"))
            .firstOrNull { it.second.substringAfterLast('/') == "rootfs.tar.xz" }?.first
            ?: throw IOException("No checksum is published for ${d.name}")
        return Resolved(build + "rootfs.tar.xz", hash)
    }

    private fun highest(root: String, d: Distro): String {
        val versions = Regex("href=\"(\\d+(?:\\.\\d+)*)/\"").findAll(Http.text(root)).map { it.groupValues[1] }.toList()
        return versions.maxWithOrNull(Comparator<String> { a, b -> compareVersions(a, b) })
            ?: throw IOException("No releases of ${d.name} found")
    }

    private fun compareVersions(a: String, b: String): Int {
        val x = a.split('.').map { it.toInt() }
        val y = b.split('.').map { it.toInt() }
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }
}
