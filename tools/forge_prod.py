"""The demo in Forge 1.20.1 as players have it, with the jar they get: tools/forge_prod.py <jar> [--run=name] [-Dname=value ...] [other mods' jars ...]
The jar is one built with -Pchest3d_demo_jar=true: the players' has no demo.
(tools/demo.sh runs the port with the game's names given back: what breaks by names alone does not show there.)
The game is the Modrinth app's, read only; the run's own folder is ports/forge-1.20.1/run-prod, or run-prod/<name>: runs side by side."""
import json, os, pathlib, re, shutil, subprocess, sys

root = pathlib.Path(__file__).resolve().parent.parent
meta = pathlib.Path(os.environ['APPDATA'], 'ModrinthApp', 'meta')
version = sorted(p.name for p in (meta / 'versions').glob('1.20.1-47.*'))[-1]
port = root / 'ports/forge-1.20.1'
run = port / 'run-prod' / next((a[6:] for a in sys.argv if a.startswith('--run=')), '')
props = [a for a in sys.argv[1:] if a.startswith('-D')]
jars = [pathlib.Path(a) for a in sys.argv[1:] if not a.startswith('-')]

shutil.rmtree(run / 'mods', ignore_errors=True)
(run / 'mods').mkdir(parents=True)
(run / 'natives').mkdir(exist_ok=True)
for jar in jars: shutil.copy(jar, run / 'mods')
if not (run / 'options.txt').exists(): shutil.copy(port / 'run-demo/options.txt', run)  # quiet, goes on without the focus

game = json.loads((meta / 'versions' / version / f'{version}.json').read_text('utf-8'))

def allowed(rules):
    ok = not rules
    for r in rules or []:
        system = r.get('os') or {}
        if any(v for v in (r.get('features') or {}).values()): return False
        if system.get('name', 'windows') == 'windows' and system.get('arch', 'x86_64') == 'x86_64': ok = r['action'] == 'allow'
    return ok

paths = []
for lib in game['libraries']:
    if not allowed(lib.get('rules')) or lib.get('include_in_classpath') is False: continue
    group, name, ver, *more = lib['name'].split('@')[0].split(':')
    path = meta / 'libraries' / group.replace('.', '/') / name / ver / ('-'.join([name, ver, *more]) + '.jar')
    if path.exists() and str(path) not in paths: paths.append(str(path))
paths.append(str(meta / 'versions' / version / f'{version}.jar'))
fill = {'auth_player_name': 'Dev', 'version_name': version, 'game_directory': str(run), 'assets_root': str(meta / 'assets'), 'assets_index_name': game['assetIndex']['id'],
        'auth_uuid': '0' * 32, 'auth_access_token': '0', 'clientid': '', 'auth_xuid': '', 'user_type': 'legacy', 'version_type': 'release',
        'natives_directory': str(run / 'natives'), 'launcher_name': 'demo', 'launcher_version': '1', 'classpath': os.pathsep.join(paths),
        'library_directory': str(meta / 'libraries'), 'classpath_separator': os.pathsep}

def args(kind):
    for a in game['arguments'][kind]:
        if isinstance(a, dict):
            if not allowed(a.get('rules')): continue
            a = a['value']
        for v in [a] if isinstance(a, str) else a: yield re.sub(r'\$\{(\w+)\}', lambda m: fill.get(m.group(1), ''), v)

java = next(meta.glob('java_versions/zulu17*/bin/java.exe'))
(run / 'logs/latest.log').unlink(missing_ok=True)
(run / 'args.txt').write_text('\n'.join('"' + a.replace('\\', '\\\\') + '"' for a in ['-Xmx3G', '-Dchest3d.demo=true', '-Dchest3d.demo.exit=true', *props, *args('jvm'),
        game['mainClass'], *args('game'), '--width', '1280', '--height', '720']), 'utf-8')
with open(run / 'out.txt', 'w', encoding='utf-8') as out:
    client = subprocess.Popen([java, '@' + str(run / 'args.txt')], cwd=run, stdout=out, stderr=subprocess.STDOUT)
for _ in range(450):  # 15 minutes; at once if it stopped at the error screen
    try: client.wait(2); break
    except subprocess.TimeoutExpired:
        if 'Crash report saved' in (run / 'out.txt').read_text('utf-8', 'replace'): break
if client.poll() is None: client.kill(); print('stopped: it had crashed, or run for 15 minutes')
log = run / 'logs/latest.log'
text = log.read_text('utf-8', 'replace') if log.exists() else (run / 'out.txt').read_text('utf-8', 'replace')[-3000:]
found = [l for l in text.splitlines() if re.search(r'\[demo\] (FAIL|finished)', l)]
sys.stdout.reconfigure(encoding='utf-8')
print('\n'.join(l[:330] for l in found) or text[-3000:])
print('passed:', len(re.findall(r'\[demo\] PASS', text)))
