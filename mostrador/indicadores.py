"""Os indicadores e os lugares do mostrador. pecas() descreve o desenho de um indicador num lugar; a prévia
(previa.py) e o relógio (wff.py) desenham essa mesma lista, para nunca divergirem."""
import json
import math
import re
from functools import lru_cache
from pathlib import Path
from typing import NamedTuple

PASTA = Path(__file__).parent / "fonte"
SIMBOLOS = json.loads((PASTA / "simbolos.json").read_text())

RAIO = 224  # linha do meio dos arcos
# id: (nome, forma, geometria) — canto: ângulo de início e fim; faixa: centro y; redondo: centro
LUGARES = {
    "se": ("Canto superior esquerdo", "canto", (278, 335)),
    "em": ("Faixa de cima", "faixa", (50,)),
    "sd": ("Canto superior direito", "canto", (25, 82)),
    "ce": ("Redondo, em cima à esquerda", "redondo", (100, 164)),
    "cd": ("Redondo, em cima à direita", "redondo", (380, 164)),
    "fe": ("Redondo, embaixo à esquerda", "redondo", (100, 316)),
    "fd": ("Redondo, embaixo à direita", "redondo", (380, 316)),
    "ie": ("Canto inferior esquerdo", "canto", (207, 264)),
    "ba": ("Faixa de baixo", "faixa", (429,)),
    "id": ("Canto inferior direito", "canto", (96, 153)),
}
REDONDOS = [p for p, (_, forma, _) in LUGARES.items() if forma == "redondo"]
RAIO_REDONDO = 42
MAXIMO_APPS = 8  # limite de encaixes do formato
# claro (mais escuras, para aparecer na tarja clara) e escuro
UV = (("#5E9A14", "#8C9200", "#C28600", "#D65A10", "#DC3220", "#D01C68", "#B02AB2", "#7434C4"),
      ("#96DC3C", "#D2DC28", "#FFBE1E", "#FF8228", "#FF503C", "#FA3C8C", "#DC46DC", "#9650E6"))
RISCOS = 10


class Valor(NamedTuple):
    """Um texto: casos = [(condição ou None, formato, expressões)]; sem caso verdadeiro, mostra "--".
    exemplo é o que a prévia mostra ({dia}, {semana}... vêm da data de agora)."""
    casos: list
    exemplo: str


class Ind(NamedTuple):
    id: str
    nome: str
    grupo: str
    icone: object  # nome do símbolo, ou [(condição, símbolo)] com o último de reserva
    sobre: str
    valor: Valor
    letras: int  # tamanho do maior texto
    cores: tuple = ("#373741", "#CDCDD7")  # sobre fundo claro e sobre fundo escuro, no estilo colorido
    fracao: str = None  # expressão de 0 a 1
    exemplo: float = None
    par: tuple = None  # (cima, baixo): as duas linhas do redondo, no lugar do ícone
    trio: list = None  # [(cima, baixo)] * 3: as três colunas da faixa
    tipo: str = None  # nos de app: o tipo de dado


CLIMA = "[WEATHER.IS_AVAILABLE]"


def _v(formato, expr, exemplo, cond=None):
    return Valor([(cond, formato, [expr] if isinstance(expr, str) else expr)], exemplo)


def _hora(k):
    hora = f"([HOUR_0_23] + {k}) % 24"
    return Valor([(None, "%s%s", [f"[IS_24_HOUR_MODE] ? {hora} : (([HOUR_0_23] + {k} + 11) % 12 + 1)",
                                  f'[IS_24_HOUR_MODE] ? "h" : (({hora}) < 12 ? "AM" : "PM")'])], f"{{h{k}}}")


def _temp_hora(k):
    return _v("%s°", f"[WEATHER.HOURS.{k}.TEMPERATURE]", "27°", f"[WEATHER.HOURS.{k}.IS_AVAILABLE]")


