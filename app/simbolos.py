"""Gera a fonte de ícones: só os que o app e o mostrador usam, tirados da Material Symbols Rounded (Apache 2.0).
Uso: uv run --with fonttools python app/simbolos.py <MaterialSymbolsRounded.ttf>"""
import json
import sys
from pathlib import Path

from fontTools import subset
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer

NOMES = """footprint flag favorite water_drop sunny thermostat device_thermostat partly_cloudy_day calendar_month cloud
rainy event timer public bedtime battery_full notifications apps today
arrow_back close add check watch crop layers schedule speed palette chevron_right content_copy auto_awesome_motion
add_photo_alternate light_mode info arrow_forward replay block search delete undo refresh warning tune""".split()
RAIZ = Path(__file__).resolve().parent.parent
f = TTFont(sys.argv[1])
f = instancer.instantiateVariableFont(f, {"FILL": 1, "GRAD": 0, "opsz": 24, "wght": 500})
por_nome = {nome: cod for cod, nome in f.getBestCmap().items()}
faltam = [n for n in NOMES if n not in por_nome]
assert not faltam, faltam
o = subset.Options(layout_features=[], name_IDs=[1, 2, 13, 14], notdef_outline=True)
s = subset.Subsetter(o)
s.populate(unicodes=[por_nome[n] for n in NOMES])
s.subset(f)
pasta = RAIZ / "mostrador" / "fonte"
f.save(pasta / "simbolos.ttf")
(pasta / "simbolos.json").write_text(json.dumps({n: chr(por_nome[n]) for n in sorted(NOMES)}, indent=0))
