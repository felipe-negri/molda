from pathlib import Path

from PIL import Image, ImageChops, ImageDraw, ImageFont

from . import indicadores, previa, wff
from .digitos import POSSIVEIS, area_pontos, estilo, glifo, halo, pontos, vazado


def _branco(m):
    """PNG branco com a máscara no alfa: o relógio tinge com a cor escolhida."""
    m = m.point(lambda v: round(v / 15) * 15)  # 18 tons bastam na borda e reduzem o arquivo
    return Image.merge("LA", (Image.new("L", m.size, 255), m))


def simbolo(nome, lado=48):
    """Um ícone da fonte de símbolos, branco: o relógio tinge."""
    m = Image.new("L", (lado, lado))
    fonte = ImageFont.truetype(str(indicadores.PASTA / "simbolos.ttf"), lado)
    ImageDraw.Draw(m).text((lado / 2, lado / 2), indicadores.SIMBOLOS[nome], font=fonte, fill=255, anchor="mm")
    return m


def _frente(cfg, arte, mascara):
    """O assunto, só onde ele cruza a hora: no resto o fundo já mostra o mesmo."""
    zona = Image.new("L", arte.size)
    d = ImageDraw.Draw(zona)
    for x, y, w, h in [*cfg["digitos"], *([area_pontos(cfg)] if cfg["dois_pontos"] else [])]:
        d.rectangle((x - 9, y - 9, x + w + 9, y + h + 9), fill=255)  # o halo passa 8 do número
    alfa = ImageChops.multiply(mascara, zona)
    frente = Image.new("RGBA", arte.size)
    frente.paste(arte, mask=alfa.point(lambda v: 255 if v else 0))
    frente.putalpha(alfa)
    return frente


def _tampa(lugares):
    """A área dos lugares: na vez de uma arte, só ali ela cobre os indicadores de app das outras."""
    m = Image.new("L", (480, 480))
    d = ImageDraw.Draw(m)
    for lugar in lugares:
        _, forma, geo = indicadores.LUGARES[lugar]
        if forma == "canto":
            d.arc((0, 0, 479, 479), geo[0] - 90, geo[1] - 90, fill=255, width=32)
            for ponta in geo:
                d.circle(indicadores._polar(ponta), 16, fill=255)
        elif forma == "faixa":
            d.rounded_rectangle((162, geo[0] - 26, 318, geo[0] + 26), 22, fill=255)
        else:
            d.circle(geo, indicadores.RAIO_REDONDO + 4, fill=255)
    return m


def _da_arte(cfg, arte, mascara, png, suf):
    """As imagens próprias de uma arte."""
    png(f"fundo{suf}", arte)
    png(f"frente{suf}", _frente(cfg, arte, mascara))
    for pos, (_, _, w, h) in enumerate(cfg["digitos"]):
        for c in POSSIVEIS[pos]:
            g = glifo(c, w, h, *estilo(cfg))
            png(f"d{pos}_{c}{suf}", _branco(g))
            png(f"h{pos}_{c}{suf}", _branco(halo(g)))
            png(f"a{pos}_{c}{suf}", _branco(vazado(g)))
    if cfg["dois_pontos"]:
        png(f"dois_pontos{suf}", _branco(pontos(cfg)))


def gerar(cfg, arte, mascara, res: Path, outras=(), troca="acordar"):
    """outras: (cfg, arte, mascara) de cada arte que se reveza com a primeira; troca: ver wff.por_arte."""
    for sub in ("drawable", "raw", "values", "xml"):
        (res / sub).mkdir(parents=True, exist_ok=True)
    # o pacote vai por Bluetooth: grande demais, a conexão cai no meio do envio
    png = lambda nome, img: img.save(res / "drawable" / f"{nome}.png", optimize=True)
    todas = [(cfg, arte, mascara), *outras]
    dos_apps = wff.apps([c for c, _, _ in todas])
    for k, camadas in enumerate(todas):
        _da_arte(*camadas, png, wff.sufixo(k))
        png(f"tampa{wff.sufixo(k)}", _branco(_tampa(wff.cobertos(camadas[0], dos_apps))))
    for i in range(len(todas) if len(todas) > 1 else 0):  # ver wff._da_vez
        fita = Image.new("L", (10 * len(todas), 8))
        fita.paste(255, (10 * i, 0, 10 * (i + 1), 8))
        png(f"vez{i}", _branco(fita))
    for nome in indicadores.icones():
        png(f"ico_{nome}", _branco(simbolo(nome)))
    png("preview", previa.desenhar(cfg, arte, mascara))
    (res / "raw" / "watchface.xml").write_text(wff.xml(cfg, [c for c, _, _ in outras], troca))
    textos = {"app_name": cfg.get("rotulo") or f"Arte {cfg['nome']} v2"}
    textos |= {f"lugar_{p}": nome for p, (nome, _, _) in indicadores.LUGARES.items()}
    linhas = "".join(f'  <string name="{k}">{v}</string>\n' for k, v in textos.items())
    (res / "values" / "strings.xml").write_text(f"<resources>\n{linhas}</resources>\n")
    (res / "xml" / "watch_face_info.xml").write_text(
        '<WatchFaceInfo>\n  <Preview value="@drawable/preview" />\n  <Category value="CATEGORY_EMPTY" />\n'
        '  <AvailableInRetail value="false" />\n  <MultipleInstancesAllowed value="false" />\n'
        '  <Editable value="false" />\n</WatchFaceInfo>\n')
