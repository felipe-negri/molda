import math
from functools import lru_cache
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

FONTE = str(Path(__file__).parent / "fonte" / "FiraSansCompressed-ExtraBold.ttf")  # licença OFL
POSSIVEIS = ("012", "0123456789", "012345", "0123456789")
X = 4  # desenha maior e reduz
ESPESSURA = 0.29  # grossura do traço, em fração da largura do número
FONTES = ("redonda", "quadrada", "digital", "contorno")
# barras acesas na fonte digital: 0 alto, 1 meio, 2 baixo, 3 e 4 esquerda e direita de cima, 5 e 6 de baixo
SEGMENTOS = {"0": "023456", "1": "46", "2": "01245", "3": "01246", "4": "1346", "5": "01236", "6": "012356",
             "7": "046", "8": "0123456"}


def _curva(cx, cy, rx, ry, a0, a1):
    return [(cx + rx * math.cos(math.radians(a)), cy + ry * math.sin(math.radians(a)))
            for a in np.linspace(a0, a1, 32)]


def _bezier(a, b, c, d):
    return [tuple((1 - k) ** 3 * a[i] + 3 * k * (1 - k) ** 2 * b[i] + 3 * k * k * (1 - k) * c[i] + k ** 3 * d[i]
                  for i in (0, 1)) for k in np.linspace(0, 1, 48)]


def _traco(desenho, pontos, t):
    """Fita de largura t em volta do caminho, com pontas retas."""
    p = np.array([q for i, q in enumerate(pontos) if not i or math.dist(q, pontos[i - 1]) > 0.5])
    dire = np.diff(p, axis=0)
    dire /= np.hypot(*dire.T)[:, None]
    tang = np.vstack([dire[:1], dire[:-1] + dire[1:], dire[-1:]])
    tang /= np.hypot(*tang.T)[:, None]
    lado = np.stack([-tang[:, 1], tang[:, 0]], axis=1) * t / 2
    a, b = p + lado, p - lado
    for i in range(len(p) - 1):
        desenho.polygon([tuple(a[i]), tuple(a[i + 1]), tuple(b[i + 1]), tuple(b[i])], fill=255)


def _caminhos(c, w, h, t, quadrada):
    """Eixo do traço de cada número. As hastes acompanham a altura; curvas e grossura não mudam."""
    e, d, a, b = t / 2, w - t / 2, t / 2, h - t / 2  # esquerda, direita, alto, baixo
    r, folga, ponta = (d - e) / 2 * 0.98, 0.12 * w, 0.72 * w
    if quadrada:
        r = min(r, 0.6 * t)

    def anel(y0, y1):
        v = min(r, (y1 - y0) / 2)
        p = (_curva(e + r, y0 + v, r, v, 180, 270) + _curva(d - r, y0 + v, r, v, 270, 360)
             + _curva(d - r, y1 - v, r, v, 0, 90) + _curva(e + r, y1 - v, r, v, 90, 180))
        return p + p[:2]

    def arco_de_cima(fim, v):  # da ponta aberta, à esquerda, até a haste da direita
        v = min(r, v, fim - a)
        return [(e, fim)] + _curva(e + r, a + v, r, v, 180, 270) + _curva(d - r, a + v, r, v, 270, 360)

    def arco_de_baixo(fim, v):  # da haste da direita até a ponta aberta, à esquerda
        return [(x, h - y) for x, y in arco_de_cima(fim, v)][::-1]

    if c == "0":
        return [anel(a, b)]
    if c == "8":
        return [anel(a, 0.47 * h), anel(0.47 * h, b)]
    if c == "6":
        m = 0.42 * h
        cima = [(w - x, y) for x, y in arco_de_cima(min(ponta, m - t / 2 - folga), r)]
        return [cima + [(e, (m + b) / 2)], anel(m, b)]
    if c == "2":
        return [arco_de_cima(min(ponta, 0.4 * h), 0.36 * h - a)
                + _bezier((d, 0.36 * h), (d, 0.64 * h), (e, 0.62 * h), (e, b)), [(0, b), (w, b)]]
    if c == "3":
        m = 0.47 * h
        q = min(r, (m - a) / 2)
        return [arco_de_cima(min(ponta, m - folga), m - a - q) + _curva(d - r, m - q, r, q, 0, 90) + [(0.36 * w, m)],
                [(0.36 * w, m)] + _curva(d - r, m + q, r, q, 270, 360) + arco_de_baixo(min(ponta, h - m - folga), b - m - q)]
    if c == "5":
        m = 0.41 * h
        v = min(r, (b - m) / 2)
        return [[(w, a), (0, a)], [(e, 0), (e, m + t / 2)],
                [(0, m)] + _curva(d - r, m + v, r, v, 270, 360) + arco_de_baixo(min(ponta, h - m - t / 2 - folga), b - m - v)]
    if c == "7":
        return [[(0, a), (w, a)], _bezier((d, 0), (d, 0.5 * h), (0.4 * w, 0.42 * h), (0.4 * w, h))]
    haste, barra = w * 0.86 - t / 2, h - max(0.24 * h, 1.1 * t)  # 4
    return [[(haste, 0), (haste, h)], [(0, barra), (w, barra)], [(haste - t * 0.25, 0), (e, barra)]]


