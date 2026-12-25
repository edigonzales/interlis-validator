"""Check the public CLI ZIP and the five public SDK JARs against the tested payload."""
from pathlib import Path
from urllib.request import urlopen
from xml.etree import ElementTree
from zipfile import ZipFile


def verify(artifact, extension, expected):
    base = f"https://jars.sogeo.services/snapshots/guru/interlis/{artifact}/{version}/"
    with urlopen(base + "maven-metadata.xml", timeout=60) as response:
        entries = ElementTree.parse(response).findall(f".//snapshotVersion[extension='{extension}']")
    snapshot, = (entry.findtext("value") for entry in entries if entry.find("classifier") is None)
    if not snapshot.startswith(version.removesuffix("SNAPSHOT")):
        raise ValueError(f"Unexpected snapshot version for {artifact}: {snapshot}")
    url = f"{base}{artifact}-{snapshot}.{extension}"
    with urlopen(url, timeout=60) as response:
        if response.read() != expected:
            raise ValueError(f"Snapshot differs from the tested distribution: {url}")
    print(url)


bundle = "interlis-validator-bindist"
archive, = Path("publication/validator").glob("*.zip")
version = archive.stem.removeprefix(bundle + "-")
verify(bundle, "zip", archive.read_bytes())
with ZipFile(archive) as tested:
    for suffix in ("", "-host", "-functions", "-jts", "-mvstore"):
        module = "interlis-validation" + suffix
        verify(module, "jar", tested.read(f"lib/{module}-{version}.jar"))
