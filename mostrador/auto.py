"""Escolhe tema, cor da hora e posição dos blocos a partir da arte."""
import colorsys

import numpy as np

from .wff import TEMAS

N = 480
_Y, _X = np.mgrid[0:N, 0:N]
_R = np.hypot(_X - 240, _Y - 240)


def _lum(rgb):
    """Luminância relativa (WCAG)."""
    c = [v / 255 / 12.92 if v <= 10 else ((v / 255 + 0.055) / 1.055) ** 2.4 for v in rgb]
    return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]


def _hex(rgb):
    return "#%02x%02x%02x" % tuple(int(round(v)) for v in rgb)


def _contraste(a, b):
    claro, escuro = sorted((_lum(a), _lum(b)), reverse=True)
    return (claro + 0.05) / (escuro + 0.05)


def tema(arte):
    """Tarja clara só em arte de fundo branco: bastante branco no anel onde os indicadores ficam."""
    anel = np.asarray(arte.convert("L"))[(_R > 190) & (_R <= 240)]
    return "claro" if (anel > 200).mean() >= 0.4 else "escuro"


def _principal(arte, forte=90):
    """A cor mais presente na arte entre as de saturação acima de forte (0-255), ou None se quase não há."""
    hsv = np.asarray(arte.convert("HSV"), float)
    h, s, v = hsv[..., 0], hsv[..., 1], hsv[..., 2]
    vivos = (s > forte) & (v > 90) & (_R <= 240)
    if vivos.mean() < 0.02:
        return None
    peso = np.histogram(h[vivos], bins=18, range=(0, 256), weights=(s * v)[vivos])[0]
    faixa = vivos & (np.minimum((h // (256 / 18)).astype(int), 17) == int(peso.argmax()))
    return np.median(np.asarray(arte.convert("RGB"), float)[faixa], axis=0)


def _legivel(cor, fundo, minimo=3.5):
    """A mesma cor, clareada ou escurecida até ler sobre o fundo."""
    claro_no_fundo = _lum(fundo) < 0.3
    matiz, luz, sat = colorsys.rgb_to_hls(*(np.asarray(cor, float) / 255))
    for _ in range(20):
        cor = np.array(colorsys.hls_to_rgb(matiz, luz, sat)) * 255
        if _contraste(cor, fundo) >= minimo:
            return cor
        luz = min(1.0, luz + 0.05) if claro_no_fundo else max(0.0, luz - 0.05)
    return np.array([255, 255, 255] if claro_no_fundo else [16, 16, 20])


def cor_hora(arte, mascara, digitos):
    """A cor principal da arte, legível sobre o que fica atrás dos dígitos."""
    atras = np.zeros((N, N), bool)
    for x, y, w, alt in digitos:
        atras[y:y + alt, x:x + w] = True
    atras &= np.asarray(mascara) < 128
    rgb = np.asarray(arte.convert("RGB"), float)
    fundo = np.median(rgb[atras], axis=0) if atras.any() else np.median(rgb.reshape(-1, 3), axis=0)
    base = _principal(arte)
    if base is None:  # arte sem cor: branco ou quase preto
        base = np.array([255, 255, 255] if _lum(fundo) < 0.3 else [16, 16, 20], float)
    cor = _legivel(base, fundo)
    return _hex(cor), "#101014" if _lum(cor) > 0.3 else "#ffffff"


def cor_indicadores(arte, tema, escolha):
    """A cor única dos indicadores, legível sobre a tarja, ou None para os coloridos."""
    if escolha == "coloridos":
        return None
    t = TEMAS[tema]
    cor = None if escolha == "neutros" else escolha
    if escolha == "imagem":
        cor = _principal(arte)
        if cor is None:  # aquarela, cores suaves
            cor = _principal(arte, 40)
    if cor is None:  # neutros, ou arte sem cor
        return t["texto"]
    if isinstance(cor, str):
        cor = [int(cor[i:i + 2], 16) for i in (1, 3, 5)]
    alfa, *tarja = (int(t["tarja"][i:i + 2], 16) for i in (1, 3, 5, 7))
    anel = np.median(np.asarray(arte.convert("RGB"), float)[(_R > 208) & (_R <= 240)], axis=0)
    return _hex(_legivel(cor, (np.array(tarja) * alfa + anel * (255 - alfa)) / 255, 3))  # a tarja deixa ver a arte


def data_embaixo(mascara):
    """O bloco maior (previsão) fica onde há menos assunto."""
    m = np.asarray(mascara) > 127
    return bool(m[404:452, 164:316].mean() > m[26:74, 164:316].mean() + 0.2)