def _segmentos(c, w, h, t):
    """Barras de ponta chanfrada, como em relógio digital."""
    e, d, a, m, b, g = t / 2, w - t / 2, t / 2, h / 2, h - t / 2, 0.08 * t
    for i, (x0, y0, x1, y1) in enumerate(((e, a, d, a), (e, m, d, m), (e, b, d, b), (e, a, e, m), (d, a, d, m),
                                          (e, m, e, b), (d, m, d, b))):
        if str(i) not in SEGMENTOS[c]:
            continue
        if y0 == y1:
            yield [(x0 + g, y0), (x0 + g + e, y0 - e), (x1 - g - e, y0 - e), (x1 - g, y0),
                   (x1 - g - e, y0 + e), (x0 + g + e, y0 + e)]
        else:
            yield [(x0, y0 + g), (x0 + e, y0 + g + e), (x0 + e, y1 - g - e), (x0, y1 - g),
                   (x0 - e, y1 - g - e), (x0 - e, y0 + g + e)]


@lru_cache(maxsize=1024)
def glifo(c, w, h, espessura=ESPESSURA, fonte="redonda"):
    """O número em w x h com traço de grossura constante: esticar alonga as hastes, não deforma."""
    if c == "9":
        return glifo("6", w, h, espessura, fonte).rotate(180)
    t, sobra = espessura * w * X, 40  # a margem evita que o amaciado corte as curvas na beirada
    m = Image.new("L", (w * X + 2 * sobra, h * X + 2 * sobra))
    d = ImageDraw.Draw(m)
    if fonte == "digital":
        for p in _segmentos(c, w * X, h * X, 0.75 * t):
            d.polygon([(x + sobra, y + sobra) for x, y in p], fill=255)
    elif c == "1":
        u = w * X
        x0, x1 = 0.11 * u, 0.89 * u
        pontos = [(x1, 0), (x1, h * X), (x1 - t, h * X), (x1 - t, 1.14 * t), (x0 + 0.52 * t, 0.36 * u + 0.72 * t),
                  (x0, 0.36 * u), (x1 - t, 0)]
        d.polygon([(x + sobra, y + sobra) for x, y in pontos], fill=255)
    else:
        for p in _caminhos(c, w * X, h * X, t, fonte == "quadrada"):
            _traco(d, [(x + sobra, y + sobra) for x, y in p], t)
    canto = 0.1 if fonte in ("redonda", "contorno") else 0.04
    m = m.filter(ImageFilter.GaussianBlur(t * canto)).point(lambda v: max(0, min(255, (v - 128) * 12 + 128)))
    m = m.crop((sobra, sobra, sobra + w * X, sobra + h * X)).resize((w, h), Image.LANCZOS)
    return vazado(m, 9) if fonte == "contorno" else m


def estilo(cfg):
    """O que o usuário escolheu para os números: (espessura, fonte)."""
    return cfg.get("espessura") or ESPESSURA, cfg.get("fonte") or "redonda"


def area_pontos(cfg):
    """(x, y, diâmetro, altura) dos dois pontos; as artes antigas não guardam a altura."""
    cx, y, *alto = cfg["dois_pontos"]
    largo = max(6, min(20, round(estilo(cfg)[0] * cfg["digitos"][0][2] * 0.39) * 2))  # acompanha o traço
    return cx - largo // 2, y, largo, alto[0] if alto else min(cfg["digitos"][1][3], cfg["digitos"][2][3])


def pontos(cfg):
    _, _, largo, alto = area_pontos(cfg)
    m = Image.new("L", (largo * X, alto * X))
    for k in (0.32, 0.68):
        ImageDraw.Draw(m).ellipse((0, alto * k * X - largo * X / 2, largo * X - 1, alto * k * X + largo * X / 2), fill=255)
    return m.resize((largo, alto), Image.LANCZOS)


def halo(g):
    m = Image.new("L", (g.width + 16, g.height + 16))
    m.paste(g, (8, 8))
    return m.filter(ImageFilter.MaxFilter(7)).filter(ImageFilter.GaussianBlur(3)).point(lambda v: int(v * 0.85))


def vazado(g, linha=5):
    m = Image.new("L", (g.width + 8, g.height + 8))
    m.paste(g, (4, 4))
    borda = ImageChops.subtract(m, m.filter(ImageFilter.MinFilter(linha)))
    return borda.crop((4, 4, 4 + g.width, 4 + g.height))


def pior_visivel(frente, rect, pos):
    x, y, w, h = rect
    coberto = frente[y:y + h, x:x + w]
    pior = (1.0, POSSIVEIS[pos][0])
    if not coberto.any():
        return pior
    for c in POSSIVEIS[pos]:
        g = np.array(glifo(c, w, h)) > 127
        v = float((g & ~coberto).sum() / g.sum())
        if v < pior[0]:
            pior = (v, c)
    return pior


def distinguivel(frente, rect, pos):
    """Do que diferencia um número dos outros possíveis ali, quanto continua à mostra (pior par)."""
    x, y, w, h = rect
    coberto = frente[y:y + h, x:x + w]
    if not coberto.any():
        return 1.0
    gs = [np.array(glifo(c, w, h)) > 127 for c in POSSIVEIS[pos]]
    pior = 1.0
    for i, a in enumerate(gs):
        for b in gs[i + 1:]:
            muda = a ^ b
            pior = min(pior, float((muda & ~coberto).sum() / muda.sum()))
    return pior
