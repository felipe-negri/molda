import math
import re
import xml.etree.ElementTree as ET

import pytest
from PIL import Image, ImageChops
from mostrador import indicadores as ind
from mostrador import previa, recursos, wff

CFG = {"nome": "t", "cor_hora": "#e8520c", "cor_contorno": "#ffffff", "tema": "claro", "lugares": ind.lugares_padrao(),
       "digitos": [[91, 96, 66, 150], [162, 96, 66, 150], [252, 96, 66, 150], [323, 96, 66, 150]],
       "dois_pontos": [240, 96]}
APP = {"app": "com.x/com.x.Y", "nome": "Sono", "tipos": ["SMALL_IMAGE", "SHORT_TEXT", "RANGED_VALUE"]}
LISO = Image.new("RGB", (480, 480), "white"), Image.new("L", (480, 480))


def _peca_cabe(p, lugar):
    """A peça fica dentro da tarja do lugar (com a medida do texto maior que o catálogo prevê)."""
    forma, geo = ind.LUGARES[lugar][1:]
    if p["p"] in ("arco", "risco", "curvo") and forma == "canto":
        a0, a1 = geo
        pontas = {"arco": lambda: (p["a0"], p["a1"]), "risco": lambda: (p["ang"], p["ang"]),
                  "curvo": lambda: (p["ang"] - p["larg"] / 2, p["ang"] + p["larg"] / 2)}[p["p"]]()
        return a0 - 4 <= pontas[0] and pontas[1] <= a1 + 4
    if p["p"] == "texto":
        return p["larg"] <= p["w"]
    return True


def test_gera_tudo_que_o_xml_referencia(tmp_path):
    recursos.gerar(CFG, Image.new("RGB", (480, 480), "white"), Image.new("L", (480, 480)), tmp_path)
    raiz = ET.parse(tmp_path / "raw" / "watchface.xml").getroot()
    nomes = {e.get("resource") for e in raiz.iter("Image")}
    nomes = {n for n in nomes if not n.startswith("[")}
    existentes = {p.stem for p in (tmp_path / "drawable").glob("*.png")}
    assert nomes <= existentes, nomes - existentes
    assert not raiz.findall(".//ComplicationSlot") and raiz.find("UserConfigurations") is None  # tudo se escolhe no app
    texto = (tmp_path / "raw" / "watchface.xml").read_text()
    assert all(re.fullmatch(r"[a-z0-9_]+", n) for n in existentes)
    assert "WEATHER.HOURS.3.TEMPERATURE" in texto and "IS_24_HOUR_MODE" in texto
    for arquivo in ("values/strings.xml", "xml/watch_face_info.xml", "drawable/preview.png"):
        assert (tmp_path / arquivo).exists()


def test_previa_pinta_a_hora_com_a_cor_da_arte():
    out = previa.desenhar(CFG, Image.new("RGB", (480, 480), "white"), Image.new("L", (480, 480)))
    assert (232, 82, 12) in {c for _, c in out.getcolors(480 * 480)}


def _larguras(valor, tam):
    """A largura do exemplo (graus na linha do arco, ou pixels)."""
    return previa._fonte(tam).getlength(valor.exemplo.format(**previa._exemplos(previa.AGORA))) / previa.S


@pytest.mark.parametrize("lugar", ind.LUGARES)
@pytest.mark.parametrize("quem", [*ind.CATALOGO, *ind.TIPOS])
def test_todo_indicador_cabe_em_todo_lugar(quem, lugar):
    i = ind.CATALOGO[quem] if quem in ind.CATALOGO else ind.de_app(APP | {"exemplo": "Reunião"}, quem)
    for p in ind.pecas(i, lugar, wff.paleta("escuro")):
        if "valor" in p:
            largo = _larguras(p["valor"], p["tam"])
            p["larg"] = math.degrees(largo / ind.RAIO) if p["p"] == "curvo" else largo
            if p["p"] == "curvo":
                assert p["larg"] <= 2 * p["meia"], p
        assert _peca_cabe(p, lugar), p


@pytest.mark.parametrize("lugar", ind.LUGARES)
def test_app_em_qualquer_lugar_pede_os_dados_e_nada_fica_fora_do_recorte(lugar):
    raiz = ET.fromstring(wff.xml(dict(CFG, lugares={lugar: APP})))
    slot, = raiz.iter("ComplicationSlot")
    politica = slot.find("DefaultProviderPolicy")
    assert (politica.get("primaryProvider"), politica.get("primaryProviderType")) == (APP["app"], "RANGED_VALUE")
    assert slot.get("supportedTypes") == "RANGED_VALUE SHORT_TEXT SMALL_IMAGE EMPTY"
    assert [c.get("type") for c in slot.findall("Complication")] == ["RANGED_VALUE", "SHORT_TEXT", "SMALL_IMAGE"]
    area = slot.find("BoundingArc")
    if area is None:
        return
    # o relógio corta o que sai da BoundingArc: width é a borda de fora e a espessura vai para dentro
    fora = float(area.get("width")) / 2
    dentro = fora - float(area.get("thickness"))
    for arco in slot.iter("Arc"):
        meio, meia = float(arco.get("width")) / 2, float(arco.find("Stroke").get("thickness")) / 2
        assert dentro <= meio - meia and meio + meia <= fora
        assert float(area.get("startAngle")) <= float(arco.get("startAngle"))
        assert float(arco.get("endAngle")) <= float(area.get("endAngle"))
    for t in slot.iter("TextCircular"):
        meio, meia = float(t.get("width")) / 2, float(t.find("Font").get("size")) / 2
        assert dentro <= meio - meia and meio + meia <= fora


