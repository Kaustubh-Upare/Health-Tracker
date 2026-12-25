"""
Downloads just the BodyParts3D meshes the app needs, by reading single files out of the big zip.

Usage: python fetch.py <empty working folder>
Then:  python make_anatomy.py <that folder> ../../app/src/main/assets/anatomy.bin
"""
import os, shutil, struct, sys, time, urllib.request, zlib
from concurrent.futures import ThreadPoolExecutor, as_completed

BASE = 'https://dbarchive.biosciencedbc.jp/data/bodyparts3d/LATEST/'
ZIP = BASE + 'isa_BP3D_4.0_obj_99.zip'
CHUNK = 100_000
CONNECTIONS = 6  # the server stalls if asked for much more at once

here = os.path.dirname(os.path.abspath(__file__))
os.makedirs(sys.argv[1], exist_ok=True)
os.chdir(sys.argv[1])
os.makedirs('obj', exist_ok=True)
os.makedirs('chunks', exist_ok=True)
shutil.copy(os.path.join(here, 'pick.py'), 'pick.py')

def request(url, headers=None):
    all_headers = {'User-Agent': 'downloader', **(headers or {})}
    return urllib.request.urlopen(urllib.request.Request(url, headers=all_headers), timeout=90)

def get(first, last):
    """Bytes first..last of the zip. Kept on disk, so running again carries on where it stopped."""
    kept = 'chunks/%d-%d' % (first, last)
    if os.path.exists(kept):
        with open(kept, 'rb') as f: return f.read()
    data = b''
    for attempt in range(40):
        try:
            # Carry on from whatever has already arrived.
            with request(ZIP, {'Range': 'bytes=%d-%d' % (first + len(data), last)}) as answer:
                while True:
                    block = answer.read(8192)
                    if not block: break
                    data += block
        except Exception as error:
            print('retrying', error, flush=True)
        if len(data) >= last - first + 1:
            with open(kept + '.part', 'wb') as f: f.write(data)
            os.replace(kept + '.part', kept)
            return data
        time.sleep(min(2 * attempt + 1, 30))
    raise RuntimeError('could not download %d-%d' % (first, last))

for table in ('isa_element_parts.txt', 'partof_element_parts.txt'):
    if not os.path.exists(table):
        with open(table, 'wb') as f: f.write(request(BASE + table).read())

if not os.path.exists('index.tsv'):
    # A zip lists its contents at the end.
    total = int(request(ZIP, {'Range': 'bytes=0-0'}).headers['Content-Range'].split('/')[1])
    tail = get(total - 400_000, total - 1)
    end = tail.rfind(b'PK\x05\x06')
    offset = struct.unpack('<I', tail[end + 16:end + 20])[0]
    at = offset - (total - len(tail))
    with open('index.tsv', 'w') as out:
        while tail[at:at + 4] == b'PK\x01\x02':
            packed, size = struct.unpack('<II', tail[at + 20:at + 28])
            name_length, extra, comment = struct.unpack('<HHH', tail[at + 28:at + 34])
            start = struct.unpack('<I', tail[at + 42:at + 46])[0]
            name = tail[at + 46:at + 46 + name_length].decode()
            out.write('%s\t%d\t%d\t%d\n' % (name, start, packed, size))
            at += 46 + name_length + extra + comment

exec(open('pick.py').read())

# Small files first, so the count of finished ones grows early.
wanted = sorted({e for v in chosen.values() for e in v[1]}, key=lambda e: index[e][1])
pieces = []
for element in wanted:
    offset, packed, size, name = index[element]
    out = 'obj/%s.obj' % element
    if os.path.exists(out) and os.path.getsize(out) == size: continue
    end = offset + 30 + len(name) + packed + 200
    for i, first in enumerate(range(offset, end, CHUNK)):
        pieces.append((element, i, first, min(first + CHUNK, end) - 1))

waiting = {}
for piece in pieces: waiting[piece[0]] = waiting.get(piece[0], 0) + 1
print(len(waiting), 'files to get,', sum(b - a + 1 for _, _, a, b in pieces) // 1_000_000, 'MB', flush=True)

got, done, started = {}, 0, time.time()
with ThreadPoolExecutor(CONNECTIONS) as pool:
    jobs = {pool.submit(get, first, last): (element, i) for element, i, first, last in pieces}
    for job in as_completed(jobs):
        element, i = jobs[job]
        got.setdefault(element, {})[i] = job.result()
        waiting[element] -= 1
        if waiting[element]: continue
        parts = got.pop(element)
        raw = b''.join(parts[k] for k in sorted(parts))
        _, packed, size, _ = index[element]
        name_length, extra = struct.unpack('<HH', raw[26:30])
        data = zlib.decompress(raw[30 + name_length + extra:][:packed], -15)
        assert len(data) == size, element
        with open('obj/%s.obj' % element, 'wb') as f: f.write(data)
        done += 1
        if done % 20 == 0: print(done, 'files after', int(time.time() - started), 's', flush=True)
print('complete:', done, 'files in', int(time.time() - started), 's')
