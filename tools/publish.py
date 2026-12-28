"""Uploads the built jars of this version to CurseForge, after showing what goes there and a "yes".

python tools/publish.py          what is not there yet of the version in gradle.properties
python tools/publish.py --check  only shows it

The text is the version's part of CHANGELOG.md. The token and the project's number are asked for once and kept in
~/.hollowchests-curseforge.json, out of the repository. What has been uploaded is noted in tools/published.json.
"""
import getpass, json, os, re, sys, urllib.error, urllib.request, uuid, zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SETTINGS = Path.home() / ".hollowchests-curseforge.json"
DONE = ROOT / "tools" / "published.json"
SITE = os.environ.get("CURSEFORGE_SITE", "https://minecraft.curseforge.com")  # another one for the test of this script

# folder, game version, loader, Java, release type
BUILDS = [
    ("", "1.21.1", "NeoForge", 21, "release"),
    ("fabric-1.21.1", "1.21.1", "Fabric", 21, "release"),
    ("forge-1.20.1", "1.20.1", "Forge", 17, "release"),
    ("fabric-1.20.1", "1.20.1", "Fabric", 17, "release"),
    ("neoforge-26.4", "26.4", "NeoForge", 25, "release"),
    ("fabric-26.4", "26.4", "Fabric", 25, "release"),
]


def version():
    return re.search(r"^mod_version=(.+)$", (ROOT / "gradle.properties").read_text(encoding="utf-8"), re.M).group(1).strip()


def changelog(text, v):
    part = re.search(r"^## " + re.escape(v) + r"\s*\n(.*?)(?=^## |\Z)", text, re.M | re.S)
    if not part or not part.group(1).strip():
        sys.exit(f"В CHANGELOG.md нет раздела «## {v}».")
    return part.group(1).strip()


def jar_of(port, v):
    return ROOT / (f"ports/{port}/build/libs/hollowchests-{port}-{v}.jar" if port else f"build/libs/hollowchests-{v}.jar")


def inner_version(jar):
    """The version the mod gives in the jar: what is in it, whatever the file's name says."""
    with zipfile.ZipFile(jar) as z:
        for name in ("fabric.mod.json", "META-INF/neoforge.mods.toml", "META-INF/mods.toml"):
            if name in z.namelist():
                found = re.search(r'"?version"?\s*[=:]\s*"([^"]+)"', z.read(name).decode("utf-8"))
                if found:
                    return found.group(1)


def get(path, token):
    request = urllib.request.Request(f"{SITE}/api/game/{path}", headers={"X-Api-Token": token, "User-Agent": "upload-script"})
    with urllib.request.urlopen(request, timeout=60) as answer:
        return json.load(answer)


def versions(token):
    """CurseForge's own names of game versions, loaders, Java and sides, by their numbers (it takes the numbers): those
    of Minecraft's kinds only. One name is there more than once (26.4 of other games or plugins too): the wrong one is refused."""
    kinds = {t["id"] for t in get("version-types", token)
             if t["slug"].startswith("minecraft") or t["slug"] in ("modloader", "java", "environment")}
    return [v for v in get("versions", token) if v["gameVersionTypeID"] in kinds]


def version_ids(build, known):
    """The numbers of a build's game version, loader, Java and sides. A game version or loader CurseForge does not know
    stops it all (nothing goes up wrong); Java or a side it does not know is only left out."""
    _, game, loader, java, _ = build
    ids = []
    for name, needed in ((game, True), (loader, True), (f"Java {java}", False), ("Client", False), ("Server", False)):
        found = [k["id"] for k in known if k["name"].lower() == name.lower()]
        if found:
            ids.append(found[0])
        elif needed:
            near = sorted({k["name"] for k in known if k["name"].lower().startswith(name.lower().split(".")[0])})[:15]
            sys.exit(f"  CurseForge не знает версию «{name}». Похожие у него: {', '.join(near) or 'нет'}.\n"
                     f"  Если версии там ещё нет, её добавляют сами CurseForge; до тех пор этот файл не загрузить.")
        else:
            print(f"  (CurseForge не знает «{name}», без неё)")
    return ids


def metadata(build, v, text, ids):
    _, game, loader, java, kind = build
    m = {"changelog": text, "changelogType": "markdown", "displayName": f"Hollow Chests {v} ({loader} {game})", "releaseType": kind,
         "gameVersions": ids}
    if loader == "Fabric":
        m["relations"] = {"projects": [{"slug": "fabric-api", "type": "requiredDependency"}]}
    return m


def upload(jar, m, token, project):
    edge = uuid.uuid4().hex
    body = (f'--{edge}\r\nContent-Disposition: form-data; name="metadata"\r\nContent-Type: application/json\r\n\r\n{json.dumps(m)}\r\n'
            f'--{edge}\r\nContent-Disposition: form-data; name="file"; filename="{jar.name}"\r\nContent-Type: application/java-archive\r\n\r\n').encode()
    request = urllib.request.Request(f"{SITE}/api/projects/{project}/upload-file", body + jar.read_bytes() + f"\r\n--{edge}--\r\n".encode(),
                                     {"X-Api-Token": token, "Content-Type": f"multipart/form-data; boundary={edge}", "User-Agent": "upload-script"})
    with urllib.request.urlopen(request, timeout=300) as answer:
        return json.load(answer)["id"]


