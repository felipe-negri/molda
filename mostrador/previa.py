"""Desenha no PC ou no celular como o mostrador fica no relógio, com valores de exemplo."""
import json
import math
from functools import lru_cache

from PIL import Image, ImageDraw, ImageFont

from . import indicadores as ind
from . import wff
from .digitos import FONTE, area_pontos, estilo, glifo, halo, pontos

N = 480
S = 2  # desenha os indicadores no dobro e reduz, para as bordas ficarem lisas
# n: dia da semana, domingo = 0
AGORA = {"hora": "1008", "dia": "28", "semana": "SEG.", "mes": "DEZ.", "n": 1}  # a imagem que vai no APK; o app do celular manda a hora certa
DIAS = ("dom", "seg", "ter", "qua", "qui", "sex", "sáb")


def _rgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))


def _rgba(h):
    """#AARRGGBB ou #RRGGBB."""
    if len(h) == 9:
        return _rgb("#" + h[3:]) + (int(h[1:3], 16),)
    return _rgb(h) + (255,)


@lru_cache(maxsize=32)
def _fonte(tam):
    return ImageFont.truetype(FONTE, tam * S)


def _pinta(base, m, cor, alfa=255):
    """Põe a cor onde a máscara do tamanho da base está acesa."""
    caixa = m.getbbox()
    if caixa:
        r, g, b, a = _rgba(cor)
        m = m.crop(caixa).point(lambda v: v * a * alfa // 65025)
        base.alpha_composite(Image.merge("RGBA", (*Image.new("RGB", m.size, (r, g, b)).split(), m)), caixa[:2])


def _arco(d, p, fim):
    fora, meio = (p["r"] + p["esp"] / 2) * S, p["esp"] / 2 * S
    cx, cy = p["cx"] * S, p["cy"] * S
    d.arc((cx - fora, cy - fora, cx + fora, cy + fora), p["a0"] - 90, fim - 90, fill=255, width=round(p["esp"] * S))
    for ang in (p["a0"], fim):
        x, y = (v * S for v in ind._polar(ang, p["r"], p["cx"], p["cy"]))
        d.ellipse((x - meio, y - meio, x + meio, y + meio), fill=255)


def _texto_curvo(m, texto, ang, tam):
    """Cada letra no seu ângulo; na metade de baixo lê da esquerda para a direita."""
    f = _fonte(tam)
    baixo = 90 < ang < 270
    larguras = [f.getlength(c) / S for c in texto]
    atual = -sum(larguras) / 2
    for letra, largura in zip(texto, larguras):
        desvio = math.degrees((atual + largura / 2) / ind.RAIO)
        a = ang - desvio if baixo else ang + desvio
        atual += largura
        selo = Image.new("L", (40 * S, 40 * S))
        ImageDraw.Draw(selo).text((20 * S, 20 * S), letra, font=f, fill=255, anchor="mm")
        giro = selo.rotate(-(a - 180 if baixo else a), Image.BICUBIC)
        x, y = ind._polar(a)
        m.paste(255, (round(x * S) - 20 * S, round(y * S) - 20 * S), giro)


def _simbolo(p, figura):
    """O símbolo da peça: (imagem colorida ou None, máscara), no tamanho pedido."""
    lado = p["tam"] * S
    nome = p["icone"] if isinstance(p["icone"], str) else p["icone"][-2][1]  # o último é o de quando falta o dado
    if nome.startswith("[") and figura:  # o ícone do próprio app
        img = Image.open(figura).convert("RGBA").resize((lado, lado), Image.LANCZOS)
        return (None if p["cor"] else img), img.getchannel("A")
    from .recursos import simbolo
    return None, simbolo("apps" if nome.startswith("[") else nome, lado)


def _peca(base, p, figura, exemplos):
    tipo = p["p"]
    m = Image.new("L", base.size)
    d = ImageDraw.Draw(m)
    alfa = 255
    if tipo == "caixa":
        x, y = p["x"], p["y"]
        d.rounded_rectangle((x * S, y * S, (x + p["w"]) * S, (y + p["h"]) * S), p["raio"] * S, fill=255)
    elif tipo == "disco":
        x, y, r = p["cx"], p["cy"], p["r"]
        d.ellipse(((x - r) * S, (y - r) * S, (x + r) * S, (y + r) * S), fill=255)
    elif tipo == "arco":
        alfa = p["alfa"]
        ini = p["a0"] + 0.5
        _arco(d, p, ini + (p["a1"] - ini) * p["exemplo"] if p["fracao"] else p["a1"])
    elif tipo == "risco":
        if p["n"] is not None and p["exemplo"] * ind.RISCOS <= p["n"]:
            alfa = p["apagado"]
        pontas = [tuple(v * S for v in ind._polar(p["ang"], ind.RAIO + r)) for r in (-10, 10)]
        d.line(pontas, fill=255, width=7 * S)
        for x, y in pontas:
            d.ellipse((x - 3.5 * S, y - 3.5 * S, x + 3.5 * S, y + 3.5 * S), fill=255)
    elif tipo == "icone":
        img, forma = _simbolo(p, figura)
        canto = round(p["cx"] * S - forma.width / 2), round(p["cy"] * S - forma.height / 2)
        if img:
            return base.alpha_composite(img, canto)
        m.paste(forma, canto)
    else:
        texto = p["valor"].exemplo.format(**exemplos)
        if tipo == "curvo":
            _texto_curvo(m, texto, p["ang"], p["tam"])
        else:
            d.text((p["cx"] * S, p["cy"] * S), texto, font=_fonte(p["tam"]), fill=255, anchor="mm")
    _pinta(base, m, p["cor"] or "#8A8A94", alfa)


def _exemplos(agora):
    """O que muda com a data: {dia}, {semana}, {mes}, as próximas horas e os próximos dias."""
    h, hoje = int(agora["hora"][:2]), agora.get("n", AGORA["n"])
    return ({"dia": agora["dia"], "semana": agora["semana"], "mes": agora.get("mes", AGORA["mes"])}
            | {f"h{k}": f"{(h + k) % 24}h" for k in (1, 2, 3)} | {f"d{k}": DIAS[(hoje + k) % 7] for k in (1, 2, 3)})


def indicador(base, i, lugar, t, agora=AGORA):
    """Desenha um indicador (id de nativo, ou o dicionário de um app) numa imagem RGBA de N*S."""
    figura = None
    if isinstance(i, dict):
        figura, i = i.get("icone"), ind.de_app(i, ind.tipos_do_app(i)[0])
    else:
        i = ind.CATALOGO[i]
    for p in ind.pecas(i, lugar, t):
        _peca(base, p, figura, _exemplos(agora))


@lru_cache(maxsize=4)
def _sobreposto(lugares, tema, cor, agora):
    camada, t = Image.new("RGBA", (N * S, N * S)), wff.paleta(tema, cor)
    for lugar, i in json.loads(lugares).items():
        if i:
            indicador(camada, i, lugar, t, json.loads(agora))
    return camada.resize((N, N), Image.LANCZOS)


def _indicadores(cfg, agora):
    """Os indicadores num fundo transparente: demoram a desenhar e não mudam com a arte nem com os minutos."""
    return _sobreposto(json.dumps(cfg["lugares"]), cfg["tema"], cfg.get("cor_indicadores"),
                       json.dumps(agora | {"hora": agora["hora"][:2]}))


def _numeros(cfg, hora):
    camada = Image.new("L", (N, N))
    for c, (x, y, w, h) in zip(hora, cfg["digitos"]):
        camada.paste(255, (x, y), glifo(c, w, h, *estilo(cfg)))
    if cfg["dois_pontos"]:
        camada.paste(255, area_pontos(cfg)[:2], pontos(cfg))
    return camada


def so_hora(cfg, agora=AGORA):
    """Os números com o halo, em fundo transparente."""
    camada = _numeros(cfg, agora["hora"])
    out = Image.new("RGBA", (N, N), _rgb(cfg["cor_contorno"]) + (0,))
    out.putalpha(halo(camada).crop((8, 8, N + 8, N + 8)))
    cheio = Image.new("RGBA", (N, N), _rgb(cfg["cor_hora"]) + (0,))
    cheio.putalpha(camada)
    out.alpha_composite(cheio)
    return out


def so_fundo(cfg, arte, agora=AGORA):
    """A arte com os indicadores, sem a hora."""
    out = arte.convert("RGBA")
    out.alpha_composite(_indicadores(cfg, agora))
    return out.convert("RGB")


def desenhar(cfg, arte, mascara, agora=AGORA, indicadores=True):
    cor, borda = _rgb(cfg["cor_hora"]), _rgb(cfg["cor_contorno"])
    out = arte.convert("RGB")
    camada = _numeros(cfg, agora["hora"])
    out.paste(borda, (0, 0), halo(camada).crop((8, 8, N + 8, N + 8)))
    out.paste(cor, (0, 0), camada)
    out.paste(arte, (0, 0), mascara)
    if not indicadores:
        return out
    out = out.convert("RGBA")
    out.alpha_composite(_indicadores(cfg, agora))
    return out.convert("RGB")
