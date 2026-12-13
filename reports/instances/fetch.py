"""Fetch public Maven Central dependencies and check each pinned digest before use."""
from pathlib import Path
from hashlib import sha256
from urllib.request import urlopen
root=Path(__file__).resolve().parent
groups={
    'HikariCP':'com/zaxxer',
    'agrona':'org/agrona',
    'caffeine':'com/github/ben-manes/caffeine',
    'fastutil':'it/unimi/dsi',
    'h2':'com/h2database',
    'javolution':'javolution',
    'jaxb-api':'javax/xml/bind',
    'jctools-core':'org/jctools',
    'slf4j-api':'org/slf4j',
    'trove4j':'net/sf/trove4j',
}
(root/'lib').mkdir(exist_ok=True)
for row in (root/'sha256.txt').read_text().splitlines():
    expected,filename=row.split()
    target=root/'lib'/filename
    artifact,version=filename[:-4].rsplit('-',1)
    url=f'https://repo.maven.apache.org/maven2/{groups[artifact]}/{artifact}/{version}/{filename}'
    if target.is_file():
        if sha256(target.read_bytes()).hexdigest()!=expected: raise SystemExit('Check existing file '+filename)
        continue
    with urlopen(url,timeout=90) as response:
        data=response.read()
    if sha256(data).hexdigest()!=expected: raise SystemExit('Digest mismatch '+filename)
    target.write_bytes(data)
    print(filename)
