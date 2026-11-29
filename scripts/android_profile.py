"""Discover a provisional profile in the app's private, build-specific DM_GAMES_DIR."""
import functools
import hashlib
import os
import re
import struct
import tempfile
from pathlib import Path

import android_survey_revision
import game
import nacp
import pack_dump
import profile_guess as pg


class StaleSurvey(ValueError):
    """The dump matches this profile, but the installed survey tools must regenerate it."""


def module_headers(exe):
    ids = {}
    for p in sorted(exe.iterdir()):
        if not p.is_file(): continue
        named = re.fullmatch(r'rtld|main|sdk|subsdk[0-9]', p.name)
        with p.open('rb') as f: header = f.read(0x100)
        if header[:4] != b'NSO0':
            if named: raise ValueError(f'{p}: expected NSO0')
            continue
        if not named: raise ValueError(f'{p}: unsupported ExeFS module name')
        if len(header) != 0x100: raise ValueError(f'{p}: truncated NSO header')
        ids[p.name] = header[0x40:0x50].hex()
    if 'main' not in ids: raise ValueError(f'{exe}: missing main NSO')
    return ids


def renderer(facts, nro_imports):
    """Only game and registered NRO imports identify graphics. Unloaded GPU driver exports are unrelated."""
    main = facts['mods']['main']['imports']
    nvn = 'nvnBootstrapLoader' in main or 'nvnBootstrapLoader' in nro_imports
    vk = any(s in main or s in nro_imports for s in ('vkCreateInstance', 'vkCreateDevice', 'vkCreateGraphicsPipelines'))
    gl = 'eglCreateWindowSurface' in main and facts['gl_names']
    if nvn and vk: return 'ambiguous'
    if nvn: return 'nvn'
    if vk: return 'vulkan'
    if gl: return 'gl'
    return 'unknown'


def identity(app, version, ids, npdm_header):
    h = hashlib.sha256()
    for item in (f'{app:016X}', str(version), npdm_header.hex(), *[f'{m}={i}' for m, i in sorted(ids.items())]):
        h.update(item.encode() + b'\0')
    return h.hexdigest()


@functools.cache
def generator_revision():
    """Include the facts reader, the rules, and the host hook set installed with this APK."""
    h = hashlib.sha256()
    for p in (Path(__file__), Path(pg.__file__), Path(pg.nso_syms.__file__), Path(nacp.__file__)):
        h.update(p.name.encode() + b'\0' + p.read_bytes())
    h.update('\n'.join(sorted(pg.host_hooks())).encode())
    return android_survey_revision.equivalent(h.hexdigest())