def test_o_maior_numero_cabe_dentro_do_anel():
    """Com a largura da fonte do relógio (Roboto Bold), que é maior que a da prévia."""
    por_letra = {"%": 0.74}
    for quem, texto in {"bateria": "100%", "chuva": "100%", "meta": "100%", "passos": "20000"}.items():
        for lugar in ind.REDONDOS:
            p, = [p for p in ind.pecas(ind.CATALOGO[quem], lugar, wff.paleta("escuro")) if p["p"] == "texto"]
            base = p["cy"] - ind.LUGARES[lugar][2][1] + 0.36 * p["tam"]
            assert p["tam"] * sum(por_letra.get(c, 0.58) for c in texto) < 2 * math.sqrt(33 ** 2 - base ** 2) - 2, quem


def test_barra_de_exemplo_do_app_bate_com_o_numero():
    assert ind.de_app(APP | {"exemplo": "62%"}, "RANGED_VALUE").exemplo == 0.62


def test_texto_curvo_vai_para_o_lado_certo():
    for lugar, (_, forma, geo) in ind.LUGARES.items():
        if forma == "canto":
            t = next(ET.fromstring(wff.xml(dict(CFG, lugares={lugar: "bateria"}))).iter("TextCircular"))
            ini, fim = float(t.get("startAngle")), float(t.get("endAngle"))
            sentido = 1 if t.get("direction") == "CLOCKWISE" else -1
            meio = (ini + sentido * ((fim - ini) * sentido % 360) / 2) % 360
            assert geo[0] <= meio <= geo[1], lugar


def test_barra_vazia_ainda_mostra_um_ponto():
    raiz = ET.fromstring(wff.xml(dict(CFG, lugares={"se": "chuva"})))
    fim = raiz.find(".//Transform[@target='endAngle']").get("value")
    assert fim.startswith("291.0 + ") and "CHANCE_OF_PRECIPITATION" in fim


@pytest.mark.parametrize("troca", ["acordar", "minuto"])
def test_na_colecao_quem_nao_usa_o_indicador_de_app_o_cobre(troca, tmp_path):
    outra = dict(CFG, tema="escuro", lugares={"se": APP, "ba": "lua"})
    recursos.gerar(CFG, *LISO, tmp_path, [(outra, *LISO)], troca)
    raiz = ET.parse(tmp_path / "raw" / "watchface.xml").getroot()
    cena = [e.get("name") for e in raiz.find("Scene")]
    assert cena == ["interativo", "se", "por_cima", "so_ambiente"]
    assert [g.get("name") for g in raiz.iter("Group") if g.get("name").startswith("tampa")] == ["tampa0"]
    nomes = [g.get("name") for g in raiz.iter("Group")]
    assert nomes.count("ind_ba") == 2 and nomes.count("ind_se") == 1  # o nativo da primeira fica por cima da tampa
    tampa = Image.open(tmp_path / "drawable" / "tampa.png").getchannel("A")
    for lugar, (_, forma, geo) in ind.LUGARES.items():
        x, y = ind._polar(sum(geo) / 2) if forma == "canto" else (240, geo[0]) if forma == "faixa" else geo
        assert tampa.getpixel((round(x), round(y))) == (255 if lugar == "se" else 0), lugar


def test_a_tampa_cobre_o_lugar_todo_e_nada_do_vizinho():
    t, pinta = wff.paleta("escuro"), {}
    lado = previa.N * previa.S
    for lugar in ind.LUGARES:
        camada = Image.new("RGBA", (lado, lado))
        for i in [*ind.CATALOGO, *(APP | {"tipos": [tipo], "exemplo": "Reunião"} for tipo in ind.TIPOS)]:
            previa.indicador(camada, i, lugar, t)
        pinta[lugar] = camada.getchannel("A").resize((480, 480), Image.BOX).point(lambda v: 255 if v > 8 else 0)
    for a in ind.LUGARES:
        tampa = recursos._tampa([a])
        assert not ImageChops.subtract(pinta[a], tampa).getbbox(), a
        for b in ind.LUGARES:
            assert a == b or not ImageChops.multiply(tampa, pinta[b]).getbbox(), (a, b)


