#!/usr/bin/env python3
"""Writes the licence notices of everything that is built into an app."""

import argparse
import json
import pathlib
import re
import subprocess
import sys
import zipfile
from html.parser import HTMLParser
from xml.etree import ElementTree

ROOT = pathlib.Path(__file__).resolve().parents[2]
VENDORED = ROOT / "android" / "notices" / "licenses"
TRIPLES = ("aarch64-linux-android", "x86_64-linux-android")
NAMES = ("COPYING", "COPYRIGHT", "LICENCE", "LICENSE", "NOTICE", "UNLICENSE")
SHARED = {"cranelift-": "wasmtime", "pulley-": "wasmtime", "tonic-": "tonic", "wasmtime-": "wasmtime"}
APACHE = re.compile(r"apache.*2\.0", re.IGNORECASE)


class Text(HTMLParser):
    def __init__(self):
        super().__init__()
        self.parts = []
        self.hidden = 0

    def handle_starttag(self, tag, attrs):
        self.hidden += tag in ("script", "style")

    def handle_endtag(self, tag):
        self.hidden -= tag in ("script", "style")

    def handle_data(self, data):
        if not self.hidden:
            self.parts.append(data)


def read(path):
    return path.read_text(encoding="utf-8", errors="replace").strip()


def licence_files(directory):
    found = sorted(
        path
        for path in directory.rglob("*")
        if path.is_file() and path.name.upper().startswith(NAMES) and path.suffix != ".rs"
    )

    return [read(path) for path in found]


def linked_packages(crates):
    linked = {}
    everything = {}

    for triple in TRIPLES:
        metadata = json.loads(
            subprocess.check_output(
                ["cargo", "metadata", "--format-version", "1", "--locked", "--filter-platform", triple],
                cwd=ROOT,
            )
        )

        packages = {package["id"]: package for package in metadata["packages"]}
        nodes = {node["id"]: node for node in metadata["resolve"]["nodes"]}
        pending = [package["id"] for package in packages.values() if package["name"] in crates]
        everything.update(packages)

        while pending:
            current = pending.pop()

            if current in linked:
                continue

            linked[current] = packages[current]

            for dependency in nodes[current]["deps"]:
                package = packages[dependency["pkg"]]
                normal = any(kind["kind"] is None for kind in dependency["dep_kinds"])
                macro = any("proc-macro" in target["kind"] for target in package["targets"])

                if normal and not macro:
                    pending.append(dependency["pkg"])

    return sorted(linked.values(), key=lambda package: (package["name"], package["version"])), everything.values()


def crate_texts(package, everything):
    directory = pathlib.Path(package["manifest_path"]).parent
    texts = licence_files(directory)

    if texts:
        return texts

    if not (package["source"] or "").startswith("registry+"):
        for parent in directory.parents:
            texts = [read(path) for path in sorted(parent.glob("LICENSE*")) if path.is_file()]

            if texts or (parent / ".git").exists():
                return texts

    if (VENDORED / package["name"]).is_dir():
        return licence_files(VENDORED / package["name"])

    for prefix, donor in SHARED.items():
        if package["name"].startswith(prefix):
            for other in everything:
                if other["name"] == donor and other["license"] == package["license"]:
                    return licence_files(pathlib.Path(other["manifest_path"]).parent)

    return []


def standard_library():
    sysroot = pathlib.Path(subprocess.check_output(["rustc", "--print", "sysroot"], cwd=ROOT, text=True).strip())
    version = subprocess.check_output(["rustc", "--version"], cwd=ROOT, text=True).split()[1]
    title = f"Rust standard library {version} (MIT OR Apache-2.0)"
    documents = sysroot / "share" / "doc" / "rust"

    for apache, mit in (
        (documents / "licenses" / "Apache-2.0.txt", documents / "licenses" / "MIT.txt"),
        (documents / "LICENSE-APACHE", documents / "LICENSE-MIT"),
        (sysroot / "LICENSE-APACHE", sysroot / "LICENSE-MIT"),
    ):
        if not (apache.is_file() and mit.is_file()):
            continue

        others = [apache.with_name(f"{name}.txt") for name in ("LLVM-exception", "Unicode-3.0")]
        texts = [read(path) for path in (apache, mit, *others) if path.is_file()]
        report = documents / "COPYRIGHT-library.html"

        if report.is_file():
            parser = Text()
            parser.feed(read(report))
            texts.append(re.sub(r"\n\s*\n\s*", "\n\n", "".join(parser.parts)).strip())
        elif (apache.parent / "COPYRIGHT").is_file():
            texts.append(read(apache.parent / "COPYRIGHT"))

        return title, texts

    return title, []


def declared_licences(pom):
    names = ElementTree.parse(pom).getroot().findall("{*}licenses/{*}license/{*}name")

    return [name.text.strip() for name in names if name.text]


def library_texts(name, artifact, licences):
    texts = licence_files(VENDORED / name.split(":")[0])

    if artifact and zipfile.is_zipfile(artifact):
        with zipfile.ZipFile(artifact) as archive:
            for entry in sorted(archive.namelist()):
                title = entry.rsplit("/", 1)[-1].upper()

                if entry.startswith("META-INF/") and (title.startswith(NAMES) or "THIRD_PARTY_NOTICES" in title):
                    texts.append(archive.read(entry).decode("utf-8", errors="replace").strip())

    if licences and all(APACHE.search(licence) for licence in licences):
        texts.append(read(ROOT / "LICENSE"))

    return [text for text in texts if text]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", required=True, type=pathlib.Path)
    parser.add_argument("--crate", action="append", required=True)
    parser.add_argument("--library", action="append", default=[], nargs=3, metavar=("NAME", "POM", "ARTIFACT"))
    arguments = parser.parse_args()

    components = [standard_library()]
    packages, everything = linked_packages(set(arguments.crate))

    for package in packages:
        title = f"{package['name']} {package['version']} ({package['license']})"
        components.append((title, crate_texts(package, everything)))

    for name, pom, artifact in arguments.library:
        licences = declared_licences(pom)
        components.append((f"{name} ({', '.join(licences)})", library_texts(name, artifact, licences)))

    missing = [title for title, texts in components if not texts]

    if missing:
        sys.exit("no licence text for:\n  " + "\n  ".join(missing))

    users = {}

    for title, texts in components:
        for text in dict.fromkeys(texts):
            users.setdefault(text, []).append(title)

    sections = ["\n".join(titles) + "\n\n" + text for text, titles in users.items()]

    arguments.output.parent.mkdir(parents=True, exist_ok=True)
    arguments.output.write_text("\x1e".join(sections) + "\n", encoding="utf-8")
    print(f"notices of {len(components)} components: {arguments.output}")


if __name__ == "__main__":
    main()
