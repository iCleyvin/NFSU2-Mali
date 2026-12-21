"""Builds the disc images DiscImageTest reads: a fake NFSU2 folder (random bytes, not the real game) written as
ISO 9660, ISO 9660 + Joliet, ISO 9660 + UDF 2.60, a raw 2352-byte CD image, a Nero-style image, a cut image, a disc
that only holds an InstallShield installer, and a file that is no disc. Needs pycdlib (pure Python)."""
import hashlib, io, os, random, sys
import pycdlib

out = sys.argv[1]
random.seed(2026)
game = os.path.join(out, "juego")
FILES = {  # path in the game folder: size
    "SPEED2.EXE": 300_000, "CARS/TEXTURES.BIN": 5_000_000, "CARS/350Z/GEOMETRY.BIN": 70_000,
    "LANGUAGES/ENGLISH.BIN": 12_345, "LANGUAGES/SPANISH.BIN": 23_456, "LANGUAGES/FRENCH.BIN": 34_567,
    "GLOBAL/GLOBALA.BUN": 2048 * 3, "GLOBAL/EMPTY.DAT": 0, "MOVIES/INTRO.VP6": 1_000_001,
    "SOUND/PFDATA/A.ASF": 4096, "TRACKS/L4RA/STREAML4RA.BUN": 777_777,
}
LONG = {"SCRIPTS/NFSUnderground2.WidescreenFix.dat": 999}  # only Joliet and UDF keep such a name

def write_tree(files):
    for path, size in files.items():
        full = os.path.join(game, path)
        os.makedirs(os.path.dirname(full), exist_ok=True)
        with open(full, "wb") as f: f.write(random.randbytes(size))

def iso_name(part, file=False):
    """The ISO 9660 name of a path part: upper case, no spaces, one dot, at most 30 characters."""
    part = part.upper().replace(" ", "_")
    if not file: return part[:30]
    stem, _, ext = part.rpartition(".")
    return stem.replace(".", "_")[:26] + "." + ext[:3] + ";1"

def add(iso, files, top, joliet=False, udf=False):
    made = set()
    for path in sorted(files):
        parts = (top + path).split("/")
        for i in range(1, len(parts)):
            d = "/".join(parts[:i])
            if d in made: continue
            made.add(d)
            kw = {"iso_path": "/" + "/".join(iso_name(p) for p in parts[:i])}
            if joliet: kw["joliet_path"] = "/" + d
            if udf: kw["udf_path"] = "/" + d
            iso.add_directory(**kw)
        data = open(os.path.join(game, path), "rb").read()
        kw = {"iso_path": "/" + "/".join([iso_name(p) for p in parts[:-1]] + [iso_name(parts[-1], True)])}
        if joliet: kw["joliet_path"] = "/" + top + path
        if udf: kw["udf_path"] = "/" + top + path
        iso.add_fp(io.BytesIO(data), len(data), **kw)

def build(name, files, top="", joliet=False, udf=False):
    iso = pycdlib.PyCdlib()
    iso.new(interchange_level=3, joliet=3 if joliet else None, udf="2.60" if udf else None)
    add(iso, files, top, joliet, udf)
    path = os.path.join(out, name)
    iso.write(path); iso.close()
    return path

write_tree(FILES); write_tree(LONG)
both = dict(FILES, **LONG)
build("plano.iso", FILES)
joliet = build("joliet.iso", both, top="Need for Speed Underground 2/", joliet=True)
build("udf.iso", both, top="NFSU2/", udf=True)
# Raw CD: each 2048-byte sector in a 2352-byte mode 1 sector (sync, header, data, zeroed EDC/ECC).
data = open(joliet, "rb").read()
with open(os.path.join(out, "crudo.bin"), "wb") as f:
    for i in range(len(data) // 2048):
        f.write(b"\x00" + b"\xff" * 10 + b"\x00" + bytes([0, 2, i % 75, 1]) + data[i * 2048:(i + 1) * 2048] + bytes(288))
open(os.path.join(out, "nero.nrg"), "wb").write(bytes(307200) + data)
open(os.path.join(out, "cortado.iso"), "wb").write(data[: len(data) * 2 // 3])
open(os.path.join(out, "nodisco.iso"), "wb").write(random.randbytes(200_000))
# A disc with the installer only, like the original NFSU2 discs probably are.
os.makedirs(os.path.join(out, "instalador"), exist_ok=True)
inst = {"SETUP.EXE": b"MZ" + random.randbytes(5000), "DATA1.HDR": b"ISc(" + random.randbytes(3000),
        "DATA1.CAB": b"ISc(" + random.randbytes(90000), "AUTORUN.INF": b"[autorun]\r\nopen=AutoRun.exe\r\n"}
iso = pycdlib.PyCdlib(); iso.new(interchange_level=3, joliet=3)
for n, b in inst.items(): iso.add_fp(io.BytesIO(b), len(b), iso_path="/" + n + ";1", joliet_path="/" + n)
iso.write(os.path.join(out, "instalador.iso")); iso.close()
# The only real NFSU2 PC disc we have seen is a third-party repack with an Inno Setup installer.
inno = {"SETUP.EXE": b"MZ" + random.randbytes(5000) + b"Inno Setup Setup Data (5.5.0)", "SETUP-1.BIN": b"idska32\x1a" + random.randbytes(80000),
        "SETUP-2.BIN": b"idska32\x1a" + random.randbytes(80000), "AUTORUN.INF": b"[autorun]\r\nopen=setup.exe\r\n"}
iso = pycdlib.PyCdlib(); iso.new(interchange_level=3, joliet=3)
for n, b in inno.items(): iso.add_fp(io.BytesIO(b), len(b), iso_path="/" + n.replace("-", "_") + ";1", joliet_path="/" + n.lower())
iso.write(os.path.join(out, "inno.iso")); iso.close()
with open(os.path.join(out, "esperado.txt"), "w") as f:
    for path in sorted(both):
        f.write("%s %d %s\n" % (path, os.path.getsize(os.path.join(game, path)), hashlib.sha256(open(os.path.join(game, path), "rb").read()).hexdigest()))
