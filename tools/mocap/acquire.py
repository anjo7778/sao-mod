"""Pinned public downloads; local Git LFS, verified archives, resumable HTTP."""
from __future__ import annotations
import hashlib, json, os, shutil, subprocess, time, urllib.request, zipfile
from pathlib import Path, PurePosixPath

POINTER = b'version https://git-lfs.github.com/spec/v1'

def digest(path, algorithm='sha256'):
    h = hashlib.new(algorithm)
    with Path(path).open('rb') as f:
        for block in iter(lambda: f.read(1024 * 1024), b''):
            h.update(block)
    return h.hexdigest()

def verify(path, spec):
    path = Path(path)
    with path.open('rb') as f:
        if f.read(len(POINTER)).startswith(POINTER):
            raise ValueError(f'LFS pointer, not animation data: {path}')
    for algorithm in ('sha256', 'md5'):
        if spec.get(algorithm) and digest(path, algorithm) != spec[algorithm]:
            raise ValueError(f'{algorithm} mismatch: {path}')
    if path.suffix.lower() == '.zip':
        with zipfile.ZipFile(path) as z:
            bad = z.testzip()
            if bad:
                raise ValueError(f'Corrupt ZIP member: {bad}')

def download(url, path, spec=None):
    spec = spec or {}
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    if path.is_file():
        verify(path, spec)
        return
    partial = path.with_name(path.name + '.part')
    for attempt in range(4):
        try:
            offset = partial.stat().st_size if partial.exists() else 0
            headers = {'User-Agent': 'SAO-Mocap-Importer/1.0 (public animation acquisition)'}
            if offset:
                headers['Range'] = f'bytes={offset}-'
            with urllib.request.urlopen(urllib.request.Request(url, headers=headers), timeout=45) as response:
                resumed = offset and response.status == 206
                if resumed and not response.headers.get('Content-Range', '').startswith(f'bytes {offset}-'):
                    raise ValueError('Server returned an incorrect HTTP range')
                with partial.open('ab' if resumed else 'wb') as f:
                    shutil.copyfileobj(response, f, 1024 * 1024)
            verify(partial, {k:v for k,v in spec.items() if k in ('sha256','md5')})
            # Verify archive structure before finalizing, even though .part has no ZIP suffix.
            if path.suffix.lower() == '.zip':
                with zipfile.ZipFile(partial) as z:
                    if z.testzip():
                        raise ValueError('Corrupt downloaded ZIP')
            partial.replace(path)
            return
        except Exception:
            if attempt == 3:
                raise
            time.sleep(min(2 ** attempt, 8))

def extract(archive, destination):
    """Reject traversal, links, case aliases and archive bombs before writing."""
    destination = Path(destination).resolve()
    marker = destination / '.extracted-sha256'
    sha = digest(archive)
    if marker.is_file() and marker.read_text().strip() == sha:
        return
    with zipfile.ZipFile(archive) as z:
        infos = z.infolist()
        if sum(i.file_size for i in infos) > 14 * 1024 ** 3:
            raise ValueError('Extraction exceeds the 14 GiB per-archive limit')
        seen = set()
        for i in infos:
            p = PurePosixPath(i.filename.replace('\\','/'))
            if p.is_absolute() or '..' in p.parts or ':' in str(p) or ((i.external_attr >> 16) & 0o170000) == 0o120000:
                raise ValueError(f'Unsafe archive member: {i.filename}')
            if str(p).casefold() in seen:
                raise ValueError(f'Duplicate archive member: {i.filename}')
            seen.add(str(p).casefold())
        destination.mkdir(parents=True, exist_ok=True)
        for i in infos:
            target = destination.joinpath(*PurePosixPath(i.filename.replace('\\','/')).parts)
            if i.is_dir():
                target.mkdir(parents=True, exist_ok=True)
            else:
                target.parent.mkdir(parents=True, exist_ok=True)
                with z.open(i) as src, target.open('wb') as out:
                    shutil.copyfileobj(src, out)
    marker.write_text(sha + '\n')

def acquire(sources, root, git='git', selected=None):
    root = Path(root).resolve()
    results = []
    for source in sources:
        if selected and source['id'] not in selected:
            continue
        folder = root / source['folder']
        result = {'source':source['id'], 'status':'downloaded', 'archives':[]}
        try:
            if source['method'] == 'git':
                env = dict(os.environ, GIT_LFS_SKIP_SMUDGE='1')
                def run(*args):
                    return subprocess.run([git, *args], env=env, check=True, capture_output=True, text=True).stdout.strip()
                created = not (folder / '.git').exists()
                if created:
                    run('clone', '--no-checkout', '--depth','1',source['url']+'.git',str(folder))
                actual = run('-C', str(folder), 'rev-parse', 'HEAD')
                if actual != source['revision']:
                    # Never switch an existing checkout or discard work silently.
                    if not created:
                        raise ValueError(f'Repository is at {actual}, expected {source["revision"]}')
                    run('-C',str(folder),'fetch','--depth','1','origin',source['revision'])
                    run('-C',str(folder),'checkout',source['revision'])
                    actual=run('-C',str(folder),'rev-parse','HEAD')
                run('-C', str(folder), 'lfs','install','--local')
                run('-C', str(folder), 'checkout', source['revision'])
                run('-C', str(folder), 'lfs','pull')
                run('-C', str(folder), 'lfs','fsck')
                result['revision'] = actual
                archives = [folder / x for x in source.get('archives',[])]
            else:
                archives = []
                for spec in source['downloads']:
                    target = folder / spec['file']
                    download(spec['url'], target, spec)
                    result['archives'].append({'file':spec['file'],'sha256':digest(target),'bytes':target.stat().st_size})
                    archives.append(target)
            for archive in archives:
                verify(archive, {})
                extract(archive, root / 'extracted' / source['id'] / archive.stem)
            print(f'{source["id"]}: acquisition verified', flush=True)
        except Exception as exc:
            result.update(status='failed', error=str(exc))
            print(f'{source["id"]}: {exc}', flush=True)
        results.append(result)
    return results