def _temp_dia(k):
    return _v("%s°", f"[WEATHER.DAYS.{k}.TEMPERATURE_HIGH]", "30°", f"[WEATHER.DAYS.{k}.IS_AVAILABLE]")


def _dia(k):
    """O dia da semana daqui a k dias; 1 = domingo."""
    nomes = ("dom", "seg", "ter", "qua", "qui", "sex", "sáb")
    dia = f"([DAY_OF_WEEK] + {k - 1}) % 7"
    return Valor([(f"{dia} == {n}", nome, []) for n, nome in enumerate(nomes)], f"{{d{k}}}")


def _tres(faz, sep, cond):
    partes = [faz(k) for k in (1, 2, 3)]
    return Valor([(cond, sep.join(p.casos[0][1] for p in partes), [p.casos[0][2][0] for p in partes])],
                 sep.join(p.exemplo for p in partes))


def _cidade(ident, nome, fuso):
    # shortcut: só cidades sem horário de verão, porque a diferença vai fixa no pacote; as outras, pelo relógio mundial
    hora = f"floor([UTC_TIMESTAMP] / 3600000 + {fuso}) % 24"
    exprs = [f"[IS_24_HOUR_MODE] ? {hora} : (({hora} + 11) % 12 + 1)", "[MINUTE_Z]"]
    return Ind(ident, f"Hora em {nome}", "Data e hora", "public", "Outra cidade",
               _v(f"{nome[:3]} %s:%s", exprs, f"{nome[:3]} 22:08"), 9,
               par=(Valor([(None, nome, [])], nome), _v("%s:%s", exprs, "22:08")))


_CEU = [("[WEATHER.CONDITION] == 1 || [WEATHER.CONDITION] == 8", "sunny"),
        (" || ".join(f"[WEATHER.CONDITION] == {v}" for v in (4, 6, 9, 10, 12)), "rainy"), (CLIMA, "cloud"), (None, "event")]
_LUA = ("Nova", "Cresc.", "1/2 cr.", "Quase", "Cheia", "Quase", "1/2 mg.", "Ming.")
_AZUL, _VERDE, _LARANJA, _ROSA = ("#005FCD", "#50B4FF"), ("#007D50", "#3CE696"), ("#B45000", "#FFB43C"), ("#C81E50", "#FF6482")

