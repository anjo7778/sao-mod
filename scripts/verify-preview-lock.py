"""Verify the packaged preview lock against the actual build and official version metadata.
No floating-version dependencies and no publication if a required dependency is missing.
"""
import json
import pathlib
import re
import urllib.request
import urllib.parse
import zipfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
LOCK_PATH = "META-INF/sao-mts-dependencies.json"
lock = json.loads((ROOT / "src/main/resources" / LOCK_PATH).read_text())
assert set(lock) == {"schema", "minecraft", "loader", "minimum_neoforge", "mods"}
assert lock["schema"] == 1 and lock["minecraft"] == "1.21.1" and lock["loader"] == "neoforge"
properties = dict(line.split("=", 1) for line in (ROOT / "gradle.properties").read_text().splitlines()
                  if line.strip() and not line.lstrip().startswith("#") and "=" in line)
assert properties["neo_version"] == lock["minimum_neoforge"]
assert properties["minecraft_version"] == lock["minecraft"]
jars = [p for p in (ROOT / "build/libs").glob("*.jar") if not p.name.endswith(("-sources.jar", "-javadoc.jar"))]
assert len(jars) == 1, "Exactly one executable release JAR required"
with zipfile.ZipFile(jars[0]) as jar:
    assert jar.namelist().count(LOCK_PATH) == 1
    assert json.loads(jar.read(LOCK_PATH)) == lock
    assert "META-INF/neoforge.mods.toml" in jar.namelist()
pins = {p["project"]: p["version"] for p in lock["mods"]}
assert pins == {"vu3NZ5Ma": "8HHhJt6i", "8BmcQJ2H": "RVIo5f6E", "Fsvx2bdR": "ZgAHzqRi", "NfOLe8St": "Uq0vPJIE"}
assert len(lock["mods"]) == len(pins)
assert all(p["provider"] == "modrinth" for p in lock["mods"])
gradle = (ROOT / "build.gradle").read_text()
for project, version in pins.items():
    assert f"localRuntime('maven.modrinth:{project}:{version}')" in gradle
    request = urllib.request.Request("https://api.modrinth.com/v2/version/" + version,
                                     headers={"User-Agent": "anjo7778/SAO-preview-build dependency verification"})
    with urllib.request.urlopen(request, timeout=30) as response:
        assert urllib.parse.urlsplit(response.geturl()).hostname == "api.modrinth.com"
        metadata = json.load(response)
    assert metadata["id"] == version and metadata["project_id"] == project
    assert "1.21.1" in metadata["game_versions"] and "neoforge" in metadata["loaders"]
    for dep in metadata.get("dependencies", []):
        if dep.get("dependency_type") == "required":
            dep_project, dep_version = dep.get("project_id"), dep.get("version_id")
            assert (dep_version in pins.values() if dep_version else dep_project in pins), f"Unpinned required dependency: {dep}"
            assert not dep_version or not dep_project or pins.get(dep_project) == dep_version
        if dep.get("dependency_type") == "incompatible":
            assert dep.get("project_id") not in pins and dep.get("version_id") not in pins.values()
    files = [f for f in metadata["files"] if f["filename"].lower().endswith(".jar")
             and not f["filename"].lower().endswith(("-sources.jar", "-javadoc.jar", "-dev.jar"))]
    primary = [f for f in files if f.get("primary")]
    selected = primary[0] if len(primary) == 1 else files[0] if len(files) == 1 else None
    assert selected is not None
    assert re.fullmatch("[a-f0-9]{128}", selected["hashes"]["sha512"])
    url = urllib.parse.urlsplit(selected["url"])
    assert url.scheme == "https" and url.hostname == "cdn.modrinth.com"
    print("SAO_PREVIEW_LOCK_OK", project, metadata["version_number"], selected["filename"])
print("SAO_PREVIEW_LOCK_PASS", jars[0].name)
