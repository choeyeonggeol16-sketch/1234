"""Name conversion for the isolated Java tests and javap output."""
from pathlib import Path
import re

here = Path(__file__).resolve().parent
rows = [line.split('\t') for line in (here/'names.tsv').read_text().splitlines()[1:]]
types = {a:b for _,a,b in rows}
methods = dict(line.split('\t') for line in (here/'methods.tsv').read_text().splitlines()[1:])
words = {**types, **methods}
pattern = re.compile(r'\b(?:'+'|'.join(map(re.escape,words))+r')\b')

def rename(text):
    return pattern.sub(lambda m:words[m[0]],text)