CATALOGO = {i.id: i for i in (
    Ind("passos", "Passos", "Saúde", "footprint", "Quantos passos hoje, com a barra da meta",
        _v("%s", "[STEP_COUNT]", "4520"), 5, _VERDE, "[STEP_PERCENT] / 100", 0.45),
    Ind("meta", "Meta de passos", "Saúde", "flag", "Quanto da meta do dia já foi",
        _v("%s%%", "[STEP_PERCENT]", "45%"), 4, _VERDE, "[STEP_PERCENT] / 100", 0.45),
    Ind("coracao", "Batimentos", "Saúde", "favorite", "Última medição, por minuto",
        _v("%s", "[HEART_RATE]", "72", "[HEART_RATE] > 0"), 3, _ROSA, "([HEART_RATE] - 40) / 140", 0.23),
    Ind("chuva", "Chance de chuva", "Clima", "water_drop", "Agora",
        _v("%s%%", "[WEATHER.CHANCE_OF_PRECIPITATION]", "20%", CLIMA), 4, _AZUL,
        "[WEATHER.CHANCE_OF_PRECIPITATION] / 100", 0.2),
    Ind("uv", "Índice UV", "Clima", "sunny", "De 0 a 11", _v("%s", "[WEATHER.UV_INDEX]", "3", CLIMA), 2, _LARANJA,
        "[WEATHER.UV_INDEX] / 11", 3 / 11),
    Ind("temp", "Temperatura", "Clima", "thermostat", "Agora", _v("%s°", "[WEATHER.TEMPERATURE]", "27°", CLIMA), 3,
        _LARANJA),
    Ind("maxmin", "Máxima e mínima", "Clima", "device_thermostat", "De hoje",
        _v("%s° %s°", ["[WEATHER.DAY_TEMPERATURE_HIGH]", "[WEATHER.DAY_TEMPERATURE_LOW]"], "31° 22°", CLIMA), 7, _LARANJA,
        par=(_v("%s°", "[WEATHER.DAY_TEMPERATURE_HIGH]", "31°", CLIMA), _v("%s°", "[WEATHER.DAY_TEMPERATURE_LOW]", "22°", CLIMA))),
    Ind("previsao", "Previsão das próximas horas", "Clima", "partly_cloudy_day", "Próximas 3 horas",
        _tres(_temp_hora, " ", "[WEATHER.HOURS.3.IS_AVAILABLE]"), 11, _AZUL, par=(_hora(1), _temp_hora(1)),
        trio=[(_temp_hora(k), _hora(k)) for k in (1, 2, 3)]),
    Ind("dias", "Previsão dos próximos dias", "Clima", "calendar_month", "Máximas dos próximos 3 dias",
        _tres(_temp_dia, " ", "[WEATHER.DAYS.3.IS_AVAILABLE]"), 11, _AZUL, par=(_dia(1), _temp_dia(1)),
        trio=[(_temp_dia(k), _dia(k)) for k in (1, 2, 3)]),
    Ind("dataclima", "Data com o tempo", "Data e hora", _CEU, "Dia, dia da semana e o céu de agora",
        _v("%s %s", ["[DAY]", "[DAY_OF_WEEK_S]"], "{dia} {semana}"), 7, _AZUL),
    Ind("data", "Data", "Data e hora", "event", "Dia e mês", _v("%s %s", ["[DAY]", "[MONTH_S]"], "{dia} {mes}"), 7, _AZUL,
        par=(_v("%s", "[MONTH_S]", "{mes}"), _v("%s", "[DAY]", "{dia}"))),
    Ind("segundos", "Segundos", "Data e hora", "timer", "Dão a volta a cada minuto", _v("%s", "[SECOND]", "32"), 2, _AZUL,
        "[SECOND] / 60", 32 / 60),
    Ind("lua", "Fase da lua", "Data e hora", "bedtime", "Como a lua está hoje",
        Valor([(f"[MOON_PHASE_TYPE] == {n}", nome, []) for n, nome in enumerate(_LUA)], "Cheia"), 7),
    _cidade("toquio", "Tóquio", 9),
    _cidade("pequim", "Pequim", 8),
    _cidade("dubai", "Dubai", 4),
    Ind("bateria", "Bateria do relógio", "Relógio", "battery_full", "Carga que resta",
        _v("%s%%", "[BATTERY_PERCENT]", "70%"), 4, _AZUL, "[BATTERY_PERCENT] / 100", 0.7),
    Ind("avisos", "Notificações", "Relógio", "notifications", "Quantas ainda não foram lidas",
        _v("%s", "[UNREAD_NOTIFICATION_COUNT]", "3"), 2, _LARANJA),
)}
PADRAO = {"se": "chuva", "sd": "uv", "ie": "bateria", "id": "passos", "em": "previsao", "ba": "dataclima"}

# do mais completo ao mais simples: o encaixe pede o primeiro que o app oferece
TIPOS = {
    "RANGED_VALUE": "([COMPLICATION.RANGED_VALUE_VALUE] - [COMPLICATION.RANGED_VALUE_MIN]) / "
                    "([COMPLICATION.RANGED_VALUE_MAX] - [COMPLICATION.RANGED_VALUE_MIN])",
    "GOAL_PROGRESS": "[COMPLICATION.GOAL_PROGRESS_VALUE] / [COMPLICATION.GOAL_PROGRESS_TARGET_VALUE]",
    "SHORT_TEXT": None,
    "MONOCHROMATIC_IMAGE": None,
    "SMALL_IMAGE": None,
    "LONG_TEXT": None,  # comprido demais para estes lugares: só para quem não oferece outra coisa
}


