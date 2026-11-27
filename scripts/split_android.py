#!/usr/bin/env python3
"""Run a full on-device split and publish the discovered shader tables for this build."""
import collections
import json
import os
import re
import shutil
import sys
import tempfile
from pathlib import Path

REPO = Path(__file__).resolve().parents[1]
sys.path[:0] = [str(REPO / 'dm/games'), str(REPO / 'dm/gfx/tools'), str(REPO / 'dm/tools'), str(REPO / 'scripts')]
import android_profile
import dmsh_chain
import game

TABLES = ('shader_map.tsv', 'shader_facts.tsv', 'shader_pairs.tsv', 'pso_pairs.tsv')
STAGES = {'vs': 'vertex', 'hs': 'hull', 'ds': 'domain', 'gs': 'geometry', 'ps': 'pixel', 'cs': 'compute', 'ts': 'task', 'ms': 'mesh'}


def records(path):
    with path.open(encoding='utf-8') as f:
        for line in f:
            if line.strip() and not line.startswith('#'): yield line.rstrip('\n').split('\t')


def publish(g, pkg, sources):
    if len(sources) != len(TABLES): raise ValueError('a provisional split requires the map, facts and both shader pair tables')
    marker = g.table('split.tsv')
    marker.unlink(missing_ok=True)
    with tempfile.TemporaryDirectory(dir=g.dir, prefix='.tables-') as td:
        tmp = Path(td)
        for name, src in zip(TABLES, sources): shutil.copyfile(src, tmp / name)
        rows = records(tmp / TABLES[0])
        if next(rows, None) != ['package', 'index', 'stage', 'dm_ctl_sha16', 'source']:
            raise ValueError('invalid split shader map header')
        indices, keys = collections.Counter(), set()
        for row in rows:
            if len(row) != 5: raise ValueError('invalid shader map row')
            file, index, stage, key, source = row
            part = re.fullmatch(r'([a-z]+)_[a-zA-Z0-9_]+\.bin', file)
            if not part or STAGES.get(part[1]) != stage or index != str(indices[file]) or not source:
                raise ValueError(f'invalid shader map entry {row}')
            if key in keys or not re.fullmatch('[0-9a-f]{16}', key): raise ValueError(f'invalid or repeated shader key {key}')
            keys.add(key); indices[file] += 1
        if not keys: raise ValueError(f'no supported NVN shaders found for {g.id} (detected graphics {g.get("graphics")})')
        for file in indices:
            if (pkg / file).stat().st_size == 0: raise ValueError(f'empty split package {file}')
        for row in records(tmp / TABLES[1]):
            if len(row) != 2 or row[0] not in keys or not isinstance(json.loads(row[1]), dict): raise ValueError('invalid split shader facts')
        for name in TABLES[2:]:
            if any(len(row) != 2 or not keys.issuperset(row) for row in records(tmp / name)):
                raise ValueError(f'invalid pair of shader keys in {name}')
        for name in TABLES: os.replace(tmp / name, g.table(name))
        if g.get('graphics') == 'unknown': android_profile.replace_value(g, 'graphics', 'nvn')
        (tmp / marker.name).write_text(f'game\t{g.id}\ninputs\t{dmsh_chain.inputs(g)}\ncount\t{len(keys)}\n', encoding='utf-8')
        os.replace(tmp / marker.name, marker)
    print(f'shaders: published {len(keys):,} shader keys for {g.id}', flush=True)


def main():
    g = game.load()
    if g.get('provisional', '') != '1' or g.dir.parent not in [p.resolve() for p in game.extra_dirs()]:
        raise ValueError('shader discovery requires a private provisional game profile')
    g.table('split.tsv').unlink(missing_ok=True)
    from romfs import Path as DumpPath
    exe = DumpPath(sys.argv[2]).parent
    observed = android_profile.module_headers(exe)
    if (android_profile.pack_dump.program_id(exe / 'main.npdm') != g.title_id or
            g.values('source_build') != [[f'{m}={i}'] for m, i in observed.items()]):
        raise ValueError('the selected ExeFS changed after the profile survey; prepare this build again')
    if sys.platform == 'android' and os.environ.get('DM_OODLE_SOCKET'):
        mods = g.words('modules')
        os.environ['NX_OODLE_BUILD'] = '\t'.join(['v' + os.environ['NX_PACK_VERSION'], *[f'{m}={observed[m]}' for m in mods]])
    api = g.get('graphics')
    if api == 'ambiguous': raise ValueError(f'{g.id} imports multiple guest graphics APIs; the required renderer is ambiguous')
    if api in ('vulkan', 'gl'):
        raise ValueError(f'{g.id} uses guest {api}; this Android renderer translates guest NVN')
    # A provisional profile has no independently known list of shaders. Always scan the whole dump.
    os.environ['DM_SPLIT_TARGETED'] = '0'
    os.environ['DM_SPLIT_SELECTED'] = '0'
    work = os.environ.get('NX_PACK_WORK')
    if work and (Path(work) / 'android-nro.key').is_file():
        os.environ['DM_NRO_DIR'] = str(Path(work) / 'android-nro')
    import shader_split
    shader_split.main(require_complete=True)
    publish(g, Path(sys.argv[3]), [Path(p) for p in sys.argv[4:8]])


if __name__ == '__main__':
    try: main()
    except (OSError, ValueError) as e: sys.exit(f'[RED] {e}')
