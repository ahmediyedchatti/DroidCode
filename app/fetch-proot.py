#!/usr/bin/env python3
"""Downloads proot, Starship and a Nerd Font into the app. Run once from the app/ folder."""
import hashlib, io, pathlib, tarfile, urllib.request

REPO = "https://packages.termux.dev/apt/termux-main/"
OUT = pathlib.Path(__file__).resolve().parent / "src/main/jniLibs/arm64-v8a"
USR = "data/data/com.termux/files/usr/"
WANTED = {
    "proot": {"bin/proot": "libproot.so", "libexec/proot/loader": "libproot-loader.so"},
    "libtalloc": {"lib/libtalloc.so.2": "libtalloc.so"},
    "libandroid-shmem": {"lib/libandroid-shmem.so": "libandroid-shmem.so"},
}


def get(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "DroidCode"})) as r:
        return r.read()


def data_tar(deb):
    assert deb[:8] == b"!<arch>\n", "not a .deb file"
    pos = 8
    while pos < len(deb):
        name = deb[pos:pos + 16].decode().strip().rstrip("/")
        size = int(deb[pos + 48:pos + 58])
        if name.startswith("data.tar"):
            return tarfile.open(fileobj=io.BytesIO(deb[pos + 60:pos + 60 + size]))
        pos += 60 + size + size % 2
    raise SystemExit("data.tar not found")


index = get(REPO + "dists/stable/main/binary-aarch64/Packages").decode()
packages = {}
for block in index.split("\n\n"):
    fields = dict(l.split(": ", 1) for l in block.splitlines() if ": " in l and not l.startswith(" "))
    packages[fields.get("Package")] = fields

OUT.mkdir(parents=True, exist_ok=True)
for package, files in WANTED.items():
    info = packages[package]
    deb = get(REPO + info["Filename"])
    if hashlib.sha256(deb).hexdigest() != info["SHA256"]:
        raise SystemExit(f"checksum mismatch for {package}")
    with data_tar(deb) as tar:
        members = {m.name.removeprefix("./"): m for m in tar.getmembers()}
        for source, target in files.items():
            member = members[USR + source]
            while member.issym():
                folder = member.name.rsplit("/", 1)[0]
                member = tar.getmember(folder + "/" + member.linkname)
            (OUT / target).write_bytes(tar.extractfile(member).read())
            print("wrote", OUT / target)

# Starship prompt: a static binary, shipped like a native library and bound into Linux.
STARSHIP = "https://github.com/starship/starship/releases/latest/download/starship-aarch64-unknown-linux-musl.tar.gz"
archive = get(STARSHIP)
if hashlib.sha256(archive).hexdigest() != get(STARSHIP + ".sha256").decode().split()[0]:
    raise SystemExit("checksum mismatch for starship")
with tarfile.open(fileobj=io.BytesIO(archive)) as tar:
    (OUT / "libstarship.so").write_bytes(tar.extractfile("starship").read())
    print("wrote", OUT / "libstarship.so")

# Terminal font with the prompt icons.
FONT = "https://github.com/ryanoasis/nerd-fonts/releases/latest/download/JetBrainsMono.tar.xz"
assets = pathlib.Path(__file__).resolve().parent / "src/main/assets"
assets.mkdir(parents=True, exist_ok=True)
with tarfile.open(fileobj=io.BytesIO(get(FONT))) as tar:
    member = next(m for m in tar.getmembers() if m.name.endswith("JetBrainsMonoNerdFontMono-Regular.ttf"))
    (assets / "terminal.ttf").write_bytes(tar.extractfile(member).read())
    print("wrote", assets / "terminal.ttf")