def discover(root, app, version, exe, romfs, control_roots, nros, *, can_create):
    if app >> 48 not in (0x0100, 0x0400): raise ValueError(f'{app:016X}: automatic preparation requires a Switch or Switch 2 program ID')
    npdm = exe / 'main.npdm'
    if pack_dump.program_id(npdm) != app: raise ValueError(f'{npdm}: program ID differs from the selected title')
    with npdm.open('rb') as f: header = f.read(0x80)
    if not header[0xc] & 1: raise ValueError(f'{npdm}: 32-bit program, the Android host requires AArch64')
    sysres = struct.unpack_from('<I', header, 0x14)[0]
    if sysres & 0xfff: raise ValueError(f'{npdm}: system resource size {sysres:#x} is not page aligned')
    ids = module_headers(exe)
    control = next((d / 'control/control.nacp' for d in control_roots if (d / 'control/control.nacp').is_file()), None)
    name = (nacp.name(control) if control else '') or f'{app:016X}'
    display = (nacp.version(control) if control else '') or '?'
    key = identity(app, version, ids, header)
    path = root / f'{app:016X}'

    def verified(directory):
        g = game.Game(directory)
        if g.get('provisional', '') != '1' or g.get('survey_key', '') != key:
            raise ValueError(f'{path}: profile belongs to different dump metadata; prepare this version in its own build directory')
        mods = g.words('modules')
        if (g.title_id != app or int(g.get('program_id'), 16) != app or not mods or mods[0] != 'main' or
                sorted(set(mods), key=pg.load_order) != mods or 'rtld' in mods):
            raise ValueError(f'{path}: invalid provisional profile identity or module order')
        expected = {m: ids[m] for m in mods if m in ids}
        builds = g.builds()
        if (len(expected) != len(mods) or set(builds) != {f'v{version}'} or
                {m: i for m, i in builds[f'v{version}'].items() if m != 'display'} != expected or
                g.values('source_build') != [[f'{m}={i}'] for m, i in ids.items()]):
            raise ValueError(f'{path}: provisional build differs from the selected dump')
        reserve, alias, stack, pool = (g.int(k) for k in ('mem_reserve', 'mem_alias', 'mem_stack', 'app_pool'))
        if (g.int('sys_resource') != sysres or min(alias, stack, pool) <= 0 or reserve > 128 << 30 or
                (reserve | alias | stack) & 0x3fff or reserve <= (256 << 20) + alias + stack):
            raise ValueError(f'{path}: invalid provisional memory layout')
        return g

    version_key = generator_revision()
    if path.exists():
        existing = verified(path)
        if existing.get('survey_revision', '') == version_key: return existing
        if not can_create: raise StaleSurvey(f'{path}: survey tools changed; run the rewrite step again')
    elif not can_create: raise ValueError(f'{path}: missing provisional profile; run the rewrite step again')
    facts = pg.facts_of(exe, romfs, (sysres, app))
    nro_imports = set()
    for p in nros.values():
        nro_imports.update(s for s, defined, _ in pg.nso_syms.dynsyms(pg.nso(p)[0]) if not defined)
    keys = pg.guess(facts, nro_imports=nro_imports)
    # An AArch64 39-bit program (META address-space type 3) with VA memory can reserve
    # sparse regions anywhere in Horizon's 64 GiB alias. Android reserves PROT_NONE
    # and commits pages on guest requests; the desktop iOS starting layout is smaller.
    if ((header[0xc] >> 1) & 7) == 3 and facts['sysres']:
        alias = 64 << 30
        pool = int(keys['app_pool'][0], 0)
        stack = int(keys['mem_stack'][0], 0)
        keys['mem_alias'] = (hex(alias), '39-bit guest address space with NPDM virtual memory: 64 GiB alias region')
        keys['mem_reserve'] = (hex((256 << 20) + alias + stack + pool), 'module region, alias, stacks and room for the application heap')
    api = renderer(facts, nro_imports)
    root.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=root, prefix='.survey-') as temp:
        staged = Path(temp) / path.name
        staged.mkdir()
        pg.write_provisional(staged, app, dict(F=facts, survey='Android', name=name, version=f'v{version}', display=display), keys,
                             ['provisional\t1', f'survey_key\t{key}', f'survey_revision\t{version_key}', f'graphics\t{api}', f'graphics_imports\t{api}', *[f'source_build\t{m}={i}' for m, i in ids.items()]])
        verified(staged)
        # A concurrent prepare of this build can win the rename. Only a complete directory is ever visible.
        try: staged.rename(path)
        except OSError:
            if not path.is_dir(): raise
            existing = verified(path)
            if existing.get('survey_revision', '') != version_key:
                # An APK update re-surveys this build. Invalidate the split first. If interrupted,
                # the previous revision in game.tsv will cause another survey on the next rewrite.
                existing.table('split.tsv').unlink(missing_ok=True)
                existing.table('pso_pairs.tsv').unlink(missing_ok=True)
                for n in pg.EMPTY_TABLES: os.replace(staged / n, existing.table(n))
                os.replace(staged / 'game.tsv', existing.table('game.tsv'))
    return verified(path)


def refine_memory(g, out):
    used = pg.mem_used(out, g.words('modules')) or 64 * pg.MiB
    if used >= g.int('app_pool'): raise ValueError('rewritten modules exceed the guest application memory pool')
    if g.get('mem_used', '') == hex(used): return
    replace_value(g, 'mem_used', hex(used))


def replace_value(g, key, value):
    p = g.table('game.tsv')
    lines = [line for line in p.read_text(encoding='utf-8').splitlines() if not line.startswith(key + '\t')]
    with tempfile.NamedTemporaryFile(mode='w', dir=g.dir, encoding='utf-8', delete=False) as f:
        f.write('\n'.join(lines + [f'{key}\t{value}']) + '\n')
    os.replace(f.name, p)