def token_shape(token):
    """A CurseForge token is letters, digits and dashes (36 of them, as 8-4-4-4-12). Ctrl+V into a hidden prompt on
    Windows gives a control character instead of what was copied: CurseForge answers that with a bare 400."""
    return re.fullmatch(r"[0-9A-Za-z-]{20,}", token) is not None


def settings():
    if SETTINGS.exists():
        s = json.loads(SETTINGS.read_text(encoding="utf-8"))
        if s.get("project", "").isdigit() and token_shape(s.get("token", "")):
            return s
        print(f"  Сохранённый токен не похож на токен CurseForge (его вставили не тем способом?). Введи заново.")
        SETTINGS.unlink()
    print("Первый запуск. Токен: https://authors.curseforge.com/#/settings/api-tokens, номер проекта (Project ID): справа на странице мода.")
    print("В PowerShell вставляй правой кнопкой мыши: Ctrl+V в скрытое поле вставляет не токен.")
    s = {"project": input("Project ID: ").strip(), "token": getpass.getpass("Токен (при вводе не виден): ").strip()}
    if not s["project"].isdigit():
        sys.exit("Нужен номер проекта цифрами.")
    if not token_shape(s["token"]):
        sys.exit(f"Это не похоже на токен ({len(s['token'])} знаков, а в токене около 36 из букв, цифр и дефисов). Запусти снова и вставь правой кнопкой.")
    with os.fdopen(os.open(SETTINGS, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600), "w", encoding="utf-8") as f:  # its owner's alone
        json.dump(s, f)
    return s


def main():
    v = version()
    text = changelog((ROOT / "CHANGELOG.md").read_text(encoding="utf-8"), v)
    done = json.loads(DONE.read_text(encoding="utf-8")) if DONE.exists() else {}
    todo = []
    print(f"\nHollow Chests {v}\n")
    for build in BUILDS:
        jar = jar_of(build[0], v)
        if jar.name in done:
            print(f"  уже на CurseForge  {jar.name}")
        elif not jar.exists():
            sys.exit(f"  Не собран {jar}. Сначала gradlew build и gradlew -p ports build.")
        elif inner_version(jar) != v:
            sys.exit(f"  В {jar.name} лежит версия {inner_version(jar)}, а не {v}: собери заново.")
        elif "chest3d/Demo.class" in zipfile.ZipFile(jar).namelist():
            sys.exit(f"  {jar.name} собран для тестов (chest3d_demo_jar): собери заново без этого.")
        else:
            print(f"  {len(todo) + 1}. загрузить  {jar.name}  ({build[2]} {build[1]}, Java {build[3]}, {build[4]}{', нужен Fabric API' if build[2] == 'Fabric' else ''})")
            todo.append((build, jar))
    print(f"\n{text}\n")
    if not todo or "--check" in sys.argv:
        return
    s = settings()
    answer = input("Опубликовать? «да» — все, номера через пробел — только эти: ").strip().lower()
    if re.fullmatch(r"[\d ]+", answer):
        todo = [x for i, x in enumerate(todo, 1) if str(i) in answer.split()]
    elif answer not in ("да", "yes", "y"):
        todo = []
    if not todo:
        sys.exit("Ничего не загружено.")
    try:
        known = versions(s["token"])
    except urllib.error.HTTPError as e:
        sys.exit(f"  Список версий CurseForge: ответ {e.code} {e.reason}. {e.read().decode('utf-8', 'replace')[:500]}\n"
                 f"  Если дело в токене, удали {SETTINGS} и запусти снова.")
    ids = {jar.name: version_ids(build, known) for build, jar in todo}  # all checked first: nothing goes up if one is wrong
    for build, jar in todo:
        try:
            done[jar.name] = upload(jar, metadata(build, v, text, ids[jar.name]), s["token"], s["project"])
        except urllib.error.HTTPError as e:
            said = e.read().decode('utf-8', 'replace')[:1000] or "(без текста)"
            sys.exit(f"  {jar.name}: CurseForge ответил {e.code} {e.reason}: {said}\n"
                     f"  Отправлено: {json.dumps(metadata(build, v, '…', ids[jar.name]), ensure_ascii=False)}\n"
                     f"Остальные не загружены. Если дело в токене или номере проекта, удали {SETTINGS} и запусти снова.")
        DONE.write_text(json.dumps(done, indent=2) + "\n", encoding="utf-8")  # after each: a second run goes on from here
        print(f"  загружен  {jar.name}  (файл {done[jar.name]})")


if __name__ == "__main__":
    main()
