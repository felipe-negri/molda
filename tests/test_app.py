import json
import zipfile
from pathlib import Path

import numpy as np
import pytest
from PIL import Image, ImageDraw

from mostrador import app, auto, layout, wff
from mostrador import indicadores as ind

RAIZ = Path(__file__).resolve().parent.parent


def _foto(tmp_path, fundo, assunto):
    img = Image.new("RGB", (900, 1200), fundo)
    ImageDraw.Draw(img).ellipse((300, 700, 600, 1100), fill=assunto)
    img.save(tmp_path / "origem.jpg")
    m = Image.new("L", (900, 1200))
    ImageDraw.Draw(m).ellipse((300, 700, 600, 1100), fill=255)
    m.save(tmp_path / "mascara.png")
    r = json.loads(app.preparar(str(tmp_path / "origem.jpg"), str(tmp_path / "foto.png")))
    return {"foto": str(tmp_path / "foto.png"), "mascara": str(tmp_path / "mascara.png"), **r}


def _montar(tmp_path, pedido):
    return json.loads(app.montar(json.dumps(pedido), str(tmp_path / "previa.png")))


def test_monta_com_tema_e_cor_automaticos(tmp_path):
    cfg = _montar(tmp_path, _foto(tmp_path, (12, 14, 30), (40, 200, 220)))
    assert cfg["tema"] == "escuro" and len(cfg["digitos"]) == 4
    assert auto._contraste(app.previa._rgb(cfg["cor_hora"]), (12, 14, 30)) >= 3.5
    assert Image.open(tmp_path / "previa.png").size == (480, 480)
    claro = _montar(tmp_path, _foto(tmp_path, (245, 245, 240), (230, 90, 20)))
    assert claro["tema"] == "claro"


def test_escolhas_do_usuario_valem(tmp_path):
    p = _foto(tmp_path, (12, 14, 30), (40, 200, 220))
    cfg = _montar(tmp_path, p | {"cor": "#e2232d", "tema": "claro", "lugares": {"em": "lua"}, "frente": "nada"})
    assert (cfg["cor_hora"], cfg["tema"], cfg["lugares"], cfg["recorte"]) == (
        "#e2232d", "claro", {"em": "lua"}, "nenhum")


def test_pincel_poe_e_tira_da_frente(tmp_path):
    p = _foto(tmp_path, (12, 14, 30), (40, 200, 220))
    traco = Image.new("L", (480, 480), 128)
    ImageDraw.Draw(traco).rectangle((0, 0, 40, 40), fill=255)
    ImageDraw.Draw(traco).rectangle((200, 300, 280, 440), fill=0)
    traco.save(tmp_path / "pincel.png")
    cfg = _montar(tmp_path, p | {"pincel": str(tmp_path / "pincel.png")})
    _, mascara = app._camadas(cfg)
    assert mascara.getpixel((20, 20)) == 255 and mascara.getpixel((240, 350)) == 0


def test_empacotar_troca_imagens_e_xml_do_molde(tmp_path):
    molde = RAIZ / "build" / "molde.apk"
    if not molde.exists():
        pytest.skip("gere o molde com app/molde.py")
    cfg = app.montar(json.dumps(_foto(tmp_path, (12, 14, 30), (40, 200, 220))), str(tmp_path / "previa.png"))
    app.empacotar(cfg, str(molde), str(tmp_path / "saida.apk"))
    with zipfile.ZipFile(tmp_path / "saida.apk") as z, zipfile.ZipFile(molde) as m:
        assert z.read("res/raw/watchface.xml") != m.read("res/raw/watchface.xml")
        assert z.read("res/drawable/fundo.png") != m.read("res/drawable/fundo.png")
        assert z.read("res/drawable/fundo.png")[:3] == b"\xff\xd8\xff"  # JPEG: o envio por Bluetooth é lento
        assert z.getinfo("resources.arsc").compress_type == zipfile.ZIP_STORED
        assert not [n for n in z.namelist() if n.startswith("META-INF/")]


def test_encaixar_poe_o_assunto_atras_da_hora_sem_sobra_em_foto_texturizada(tmp_path):
    ruido = np.random.default_rng(0).integers(0, 255, (1600, 800, 3), np.uint8)
    foto, mascara = tmp_path / "f.png", tmp_path / "m.png"
    Image.fromarray(ruido).save(foto)
    m = Image.new("L", (800, 1600))
    ImageDraw.Draw(m).ellipse((250, 800, 550, 1200), fill=255)
    m.save(mascara)
    r = json.loads(app.encaixar(foto, mascara))
    x0, y0, lado = r["enquadramento"]
    assert r["frente"] == "assunto"
    assert x0 >= 0 and y0 >= 0 and x0 + lado <= 800 and y0 + lado <= 1600  # bordas não lisas: nada de sobra
    assert (800 - y0) * 480 / lado > 150  # o topo do assunto fica da metade dos dígitos para baixo