def tipos_do_app(ind):
    return [t for t in TIPOS if t in ind["tipos"]]


def de_app(ind, tipo):
    """O mesmo desenho dos nativos, com os dados que o app manda para o encaixe."""
    so_imagem = tipo.endswith("IMAGE")
    texto = ind.get("exemplo") or "--"
    # número cresce pouco além do exemplo e pode ir maior; o resto conta com os 7 que o relógio permite
    letras = 9 if tipo == "LONG_TEXT" else min(7, max(4, len(texto) + 1)) if texto[0].isdigit() and not any(map(str.isalpha, texto)) else 7
    return Ind(ind["app"], ind["nome"], "", f"[COMPLICATION.{'SMALL_IMAGE' if tipo == 'SMALL_IMAGE' else 'MONOCHROMATIC_IMAGE'}]",
               "", None if so_imagem else _v("%s", "[COMPLICATION.TEXT]", texto), letras, _AZUL, TIPOS[tipo],
               (int(texto[:-1]) / 100 if re.fullmatch(r"\d{1,3}%", texto) else 0.5) if TIPOS[tipo] else None, tipo=tipo)


def lugares_padrao(data_embaixo=True):
    p = dict(PADRAO)
    if not data_embaixo:
        p["em"], p["ba"] = p["ba"], p["em"]
    return p


def redondos(lugares):
    return [LUGARES[p][2] for p in REDONDOS if lugares.get(p)]


def _polar(ang, r=RAIO, cx=240, cy=240):
    a = math.radians(ang - 90)
    return cx + r * math.cos(a), cy + r * math.sin(a)


def _tam(letras, largo, maior):
    """Corpo do texto para caber na largura (a fonte do relógio tem cerca de 0,58 do corpo por letra)."""
    return min(maior, int(largo / (0.58 * letras)))


def pecas(ind, lugar, t):
    """A lista de desenho. t: a paleta (ver wff.paleta)."""
    _, forma, geo = LUGARES[lugar]
    cor = t["cor"] or ind.cores[t["escuro"]]
    return {"canto": _canto, "faixa": _faixa, "redondo": _redondo}[forma](ind, geo, t, cor)


def _icone(ind, cx, cy, tam, cor):
    return {"p": "icone", "icone": ind.icone, "cx": cx, "cy": cy, "tam": tam, "cor": None if ind.tipo == "SMALL_IMAGE" else cor}


def _arco(a0, a1, cor, esp, alfa=255, fracao=None, exemplo=None, r=RAIO, cx=240, cy=240):
    return {"p": "arco", "a0": a0, "a1": a1, "cor": cor, "esp": esp, "alfa": alfa, "fracao": fracao, "exemplo": exemplo,
            "r": r, "cx": cx, "cy": cy}


