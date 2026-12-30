import numpy as np
from PIL import Image, ImageFilter

N = 480


def enquadrar(img, enq):
    x0, y0, lado = enq
    tela = Image.new("RGB", (lado, lado), img.getpixel((8, 8)))
    tela.paste(img, (-x0, -y0))
    return tela.resize((N, N), Image.LANCZOS)


def recorte(arte, cfg, mascara_cheia=None):
    modo = cfg["recorte"]
    if modo == "nenhum":
        return Image.new("L", (N, N))
    if modo == "cor":  # só as partes coloridas passam na frente
        sat = np.array(arte.convert("HSV"))[..., 1]
        m = Image.fromarray(((sat > 70) * 255).astype("uint8")).filter(ImageFilter.MedianFilter(5))
    else:
        m = mascara_cheia
    caixa = cfg.get("recorte_caixa")
    if not caixa:
        return m
    parte = m.crop(caixa)
    rampa = np.clip(np.arange(parte.height) / 60, 0, 1)[:, None] * np.ones(parte.width)
    out = Image.new("L", (N, N))
    out.paste(parte, caixa[:2], Image.fromarray((rampa * 255).astype("uint8")))
    return out