def test_encaixar_sem_nada_no_recorte(tmp_path):
    foto, mascara = tmp_path / "f.png", tmp_path / "m.png"
    Image.new("RGB", (800, 1600), "white").save(foto)
    Image.new("L", (800, 1600)).save(mascara)
    assert json.loads(app.encaixar(foto, mascara)) == {"enquadramento": [0, 400, 800], "frente": "nada"}


def test_preparar_tira_moldura_mas_nao_corta_fundo_liso(tmp_path):
    ruido = np.random.default_rng(1).integers(0, 90, (1000, 500, 3), np.uint8)
    moldura = Image.new("RGB", (560, 1060), (240, 236, 228))
    moldura.paste(Image.fromarray(ruido), (30, 30))
    liso = Image.new("RGB", (560, 1060), (240, 236, 228))
    ImageDraw.Draw(liso).ellipse((180, 400, 380, 700), fill=(40, 60, 90))
    for nome, img in (("moldura", moldura), ("liso", liso)):
        img.save(tmp_path / f"{nome}.png")
    r = json.loads(app.preparar(str(tmp_path / "moldura.png"), str(tmp_path / "a.png")))
    assert 480 <= r["largura"] <= 500 and 970 <= r["altura"] <= 1000
    r = json.loads(app.preparar(str(tmp_path / "liso.png"), str(tmp_path / "b.png")))
    assert (r["largura"], r["altura"]) == (560, 1060)


def test_respingos_soltos_nao_contam_como_assunto():
    m = Image.new("L", (800, 1600))
    d = ImageDraw.Draw(m)
    d.ellipse((200, 800, 600, 1400), fill=255)
    d.ellipse((380, 300, 410, 330), fill=255)
    limpa = app._sem_respingos(m)
    assert limpa.getpixel((395, 315)) == 0 and limpa.getpixel((400, 1100)) == 255


def test_encaixa_com_a_mascara_colorida_que_o_android_grava(tmp_path):
    Image.new("RGB", (800, 1600), "white").save(tmp_path / "f.png")
    m = Image.new("RGBA", (800, 1600), "black")
    ImageDraw.Draw(m).ellipse((200, 800, 600, 1400), fill="white")
    m.save(tmp_path / "m.png")
    assert json.loads(app.encaixar(str(tmp_path / "f.png"), str(tmp_path / "m.png")))["frente"] == "assunto"


def test_previa_mostra_a_hora_de_agora(tmp_path):
    p = _foto(tmp_path, (12, 14, 30), (40, 200, 220))
    cfg = _montar(tmp_path, p)
    fixa = Image.open(tmp_path / "previa.png").copy()
    agora = {"hora": "2359", "dia": "31", "semana": "QUI.", "mes": "DEZ.", "n": 4}
    app.atualizar(json.dumps(cfg), json.dumps(agora), str(tmp_path / "a.png"))
    _montar(tmp_path, p | {"agora": agora})
    certa = Image.open(tmp_path / "previa.png")
    assert certa.tobytes() == Image.open(tmp_path / "a.png").tobytes() != fixa.tobytes()


def test_indicadores_de_uma_cor_so(tmp_path):
    p = _foto(tmp_path, (12, 14, 30), (40, 200, 220))
    for tema in ("claro", "escuro"):
        cores = {e: _montar(tmp_path, p | {"tema": tema, "indicadores": e})["cor_indicadores"]
                 for e in ("coloridos", "neutros", "imagem", "#ff5d5d")}
        assert cores["coloridos"] is None and cores["neutros"] == wff.TEMAS[tema]["texto"]
        r, g, b = app.previa._rgb(cores["imagem"])
        assert r < g and r < b  # o ciano da foto
        r, g, b = app.previa._rgb(cores["#ff5d5d"])
        assert r > g and r > b
        for c in ("imagem", "#ff5d5d"):  # sobre a tarja opaca, no tom do tema
            assert auto._contraste(app.previa._rgb(cores[c]), app.previa._rgb("#" + wff.TEMAS[tema]["tarja"][3:])) >= 2.5


@pytest.mark.parametrize("usados", [["fe", "fd"], ["ce", "cd"], ind.REDONDOS])
def test_hora_desvia_dos_redondos(tmp_path, usados):
    p = _foto(tmp_path, (12, 14, 30), (40, 200, 220))
    for frente in ("assunto", "nada"):
        cfg = _montar(tmp_path, p | {"frente": frente, "lugares": dict.fromkeys(usados, "bateria")})
        for x, y in ind.redondos(cfg["lugares"]):
            assert not layout._bate(cfg["digitos"], [(x, y)])


def test_catalogo_e_amostra(tmp_path):
    c = json.loads(app.catalogo())
    assert len(c["lugares"]) == 10 and all(i["icone"] in c["simbolos"] for i in c["indicadores"])
    agora = json.dumps(app.previa.AGORA)
    app.amostra('"passos"', "fe", "escuro", None, agora, str(tmp_path / "a.png"))
    l, a = Image.open(tmp_path / "a.png").size
    assert abs(l - 4 * ind.RAIO_REDONDO) <= 4 and abs(a - l) <= 2