def _canto(ind, geo, t, cor):
    a0, a1 = geo
    saida = [_arco(a0, a1, t["tarja"], 28)]
    if not ind.valor:
        return saida + [_icone(ind, *_polar((a0 + a1) / 2), 20, cor)]  # o ícone não gira: a quina tem de caber na tarja
    saida.append(_icone(ind, *_polar(a0 + 4), 24, cor))
    if not ind.fracao:
        saida.append({"p": "curvo", "ang": (a0 + 11 + a1) / 2, "meia": 24, "tam": _tam(ind.letras, 170, 21),
                      "cor": t["texto"], "valor": ind.valor})
        return saida
    largo = 1.5 + 3.2 * ind.letras  # em graus
    b0, b1 = a0 + 12.5, a1 - largo - 1
    if ind.id == "uv" and not t["cor"]:  # o arco-íris é a própria escala
        cores, limiar = UV[t["escuro"]], False
    else:
        cores, limiar = (cor,), True
    if ind.id in ("uv", "bateria"):
        for n in range(RISCOS):
            saida.append({"p": "risco", "ang": round(b0 + n * (b1 - b0) / (RISCOS - 1), 1), "cor": cores[n * len(cores) // RISCOS],
                          "n": n if limiar else None, "apagado": t["apagado"], "fracao": ind.fracao, "exemplo": ind.exemplo})
    else:
        saida += [_arco(b0, b1, cor, 16, t["apagado"] + 20), _arco(b0, b1, cor, 16, 255, ind.fracao, ind.exemplo)]
    saida.append({"p": "curvo", "ang": a1 + 1.5 - largo / 2, "meia": largo / 2 + 4, "tam": 21, "cor": cor, "valor": ind.valor})
    return saida


def _faixa(ind, geo, t, cor):
    cy, = geo
    if ind.trio:
        saida = [{"p": "caixa", "x": 164, "y": cy - 24, "w": 152, "h": 48, "raio": 20, "cor": t["tarja"]}]
        for cx, (cima, baixo) in zip((192, 240, 288), ind.trio):
            saida += [{"p": "texto", "cx": cx, "cy": cy - 8, "w": 48, "tam": 21, "cor": t["texto"], "valor": cima},
                      {"p": "texto", "cx": cx, "cy": cy + 13, "w": 48, "tam": 14, "cor": t["suave"], "valor": baixo}]
        return saida
    if not ind.valor:
        return [{"p": "caixa", "x": 206, "y": cy - 21, "w": 68, "h": 42, "raio": 21, "cor": t["tarja"]},
                _icone(ind, 240, cy, 30, cor)]
    tam = _tam(ind.letras, 98, 24)
    texto = max(34, round(0.6 * tam * ind.letras))
    w = min(152, 48 + texto + 12)
    x = 240 - w / 2
    return [{"p": "caixa", "x": x, "y": cy - 21, "w": w, "h": 42, "raio": 21, "cor": t["tarja"]},
            _icone(ind, x + 25, cy, 27, cor),
            {"p": "texto", "cx": x + 42 + (w - 50) / 2, "cy": cy, "w": w - 48, "tam": tam, "cor": t["texto"], "valor": ind.valor}]


def _redondo(ind, geo, t, cor):
    cx, cy = geo
    saida = [{"p": "disco", "cx": cx, "cy": cy, "r": RAIO_REDONDO, "cor": t["tarja"]}]
    if not ind.valor:
        return saida + [_icone(ind, cx, cy, 40, cor)]
    if ind.par:
        cima, baixo = ind.par
        return saida + [{"p": "texto", "cx": cx, "cy": cy - 15, "w": 66, "tam": 19, "cor": cor, "valor": cima},
                        {"p": "texto", "cx": cx, "cy": cy + 11, "w": 74, "tam": _tam(len(baixo.exemplo), 74, 26), "cor": t["texto"], "valor": baixo}]
    if ind.fracao:
        saida += [_arco(0, 360, cor, 6, t["apagado"] - 20, r=36, cx=cx, cy=cy),
                  _arco(0, 360, cor, 6, 255, ind.fracao, ind.exemplo, 36, cx, cy)]
    largo = 48 if ind.fracao else 70  # por dentro do anel, na altura do texto
    return saida + [_icone(ind, cx, cy - 13, 25, cor),
                    {"p": "texto", "cx": cx, "cy": cy + 13, "w": largo, "tam": _tam(ind.letras, largo, 23), "cor": t["texto"],
                     "valor": ind.valor}]


@lru_cache(maxsize=1)
def icones():
    """Os símbolos que os indicadores nativos usam (o app traz o próprio)."""
    nomes = {"apps"}
    for i in CATALOGO.values():
        nomes |= {i.icone} if isinstance(i.icone, str) else {n for _, n in i.icone}
    return sorted(nomes)