def test_mais_apps_do_que_o_relogio_aceita():
    lugares = {p: APP | {"app": f"x/{p}"} for p in ind.LUGARES}
    with pytest.raises(ValueError, match="até 8"):
        wff.xml(dict(CFG, lugares=lugares))


@pytest.mark.parametrize("tema", ["claro", "escuro"])
def test_indicadores_neutros_nao_tem_cor(tema):
    lugares = dict(zip(ind.LUGARES, ind.CATALOGO))
    raiz = ET.fromstring(wff.xml(dict(CFG, tema=tema, lugares=lugares, cor_indicadores=wff.TEMAS[tema]["texto"])))
    for g in raiz.iter("Group"):
        if g.get("name").startswith("ind_"):
            for cor in re.findall(r"#[0-9A-Fa-f]{6,8}", ET.tostring(g, encoding="unicode")):
                r, g_, b = previa._rgb("#" + cor[-6:])
                assert max(r, g_, b) - min(r, g_, b) <= 10, cor


def test_uv_colorido_e_arco_iris_e_de_uma_cor_acende_ate_o_valor():
    xml = wff.xml(dict(CFG, lugares={"sd": "uv"}))
    assert all(cor in xml for cor in ind.UV[False])
    assert "WEATHER.UV_INDEX] / 11" in wff.xml(dict(CFG, lugares={"sd": "uv"}, cor_indicadores="#FFFFFF"))


@pytest.mark.parametrize("troca", ["acordar", "minuto"])
def test_artes_em_rodizio_levam_cada_uma_seus_arquivos_numeros_e_cor(troca, tmp_path):
    outra = dict(CFG, tema="escuro", cor_hora="#96ebe8", digitos=[[x, y + 100, w, h] for x, y, w, h in CFG["digitos"]])
    branco, nada = Image.new("RGB", (480, 480), "white"), Image.new("L", (480, 480))
    recursos.gerar(CFG, branco, nada, tmp_path, [(outra, branco, nada), (CFG, branco, nada)], troca)
    xml = (tmp_path / "raw" / "watchface.xml").read_text()
    raiz = ET.fromstring(xml)
    arquivos = {p.stem for p in (tmp_path / "drawable").iterdir()}
    usados = {i.get("resource") for i in raiz.iter("Image") if not i.get("resource").startswith("[")}
    assert usados <= arquivos and {"fundo", "fundo_arte1", "fundo_arte2", "d0_1_arte1"} <= usados
    assert ("[MINUTE] % 3 == 2" in xml) == (troca == "minuto") and "CONFIGURATION.cor" not in xml
    vezes = [[s.find("Image").get("resource") for s in l] for l in raiz.iter("AnimatedImages")]
    assert vezes == ([] if troca == "minuto" else [["vez0", "vez1", "vez2"]] * 6)  # três artes, tela acesa e escurecida
    assert "ON_VISIBLE" not in xml  # vem também ao voltar de um menu
    if troca == "acordar":
        def arte(minuto, vistos):
            fita = Image.open(tmp_path / "drawable" / f"vez{vistos % 3}.png").getchannel("A")
            tela = {}
            for k in range(3):
                p = next(p for p in raiz.iter("PartAnimatedImage") if p.get("name") == f"vez{k}")
                assert (p.get("width"), p.get("height")) == tuple(map(str, fita.size))
                conta = p.find("Transform").get("value").replace("[HOUR_0_23]", str(minuto // 60))
                x, vezes = eval(conta.replace("[MINUTE]", str(minuto % 60))), int(p.get("scaleX"))
                # a tela e mais um pixel da fita de cada lado, que o esticar mistura
                tela[k] = {fita.getpixel(((c - x) // vezes, 4)) for c in range(-vezes // 2, 480 + vezes // 2)}
            assert sorted(tela.values(), key=max) == [{0}, {0}, {255}]
            return next(k for k in tela if tela[k] == {255})
        assert [arte(m, m - 595) for m in range(595, 605)] == [arte(595, 0)] * 10  # olhando, a arte fica
        assert [arte(m, 0) for m in range(3)] == [0, 1, 2]  # longe dos olhos, anda
    numero = next(p for p in raiz.iter("PartImage") if p.find("Image").get("resource") == "d0_1_arte1")
    assert (numero.get("y"), numero.get("tintColor")) == (str(outra["digitos"][0][1]), "#96ebe8")


def test_frente_so_leva_o_que_cruza_a_hora():
    cheia = recursos._frente(CFG, Image.new("RGB", (480, 480), "red"), Image.new("L", (480, 480), 255))
    x, y, w, h = CFG["digitos"][0]
    assert cheia.getpixel((x + w // 2, y + h // 2)) == (255, 0, 0, 255)
    assert cheia.getpixel((x - 8, y - 8))[3] == 255  # o halo também fica atrás do assunto
    assert cheia.getpixel((240, 470)) == (0, 0, 0, 0)
